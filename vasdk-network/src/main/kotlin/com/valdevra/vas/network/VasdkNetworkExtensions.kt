package com.valdevra.vas.network

import android.util.Base64
import com.valdevra.vas.concurrency.VasdkTaskToken
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.net.ssl.SSLSocketFactory

data class VasdkCookie(
  val name: String,
  val value: String,
  val host: String,
  val path: String = "/",
  val expiresAtMs: Long = Long.MAX_VALUE,
  val secure: Boolean = false,
) {
  fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs > expiresAtMs
}

/**
 * Thread-safe in-memory cookie jar interceptor handling Set-Cookie and Cookie headers.
 */
class VasdkCookieJar : VasdkHttpInterceptor {
  private val cookies = mutableListOf<VasdkCookie>()

  @Synchronized
  fun put(cookie: VasdkCookie) {
    cookies.removeAll { it.name == cookie.name && it.host == cookie.host && it.path == cookie.path }
    if (!cookie.isExpired()) {
      cookies.add(cookie)
    }
  }

  @Synchronized
  fun getFor(uri: URI): List<VasdkCookie> {
    val now = System.currentTimeMillis()
    cookies.removeAll { it.isExpired(now) }
    val host = uri.host?.lowercase().orEmpty()
    val path = uri.path?.ifEmpty { "/" } ?: "/"
    val isHttps = uri.scheme.equals("https", ignoreCase = true)
    return cookies.filter { cookie ->
      (!cookie.secure || isHttps) &&
        (host == cookie.host || host.endsWith(".${cookie.host}")) &&
        path.startsWith(cookie.path)
    }
  }

  @Synchronized
  fun clear() = cookies.clear()

  override fun intercept(chain: VasdkHttpInterceptor.Chain): VasdkResult<VasdkHttpResponse> {
    val uri = URI(chain.request.url)
    val matching = getFor(uri)
    val req = if (matching.isNotEmpty()) {
      val cookieHeader = matching.joinToString("; ") { "${it.name}=${it.value}" }
      chain.request.copy(headers = chain.request.headers + ("Cookie" to cookieHeader))
    } else {
      chain.request
    }
    val response = chain.proceed(req)
    response.onSuccess { resp ->
      val setCookies = resp.headers.entries
        .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
        .flatMap { it.value }
      val host = uri.host?.lowercase().orEmpty()
      for (raw in setCookies) {
        parseSetCookie(raw, host)?.let { put(it) }
      }
    }
    return response
  }

  private fun parseSetCookie(raw: String, defaultHost: String): VasdkCookie? {
    val parts = raw.split(';').map { it.trim() }
    if (parts.isEmpty()) return null
    val eq = parts.first().indexOf('=')
    if (eq <= 0) return null
    val name = parts.first().substring(0, eq).trim()
    val value = parts.first().substring(eq + 1).trim()
    var path = "/"
    var host = defaultHost
    var expiresAt = Long.MAX_VALUE
    var secure = false
    for (attr in parts.drop(1)) {
      when {
        attr.equals("Secure", ignoreCase = true) -> secure = true
        attr.startsWith("Path=", ignoreCase = true) -> path = attr.substringAfter('=').ifEmpty { "/" }
        attr.startsWith("Domain=", ignoreCase = true) -> host = attr.substringAfter('=').trimStart('.').lowercase()
        attr.startsWith("Max-Age=", ignoreCase = true) -> {
          val sec = attr.substringAfter('=').toLongOrNull()
          if (sec != null) {
            expiresAt = if (sec <= 0L) 0L else System.currentTimeMillis() + sec * 1000L
          }
        }
        attr.startsWith("Expires=", ignoreCase = true) && expiresAt == Long.MAX_VALUE -> {
          val dateStr = attr.substringAfter('=').trim()
          parseHttpDateMs(dateStr)?.let { expiresAt = it }
        }
      }
    }
    return VasdkCookie(name = name, value = value, host = host, path = path, expiresAtMs = expiresAt, secure = secure)
  }

  private fun parseHttpDateMs(raw: String): Long? {
    val patterns = listOf(
      "EEE, dd MMM yyyy HH:mm:ss zzz",
      "EEE, dd-MMM-yyyy HH:mm:ss zzz",
    )
    for (pattern in patterns) {
      val parsed = runCatching {
        java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
          timeZone = java.util.TimeZone.getTimeZone("GMT")
        }.parse(raw)?.time
      }.getOrNull()
      if (parsed != null) return parsed
    }
    return null
  }
}

/**
 * Lightweight multipart/form-data payload builder for file and field uploads.
 */
class VasdkMultipartBuilder(
  private val boundary: String = "vasdk-boundary-${UUID.randomUUID().toString().replace("-", "")}",
) {
  private val buffer = ByteArrayOutputStream()

  fun addTextField(name: String, value: String): VasdkMultipartBuilder {
    val header = "--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\nContent-Type: text/plain; charset=utf-8\r\n\r\n"
    buffer.write(header.toByteArray(Charsets.UTF_8))
    buffer.write(value.toByteArray(Charsets.UTF_8))
    buffer.write("\r\n".toByteArray(Charsets.UTF_8))
    return this
  }

  fun addBinaryPart(
    name: String,
    filename: String,
    contentType: String = "application/octet-stream",
    bytes: ByteArray,
  ): VasdkMultipartBuilder {
    val header = "--$boundary\r\n" +
      "Content-Disposition: form-data; name=\"$name\"; filename=\"$filename\"\r\n" +
      "Content-Type: $contentType\r\n\r\n"
    buffer.write(header.toByteArray(Charsets.UTF_8))
    buffer.write(bytes)
    buffer.write("\r\n".toByteArray(Charsets.UTF_8))
    return this
  }

  fun buildRequest(url: String, headers: Map<String, String> = emptyMap()): VasdkHttpRequest {
    val closing = "--$boundary--\r\n".toByteArray(Charsets.UTF_8)
    val payload = ByteArrayOutputStream().apply {
      write(buffer.toByteArray())
      write(closing)
    }.toByteArray()
    return VasdkHttpRequest(
      url = url,
      method = VasdkHttpMethod.POST,
      headers = headers + ("Content-Type" to "multipart/form-data; boundary=$boundary"),
      body = payload,
    )
  }
}

/**
 * Progress-reporting streaming download helper over HttpURLConnection.
 */
object VasdkTransferClient {
  fun download(
    url: String,
    destination: OutputStream,
    headers: Map<String, String> = emptyMap(),
    token: VasdkTaskToken = VasdkTaskToken(),
    onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> },
  ): VasdkResult<Long> {
    var conn: HttpURLConnection? = null
    return try {
      conn = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 10_000
        readTimeout = 20_000
        headers.forEach { (k, v) -> setRequestProperty(k, v) }
      }
      val cancelHook = token.onCancel { runCatching { conn.disconnect() } }
      try {
        val code = conn.responseCode
        if (code !in 200..299) {
          return VasdkResult.Failure(VasdkError.Network("Download HTTP $code", statusCode = code, isRetryable = code >= 500))
        }
        val total = conn.contentLengthLong
        var transferred = 0L
        conn.inputStream.use { input ->
          val chunk = ByteArray(8192)
          while (true) {
            token.throwIfCancelled()
            val n = input.read(chunk)
            if (n == -1) break
            destination.write(chunk, 0, n)
            transferred += n
            onProgress(transferred, total)
          }
          destination.flush()
        }
        VasdkResult.Success(transferred)
      } finally {
        cancelHook.dispose()
      }
    } catch (e: IOException) {
      if (token.isCancelled) VasdkResult.Failure(VasdkError.Cancelled())
      else VasdkResult.Failure(VasdkError.Network(e.message ?: "Download I/O error", isRetryable = true, cause = e))
    } catch (t: Throwable) {
      if (token.isCancelled) VasdkResult.Failure(VasdkError.Cancelled())
      else VasdkResult.Failure(VasdkError.Unexpected(t.message ?: "Download failed", cause = t))
    } finally {
      conn?.disconnect()
    }
  }
}

/**
 * Pure Java RFC-6455 WebSocket client implemented directly over Socket / SSLSocket (no OkHttp dependency).
 */
class VasdkWebSocketClient(
  private val maxFrameBytes: Long = 4L * 1024L * 1024L,
  private val certificatePinner: VasdkCertificatePinner? = null,
) {
  interface Listener {
    fun onOpen() {}
    fun onTextMessage(text: String) {}
    fun onBinaryMessage(bytes: ByteArray) {}
    fun onClosed(code: Int, reason: String) {}
    fun onFailure(error: VasdkError) {}
  }

  private var socket: Socket? = null
  private var output: OutputStream? = null
  private val writeLock = Any()
  private val random = SecureRandom()
  @Volatile private var closed = false

  fun connect(url: String, headers: Map<String, String> = emptyMap(), listener: Listener): VasdkResult<Unit> {
    runCatching { socket?.close() }
    closed = false
    output = null
    socket = null
    var openedSocket: Socket? = null
    return try {
      val uri = URI(url)
      val isWss = uri.scheme.equals("wss", ignoreCase = true)
      val host = uri.host ?: return VasdkResult.Failure(VasdkError.Validation("Missing WebSocket host"))
      val port = if (uri.port != -1) uri.port else if (isWss) 443 else 80
      val path = buildString {
        append(uri.rawPath?.ifEmpty { "/" } ?: "/")
        if (!uri.rawQuery.isNullOrEmpty()) append("?").append(uri.rawQuery)
      }

      val rawSocket = if (isWss) {
        val ssl = SSLSocketFactory.getDefault().createSocket(host, port) as javax.net.ssl.SSLSocket
        openedSocket = ssl
        ssl.startHandshake()
        val session = ssl.session
        if (!javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier().verify(host, session)) {
          runCatching { ssl.close() }
          return VasdkResult.Failure(VasdkError.Security("TLS hostname verification failed for WebSocket host '$host'"))
        }
        if (certificatePinner != null) {
          val pinResult = certificatePinner.verify(host, session.peerCertificates.toList())
          if (pinResult is VasdkResult.Failure) {
            runCatching { ssl.close() }
            return pinResult
          }
        }
        ssl
      } else {
        Socket().also { openedSocket = it }.apply { connect(InetSocketAddress(host, port), 10_000) }
      }
      socket = rawSocket
      val out = rawSocket.getOutputStream()
      output = out

      val keyBytes = ByteArray(16).also { random.nextBytes(it) }
      val secKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP)

      val reqBuilder = StringBuilder()
        .append("GET $path HTTP/1.1\r\n")
        .append("Host: $host:$port\r\n")
        .append("Upgrade: websocket\r\n")
        .append("Connection: Upgrade\r\n")
        .append("Sec-WebSocket-Key: $secKey\r\n")
        .append("Sec-WebSocket-Version: 13\r\n")
      headers.forEach { (k, v) -> reqBuilder.append("$k: $v\r\n") }
      reqBuilder.append("\r\n")

      out.write(reqBuilder.toString().toByteArray(Charsets.US_ASCII))
      out.flush()

      val input = rawSocket.getInputStream()
      val statusLine = readHttpLine(input)
      val statusCode = statusLine.trim().split(Regex("\\s+")).getOrNull(1)
      if (!statusLine.startsWith("HTTP/") || statusCode != "101") {
        runCatching { rawSocket.close() }
        socket = null
        output = null
        return VasdkResult.Failure(VasdkError.Network("WebSocket handshake rejected: $statusLine"))
      }
      var acceptKey: String? = null
      while (true) {
        val headerLine = readHttpLine(input)
        if (headerLine.isEmpty()) break
        if (headerLine.startsWith("Sec-WebSocket-Accept:", ignoreCase = true)) {
          acceptKey = headerLine.substringAfter(':').trim()
        }
      }
      val expectedAccept = computeAcceptKey(secKey)
      if (acceptKey != expectedAccept) {
        runCatching { rawSocket.close() }
        socket = null
        output = null
        return VasdkResult.Failure(VasdkError.Network("Invalid Sec-WebSocket-Accept handshake"))
      }

      listener.onOpen()
      Thread { readLoop(input, listener) }.apply {
        name = "vasdk-ws-reader"
        isDaemon = true
        start()
      }
      VasdkResult.Success(Unit)
    } catch (t: Throwable) {
      runCatching { openedSocket?.close() }
      socket = null
      output = null
      VasdkResult.Failure(VasdkError.Network(t.message ?: "WebSocket connect error", cause = t))
    }
  }

  fun sendText(text: String): VasdkResult<Unit> {
    if (closed) return VasdkResult.Failure(VasdkError.Network("WebSocket closed"))
    return sendFrame(opcode = 0x1, payload = text.toByteArray(Charsets.UTF_8))
  }

  fun sendBinary(bytes: ByteArray): VasdkResult<Unit> {
    if (closed) return VasdkResult.Failure(VasdkError.Network("WebSocket closed"))
    return sendFrame(opcode = 0x2, payload = bytes)
  }

  fun close(code: Int = 1000, reason: String = "Normal closure") {
    synchronized(writeLock) {
      if (closed) return
      closed = true
    }
    val reasonBytes = reason.toByteArray(Charsets.UTF_8)
    val payload = ByteArray(2 + reasonBytes.size)
    payload[0] = ((code ushr 8) and 0xFF).toByte()
    payload[1] = (code and 0xFF).toByte()
    System.arraycopy(reasonBytes, 0, payload, 2, reasonBytes.size)
    runCatching { sendFrame(opcode = 0x8, payload = payload) }
    runCatching { socket?.close() }
  }

  private fun sendFrame(opcode: Int, payload: ByteArray): VasdkResult<Unit> = synchronized(writeLock) {
    val out = output ?: return VasdkResult.Failure(VasdkError.Network("WebSocket not connected"))
    return try {
      val header = ByteArrayOutputStream()
      header.write(0x80 or (opcode and 0x0F))
      val len = payload.size
      when {
        len <= 125 -> header.write(0x80 or len)
        len <= 65535 -> {
          header.write(0x80 or 126)
          header.write((len ushr 8) and 0xFF)
          header.write(len and 0xFF)
        }
        else -> {
          header.write(0x80 or 127)
          val longLen = len.toLong()
          for (shift in 56 downTo 0 step 8) {
            header.write(((longLen ushr shift) and 0xFF).toInt())
          }
        }
      }
      val mask = ByteArray(4).also { random.nextBytes(it) }
      header.write(mask)
      val masked = ByteArray(len) { idx -> (payload[idx].toInt() xor mask[idx % 4].toInt()).toByte() }
      out.write(header.toByteArray())
      out.write(masked)
      out.flush()
      VasdkResult.Success(Unit)
    } catch (t: Throwable) {
      VasdkResult.Failure(VasdkError.Network(t.message ?: "WebSocket send error", cause = t))
    }
  }

  private fun readLoop(input: InputStream, listener: Listener) {
    val dataIn = DataInputStream(input)
    var fragmentedOpcode: Int? = null
    val fragmentedBuffer = ByteArrayOutputStream()
    try {
      while (!closed) {
        val b0 = dataIn.read()
        if (b0 == -1) break
        val b1 = dataIn.read()
        if (b1 == -1) break
        val fin = (b0 and 0x80) != 0
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        var length = (b1 and 0x7F).toLong()
        if (length == 126L) {
          length = dataIn.readUnsignedShort().toLong()
        } else if (length == 127L) {
          length = dataIn.readLong()
        }
        if (length < 0L || length > maxFrameBytes) {
          closed = true
          listener.onFailure(VasdkError.Network("WebSocket frame exceeds maxFrameBytes ($length > $maxFrameBytes)"))
          runCatching { socket?.close() }
          return
        }
        val maskKey = if (masked) ByteArray(4).also { dataIn.readFully(it) } else null
        val payload = ByteArray(length.toInt()).also { dataIn.readFully(it) }
        if (maskKey != null) {
          for (i in payload.indices) {
            payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
          }
        }
        when (opcode) {
          0x0 -> { // Continuation frame
            val activeOp = fragmentedOpcode
            if (activeOp == null) {
              listener.onFailure(VasdkError.Network("Unexpected WebSocket continuation frame"))
              continue
            }
            if (fragmentedBuffer.size().toLong() + payload.size > maxFrameBytes) {
              closed = true
              listener.onFailure(VasdkError.Network("Reassembled WebSocket message exceeds maxFrameBytes"))
              runCatching { socket?.close() }
              return
            }
            fragmentedBuffer.write(payload)
            if (fin) {
              val full = fragmentedBuffer.toByteArray()
              fragmentedBuffer.reset()
              fragmentedOpcode = null
              if (activeOp == 0x1) {
                listener.onTextMessage(full.toString(Charsets.UTF_8))
              } else if (activeOp == 0x2) {
                listener.onBinaryMessage(full)
              }
            }
          }
          0x1, 0x2 -> {
            if (fin) {
              if (opcode == 0x1) {
                listener.onTextMessage(payload.toString(Charsets.UTF_8))
              } else {
                listener.onBinaryMessage(payload)
              }
            } else {
              fragmentedOpcode = opcode
              fragmentedBuffer.reset()
              fragmentedBuffer.write(payload)
            }
          }
          0x8 -> {
            val code = if (payload.size >= 2) ((payload[0].toInt() and 0xFF) shl 8) or (payload[1].toInt() and 0xFF) else 1000
            val reason = if (payload.size > 2) payload.copyOfRange(2, payload.size).toString(Charsets.UTF_8) else ""
            closed = true
            listener.onClosed(code, reason)
            runCatching { socket?.close() }
            return
          }
          0x9 -> sendFrame(0xA, payload) // Respond to Ping with Pong
          0xA -> Unit // Pong
        }
      }
      if (!closed) {
        listener.onClosed(1006, "EOF")
      }
    } catch (t: Throwable) {
      if (!closed) {
        listener.onFailure(VasdkError.Network(t.message ?: "WebSocket read failure", cause = t))
      }
    }
  }

  private fun readHttpLine(input: InputStream): String {
    val sb = StringBuilder()
    var prev = -1
    while (true) {
      val cur = input.read()
      if (cur == -1) break
      if (cur == '\n'.code) {
        if (prev == '\r'.code && sb.isNotEmpty()) sb.setLength(sb.length - 1)
        break
      }
      sb.append(cur.toChar())
      prev = cur
    }
    return sb.toString()
  }

  companion object {
    fun computeAcceptKey(secKey: String): String {
      val concat = secKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
      val sha1 = MessageDigest.getInstance("SHA-1").digest(concat.toByteArray(Charsets.US_ASCII))
      return Base64.encodeToString(sha1, Base64.NO_WRAP)
    }
  }
}
