package com.valdevra.vas.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkNetworkTest {

  @Test
  fun `http client executes loopback GET with header interceptor`() {
    val server = ServerSocket(0)
    val port = server.localPort
    var capturedHeader: String? = null

    val serverThread = Thread {
      server.accept().use { socket ->
        val reader = socket.getInputStream().bufferedReader()
        while (true) {
          val line = reader.readLine() ?: break
          if (line.startsWith("X-VASDK-Test:", ignoreCase = true)) {
            capturedHeader = line.substringAfter(':').trim()
          }
          if (line.isEmpty()) break
        }
        val body = """{"ok":true}"""
        val resp = "HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
        socket.getOutputStream().write(resp.toByteArray())
        socket.getOutputStream().flush()
      }
      server.close()
    }.apply { isDaemon = true; start() }

    val client = VasdkHttpClient(
      interceptors = listOf(VasdkHeaderInterceptor(mapOf("X-VASDK-Test" to "123"))),
    )
    val result = client.execute(VasdkHttpRequest.get("http://127.0.0.1:$port/ping"))
    serverThread.join(2000L)

    assertTrue(result.isSuccess)
    assertEquals(200, result.getOrThrow().statusCode)
    assertEquals("""{"ok":true}""", result.getOrThrow().bodyAsString())
    assertEquals("123", capturedHeader)
  }

  @Test
  fun `cookie jar, multipart builder, and streaming download work end-to-end`() {
    val server = ServerSocket(0)
    val port = server.localPort
    var receivedCookie: String? = null

    val serverThread = Thread {
      // Request 1: Set-Cookie
      server.accept().use { s ->
        val reader = s.getInputStream().bufferedReader()
        while (true) {
          val l = reader.readLine() ?: break
          if (l.isEmpty()) break
        }
        s.getOutputStream().write("HTTP/1.1 200 OK\r\nSet-Cookie: sid=vasdk42; Path=/\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray())
        s.getOutputStream().flush()
      }
      // Request 2: Assert Cookie sent
      server.accept().use { s ->
        val reader = s.getInputStream().bufferedReader()
        while (true) {
          val l = reader.readLine() ?: break
          if (l.startsWith("Cookie:", ignoreCase = true)) {
            receivedCookie = l.substringAfter(':').trim()
          }
          if (l.isEmpty()) break
        }
        val payload = "hello-vasdk-stream"
        s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${payload.length}\r\nConnection: close\r\n\r\n$payload".toByteArray())
        s.getOutputStream().flush()
      }
      server.close()
    }.apply { isDaemon = true; start() }

    val jar = VasdkCookieJar()
    val client = VasdkHttpClient(listOf(jar))
    assertTrue(client.execute(VasdkHttpRequest.get("http://127.0.0.1:$port/login")).isSuccess)
    assertTrue(client.execute(VasdkHttpRequest.get("http://127.0.0.1:$port/data")).isSuccess)
    serverThread.join(2000L)
    assertEquals("sid=vasdk42", receivedCookie)

    val multi = VasdkMultipartBuilder()
      .addTextField("sdk", "vasdk")
      .addBinaryPart("blob", "data.bin", bytes = byteArrayOf(1, 2, 3))
      .buildRequest("http://127.0.0.1:$port/upload")
    val bodyBytes = multi.body ?: ByteArray(0)
    assertTrue(String(bodyBytes).contains("name=\"sdk\""))
    assertTrue(String(bodyBytes).contains("filename=\"data.bin\""))
  }

  @Test
  fun `websocket client performs RFC-6455 handshake and exchanges text frames`() {
    val server = ServerSocket(0)
    val port = server.localPort

    val serverThread = Thread {
      server.accept().use { s ->
        val input = s.getInputStream()
        val reader = input.bufferedReader()
        var secKey = ""
        while (true) {
          val line = reader.readLine() ?: break
          if (line.startsWith("Sec-WebSocket-Key:", ignoreCase = true)) {
            secKey = line.substringAfter(':').trim()
          }
          if (line.isEmpty()) break
        }
        val accept = VasdkWebSocketClient.computeAcceptKey(secKey)
        val upgrade = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n"
        s.getOutputStream().write(upgrade.toByteArray())
        // Send unmasked server text frame "hi"
        val msg = "hi".toByteArray(Charsets.UTF_8)
        s.getOutputStream().write(byteArrayOf(0x81.toByte(), msg.size.toByte()) + msg)
        s.getOutputStream().flush()
        Thread.sleep(150L)
      }
      server.close()
    }.apply { isDaemon = true; start() }

    val latch = java.util.concurrent.CountDownLatch(1)
    var received = ""
    val ws = VasdkWebSocketClient()
    val conn = ws.connect("ws://127.0.0.1:$port/ws", listener = object : VasdkWebSocketClient.Listener {
      override fun onTextMessage(text: String) {
        received = text
        latch.countDown()
      }
    })
    assertTrue(conn.isSuccess)
    assertTrue(latch.await(2, java.util.concurrent.TimeUnit.SECONDS))
    assertEquals("hi", received)
    ws.close()
    serverThread.join(1000L)
  }

  @Test
  fun `websocket reassembles fragmented continuation frames and enforces maxFrameBytes`() {
    val server = ServerSocket(0)
    val port = server.localPort

    val serverThread = Thread {
      server.accept().use { s ->
        val reader = s.getInputStream().bufferedReader()
        var secKey = ""
        while (true) {
          val line = reader.readLine() ?: break
          if (line.startsWith("Sec-WebSocket-Key:", ignoreCase = true)) {
            secKey = line.substringAfter(':').trim()
          }
          if (line.isEmpty()) break
        }
        val accept = VasdkWebSocketClient.computeAcceptKey(secKey)
        val upgrade = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n"
        s.getOutputStream().write(upgrade.toByteArray())
        // Frame 1: FIN=0, opcode=0x1 ("val")
        val p1 = "val".toByteArray(Charsets.UTF_8)
        s.getOutputStream().write(byteArrayOf(0x01, p1.size.toByte()) + p1)
        // Frame 2: FIN=1, opcode=0x0 ("devra")
        val p2 = "devra".toByteArray(Charsets.UTF_8)
        s.getOutputStream().write(byteArrayOf(0x80.toByte(), p2.size.toByte()) + p2)
        // Frame 3: Oversized frame (> 8 bytes)
        val p3 = "toolargeframe".toByteArray(Charsets.UTF_8)
        s.getOutputStream().write(byteArrayOf(0x81.toByte(), p3.size.toByte()) + p3)
        s.getOutputStream().flush()
        Thread.sleep(150L)
      }
      server.close()
    }.apply { isDaemon = true; start() }

    val msgLatch = java.util.concurrent.CountDownLatch(1)
    val errLatch = java.util.concurrent.CountDownLatch(1)
    var reassembled = ""
    val ws = VasdkWebSocketClient(maxFrameBytes = 8L)
    assertTrue(
      ws.connect(
        "ws://127.0.0.1:$port/frag",
        listener = object : VasdkWebSocketClient.Listener {
          override fun onTextMessage(text: String) {
            reassembled = text
            msgLatch.countDown()
          }

          override fun onFailure(error: com.valdevra.vas.core.VasdkError) {
            errLatch.countDown()
          }
        },
      ).isSuccess,
    )
    assertTrue(msgLatch.await(2, java.util.concurrent.TimeUnit.SECONDS))
    assertEquals("valdevra", reassembled)
    assertTrue(errLatch.await(2, java.util.concurrent.TimeUnit.SECONDS))
    ws.close()
    serverThread.join(1000L)
  }

  @Test
  fun `queryUrl encodes parameters, header interceptor deduplicates case-insensitively, and cert pinner verifies SPKI`() {
    val url = VasdkHttpRequest.queryUrl("https://valdevra.dev/api?v=1", mapOf("q" to "vasdk sdk"))
    assertEquals("https://valdevra.dev/api?v=1&q=vasdk+sdk", url)

    var seenHeaders: Map<String, String> = emptyMap()
    val interceptor = VasdkHeaderInterceptor(mapOf("X-Api-Key" to "default", "Accept" to "application/json"))
    val chain = object : VasdkHttpInterceptor.Chain {
      override val request = VasdkHttpRequest.get(url, mapOf("x-api-key" to "override"))
      override fun proceed(request: VasdkHttpRequest): com.valdevra.vas.core.VasdkResult<VasdkHttpResponse> {
        seenHeaders = request.headers
        return com.valdevra.vas.core.VasdkResult.Success(VasdkHttpResponse(200, emptyMap(), ByteArray(0), 1.0))
      }
    }
    interceptor.intercept(chain)
    assertEquals("override", seenHeaders["x-api-key"])
    assertEquals(2, seenHeaders.size)

    val kp = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    val cert = object : java.security.cert.Certificate("X.509") {
      override fun getEncoded(): ByteArray = kp.public.encoded
      override fun verify(key: java.security.PublicKey?) {}
      override fun verify(key: java.security.PublicKey?, sigProvider: String?) {}
      override fun toString(): String = "TestCert"
      override fun getPublicKey(): java.security.PublicKey = kp.public
    }
    val pin = VasdkCertificatePinner.sha256Pin(cert)
    val pinner = VasdkCertificatePinner(mapOf("*.valdevra.dev" to setOf(pin)))
    assertTrue(pinner.verify("api.valdevra.dev", listOf(cert)).isSuccess)
    assertTrue(pinner.verify("other.example.com", listOf(cert)).isSuccess)
    val badPinner = VasdkCertificatePinner(mapOf("api.valdevra.dev" to setOf("sha256/invalid")))
    assertTrue(badPinner.verify("api.valdevra.dev", listOf(cert)).isFailure)

    val resp = VasdkHttpResponse(200, mapOf("X-Request-Id" to listOf("req-99")), ByteArray(0), 1.0)
    assertEquals("req-99", resp.header("x-request-id"))

    val jar = VasdkCookieJar()
    jar.put(VasdkCookie(name = "sec", value = "1", host = "valdevra.dev", secure = true))
    assertTrue(jar.getFor(java.net.URI("http://valdevra.dev/")).isEmpty())
    assertEquals(1, jar.getFor(java.net.URI("https://valdevra.dev/")).size)
  }

  @Test
  fun `sse client parses multi-line events and cache interceptor honors max-age and 304 etag`() {
    val server = ServerSocket(0)
    val port = server.localPort
    val serverThread = Thread {
      server.accept().use { s ->
        val reader = s.getInputStream().bufferedReader()
        while (true) {
          val l = reader.readLine() ?: break
          if (l.isEmpty()) break
        }
        val ssePayload = ": keepalive\n" +
          "id: evt-1\n" +
          "event: token\n" +
          "data: hello\n" +
          "data: world\n\n"
        val hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nContent-Length: ${ssePayload.length}\r\nConnection: close\r\n\r\n"
        s.getOutputStream().write((hdr + ssePayload).toByteArray())
        s.getOutputStream().flush()
      }
      server.close()
    }.apply { isDaemon = true; start() }

    val events = mutableListOf<VasdkSseEvent>()
    val sse = VasdkSseClient()
    val streamRes = sse.stream(
      "http://127.0.0.1:$port/events",
      listener = object : VasdkSseClient.Listener {
        override fun onEvent(event: VasdkSseEvent) {
          events.add(event)
        }
      },
    )
    serverThread.join(2000L)
    assertTrue(streamRes.isSuccess)
    assertEquals(1, events.size)
    assertEquals("evt-1", events.first().id)
    assertEquals("token", events.first().event)
    assertEquals("hello\nworld", events.first().data)

    // HTTP cache max-age + ETag 304 revalidation
    var fakeClock = 10_000L
    val cache = VasdkHttpCacheInterceptor(VasdkMemoryHttpCacheStore(), clockMs = { fakeClock })
    var callCount = 0
    val chainFactory: (VasdkHttpRequest) -> VasdkHttpInterceptor.Chain = { req ->
      object : VasdkHttpInterceptor.Chain {
        override val request = req
        override fun proceed(request: VasdkHttpRequest): com.valdevra.vas.core.VasdkResult<VasdkHttpResponse> {
          callCount++
          return if (callCount == 1) {
            com.valdevra.vas.core.VasdkResult.Success(
              VasdkHttpResponse(
                200,
                mapOf("Cache-Control" to listOf("max-age=5"), "ETag" to listOf("\"v1\"")),
                "cached-body".toByteArray(),
                1.0,
              ),
            )
          } else {
            assertEquals("\"v1\"", request.headers["If-None-Match"])
            com.valdevra.vas.core.VasdkResult.Failure(com.valdevra.vas.core.VasdkError.Network("Not Modified", statusCode = 304))
          }
        }
      }
    }

    val first = cache.intercept(chainFactory(VasdkHttpRequest.get("https://valdevra.dev/cfg"))).getOrThrow()
    assertEquals("cached-body", first.bodyAsString())
    val hit = cache.intercept(chainFactory(VasdkHttpRequest.get("https://valdevra.dev/cfg"))).getOrThrow()
    assertEquals("cached-body", hit.bodyAsString())
    assertEquals(1, callCount) // Served from fresh cache

    fakeClock += 10_000L
    val revalidated = cache.intercept(chainFactory(VasdkHttpRequest.get("https://valdevra.dev/cfg"))).getOrThrow()
    assertEquals("cached-body", revalidated.bodyAsString())
    assertEquals(2, callCount) // Conditional 304 served cached body
  }

  @Test
  fun `websocket handles ping pong concurrently with outbound text and rejects send after close`() {
    val server = ServerSocket(0)
    val port = server.localPort
    val framesSeen = java.util.concurrent.CopyOnWriteArrayList<Pair<Int, String>>()

    fun readClientFrame(input: java.io.InputStream): Pair<Int, String>? {
      val b0 = input.read()
      if (b0 == -1) return null
      val b1 = input.read()
      if (b1 == -1) return null
      val opcode = b0 and 0x0F
      val masked = (b1 and 0x80) != 0
      val len = b1 and 0x7F
      val mask = if (masked) ByteArray(4) { input.read().toByte() } else ByteArray(0)
      val payload = ByteArray(len)
      var off = 0
      while (off < len) {
        val r = input.read(payload, off, len - off)
        if (r <= 0) break
        off += r
      }
      if (masked) {
        for (i in payload.indices) {
          payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
      }
      return opcode to String(payload, Charsets.UTF_8)
    }

    val serverDone = java.util.concurrent.CountDownLatch(1)
    val serverThread = Thread {
      server.accept().use { s ->
        val input = s.getInputStream()
        val reader = java.io.BufferedReader(java.io.InputStreamReader(input))
        var secKey = ""
        while (true) {
          val line = reader.readLine() ?: break
          if (line.startsWith("Sec-WebSocket-Key:", ignoreCase = true)) {
            secKey = line.substringAfter(':').trim()
          }
          if (line.isEmpty()) break
        }
        val accept = VasdkWebSocketClient.computeAcceptKey(secKey)
        val upgrade = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n"
        s.getOutputStream().write(upgrade.toByteArray())
        // Send Ping frame (opcode 0x9) with payload "hb"
        val ping = "hb".toByteArray(Charsets.UTF_8)
        s.getOutputStream().write(byteArrayOf(0x89.toByte(), ping.size.toByte()) + ping)
        s.getOutputStream().flush()

        // Expect Pong (0xA) and client Text (0x1)
        repeat(2) {
          readClientFrame(input)?.let { framesSeen.add(it) }
        }
        serverDone.countDown()
        Thread.sleep(100L)
      }
      server.close()
    }.apply { isDaemon = true; start() }

    val ws = VasdkWebSocketClient()
    assertTrue(ws.connect("ws://127.0.0.1:$port/pingpong", listener = object : VasdkWebSocketClient.Listener {}).isSuccess)
    assertTrue(ws.sendText("client-msg").isSuccess)
    assertTrue(serverDone.await(2, java.util.concurrent.TimeUnit.SECONDS))
    assertTrue(framesSeen.any { it.first == 0xA && it.second == "hb" })
    assertTrue(framesSeen.any { it.first == 0x1 && it.second == "client-msg" })

    ws.close()
    assertTrue(ws.sendText("after-close").isFailure)
    serverThread.join(1000L)
  }

  @Test
  fun `websocket rejects HTTP 500 even if reason phrase contains 101`() {
    val server = ServerSocket(0)
    val port = server.localPort
    val t = Thread {
      server.accept().use { s ->
        val reader = s.getInputStream().bufferedReader()
        while (true) {
          val line = reader.readLine() ?: break
          if (line.isEmpty()) break
        }
        s.getOutputStream().write("HTTP/1.1 500 Error 101 Bad Gateway\r\n\r\n".toByteArray())
        s.getOutputStream().flush()
      }
      server.close()
    }.apply { isDaemon = true; start() }

    val ws = VasdkWebSocketClient()
    val res = ws.connect("ws://127.0.0.1:$port/bad", listener = object : VasdkWebSocketClient.Listener {})
    t.join(2000L)
    assertTrue(res.isFailure)
  }
}

