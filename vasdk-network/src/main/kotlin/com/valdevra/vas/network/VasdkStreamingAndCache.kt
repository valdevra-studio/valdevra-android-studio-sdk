package com.valdevra.vas.network

import com.valdevra.vas.concurrency.VasdkTaskToken
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.LinkedHashMap
import javax.net.ssl.HttpsURLConnection

/**
 * Parsed Server-Sent Events (SSE) frame.
 */
data class VasdkSseEvent(
  val id: String? = null,
  val event: String = "message",
  val data: String,
  val retryMs: Long? = null,
)

/**
 * Lightweight Server-Sent Events (text/event-stream) client over native HttpURLConnection.
 */
class VasdkSseClient(
  private val certificatePinner: VasdkCertificatePinner? = null,
  private val connectTimeoutMs: Int = 10_000,
  private val readTimeoutMs: Int = 30_000,
) {
  interface Listener {
    fun onOpen() {}
    fun onEvent(event: VasdkSseEvent) {}
    fun onClosed() {}
    fun onFailure(error: VasdkError) {}
  }

  fun stream(
    url: String,
    headers: Map<String, String> = emptyMap(),
    lastEventId: String? = null,
    token: VasdkTaskToken = VasdkTaskToken(),
    listener: Listener,
  ): VasdkResult<Unit> {
    if (token.isCancelled) return VasdkResult.Failure(VasdkError.Cancelled())
    var conn: HttpURLConnection? = null
    return try {
      val parsedUrl = URL(url)
      conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = connectTimeoutMs
        readTimeout = readTimeoutMs
        setRequestProperty("Accept", "text/event-stream")
        setRequestProperty("Cache-Control", "no-cache")
        if (!lastEventId.isNullOrEmpty()) {
          setRequestProperty("Last-Event-ID", lastEventId)
        }
        headers.forEach { (k, v) -> setRequestProperty(k, v) }
      }
      val cancelHook = token.onCancel { runCatching { conn.disconnect() } }
      try {
        val code = conn.responseCode
        if (conn is HttpsURLConnection && certificatePinner != null) {
          val pinResult = certificatePinner.verify(parsedUrl.host, conn.serverCertificates.toList())
          if (pinResult is VasdkResult.Failure) {
            return pinResult
          }
        }
        if (code !in 200..299) {
          val err = VasdkError.Network("SSE HTTP $code", statusCode = code, isRetryable = code >= 500)
          listener.onFailure(err)
          return VasdkResult.Failure(err)
        }
        listener.onOpen()
        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
          var eventId: String? = null
          var eventName = "message"
          val dataBuf = StringBuilder()
          var retryMs: Long? = null

          fun dispatchIfNonEmpty() {
            if (dataBuf.isEmpty()) return
            val payload = if (dataBuf.endsWith("\n")) dataBuf.substring(0, dataBuf.length - 1) else dataBuf.toString()
            listener.onEvent(VasdkSseEvent(id = eventId, event = eventName, data = payload, retryMs = retryMs))
            dataBuf.setLength(0)
            eventName = "message"
          }

          while (!token.isCancelled) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) {
              dispatchIfNonEmpty()
              continue
            }
            if (line.startsWith(":")) continue // SSE comment / keepalive
            val colonIdx = line.indexOf(':')
            val field = if (colonIdx == -1) line else line.substring(0, colonIdx)
            val rawValue = if (colonIdx == -1) "" else line.substring(colonIdx + 1).let {
              if (it.startsWith(" ")) it.substring(1) else it
            }
            when (field) {
              "event" -> eventName = rawValue.ifEmpty { "message" }
              "data" -> dataBuf.append(rawValue).append('\n')
              "id" -> if (!rawValue.contains('\u0000')) eventId = rawValue
              "retry" -> retryMs = rawValue.toLongOrNull()
            }
          }
          dispatchIfNonEmpty()
        }
        if (token.isCancelled) {
          VasdkResult.Failure(VasdkError.Cancelled())
        } else {
          listener.onClosed()
          VasdkResult.Success(Unit)
        }
      } finally {
        cancelHook.dispose()
      }
    } catch (e: IOException) {
      if (token.isCancelled) {
        VasdkResult.Failure(VasdkError.Cancelled())
      } else {
        val err = VasdkError.Network(e.message ?: "SSE I/O failure", isRetryable = true, cause = e)
        listener.onFailure(err)
        VasdkResult.Failure(err)
      }
    } catch (t: Throwable) {
      val err = VasdkError.Unexpected(t.message ?: "SSE error", cause = t)
      listener.onFailure(err)
      VasdkResult.Failure(err)
    } finally {
      conn?.disconnect()
    }
  }
}

data class VasdkCachedHttpEntry(
  val response: VasdkHttpResponse,
  val eTag: String? = null,
  val expiresAtMs: Long,
) {
  fun isFresh(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs <= expiresAtMs
}

interface VasdkHttpCacheStore {
  fun get(key: String): VasdkCachedHttpEntry?
  fun put(key: String, entry: VasdkCachedHttpEntry)
  fun remove(key: String)
  fun clear()
}

/**
 * Bounded LRU in-memory HTTP cache store with O(1) lookup.
 */
class VasdkMemoryHttpCacheStore(
  private val maxEntries: Int = 64,
) : VasdkHttpCacheStore {
  private val map = object : LinkedHashMap<String, VasdkCachedHttpEntry>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, VasdkCachedHttpEntry>?): Boolean =
      size > maxEntries
  }

  @Synchronized override fun get(key: String): VasdkCachedHttpEntry? = map[key]
  @Synchronized override fun put(key: String, entry: VasdkCachedHttpEntry) { map[key] = entry }
  @Synchronized override fun remove(key: String) { map.remove(key) }
  @Synchronized override fun clear() { map.clear() }
}

/**
 * RFC-style HTTP GET response caching interceptor supporting max-age, no-store, no-cache, and ETag/304 revalidation.
 */
class VasdkHttpCacheInterceptor(
  private val store: VasdkHttpCacheStore = VasdkMemoryHttpCacheStore(),
  private val defaultMaxAgeSec: Long = 0L,
  private val clockMs: () -> Long = System::currentTimeMillis,
) : VasdkHttpInterceptor {

  override fun intercept(chain: VasdkHttpInterceptor.Chain): VasdkResult<VasdkHttpResponse> {
    val request = chain.request
    if (request.method != VasdkHttpMethod.GET) {
      return chain.proceed(request)
    }
    val reqCacheControl = request.headers.entries
      .firstOrNull { it.key.equals("Cache-Control", ignoreCase = true) }
      ?.value.orEmpty()
    val noCacheRequested = reqCacheControl.contains("no-cache", ignoreCase = true) ||
      reqCacheControl.contains("no-store", ignoreCase = true)

    val cacheKey = request.url
    val cached = if (!noCacheRequested) store.get(cacheKey) else null
    val now = clockMs()
    if (cached != null && cached.isFresh(now)) {
      return VasdkResult.Success(cached.response)
    }

    val outgoingReq = if (cached?.eTag != null) {
      request.copy(headers = request.headers + ("If-None-Match" to cached.eTag))
    } else {
      request
    }

    val networkResult = chain.proceed(outgoingReq)
    if (networkResult is VasdkResult.Failure) {
      val err = networkResult.error
      if (err is VasdkError.Network && err.statusCode == 304 && cached != null) {
        val revalidated = cached.copy(expiresAtMs = computeExpiryMs(cached.response, now))
        store.put(cacheKey, revalidated)
        return VasdkResult.Success(cached.response.copy(statusCode = 200))
      }
      return networkResult
    }

    val resp = (networkResult as VasdkResult.Success).value
    val respCc = resp.header("Cache-Control").orEmpty()
    if (!respCc.contains("no-store", ignoreCase = true) && !reqCacheControl.contains("no-store", ignoreCase = true)) {
      val eTag = resp.header("ETag")
      val expiry = computeExpiryMs(resp, now)
      if (expiry > now || eTag != null) {
        store.put(cacheKey, VasdkCachedHttpEntry(resp, eTag, expiry))
      }
    }
    return networkResult
  }

  private fun computeExpiryMs(resp: VasdkHttpResponse, now: Long): Long {
    val cc = resp.header("Cache-Control").orEmpty()
    if (cc.contains("no-cache", ignoreCase = true) || cc.contains("no-store", ignoreCase = true)) {
      return now - 1L
    }
    val maxAgeMatch = Regex("""max-age=(\d+)""", RegexOption.IGNORE_CASE).find(cc)
    val maxAgeSec = maxAgeMatch?.groupValues?.get(1)?.toLongOrNull() ?: defaultMaxAgeSec
    return if (maxAgeSec > 0L) now + maxAgeSec * 1000L else now - 1L
  }
}
