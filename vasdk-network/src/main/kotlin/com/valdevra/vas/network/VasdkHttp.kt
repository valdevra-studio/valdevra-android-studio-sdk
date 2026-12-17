package com.valdevra.vas.network

import com.valdevra.vas.concurrency.VasdkDispatchers
import com.valdevra.vas.concurrency.VasdkTask
import com.valdevra.vas.concurrency.VasdkTaskScheduler
import com.valdevra.vas.concurrency.VasdkTaskToken
import com.valdevra.vas.core.VasdkDiagnostics
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkLogger
import com.valdevra.vas.core.VasdkResult
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.cert.Certificate
import javax.net.ssl.HttpsURLConnection

enum class VasdkHttpMethod(val wireName: String, val allowsBody: Boolean) {
  GET("GET", false),
  POST("POST", true),
  PUT("PUT", true),
  PATCH("PATCH", true),
  DELETE("DELETE", false),
  HEAD("HEAD", false),
}

data class VasdkHttpRequest(
  val url: String,
  val method: VasdkHttpMethod = VasdkHttpMethod.GET,
  val headers: Map<String, String> = emptyMap(),
  val body: ByteArray? = null,
  val connectTimeoutMs: Int = 10_000,
  val readTimeoutMs: Int = 15_000,
) {
  companion object {
    fun get(url: String, headers: Map<String, String> = emptyMap()) =
      VasdkHttpRequest(url = url, method = VasdkHttpMethod.GET, headers = headers)

    fun postJson(url: String, json: String, headers: Map<String, String> = emptyMap()) =
      VasdkHttpRequest(
        url = url,
        method = VasdkHttpMethod.POST,
        headers = headers + ("Content-Type" to "application/json; charset=utf-8"),
        body = json.toByteArray(Charsets.UTF_8),
      )

    fun queryUrl(baseUrl: String, queryParams: Map<String, String>): String {
      if (queryParams.isEmpty()) return baseUrl
      val encoded = queryParams.entries.joinToString("&") { (k, v) ->
        "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
      }
      val separator = if ('?' in baseUrl) "&" else "?"
      return "$baseUrl$separator$encoded"
    }
  }
}

data class VasdkHttpResponse(
  val statusCode: Int,
  val headers: Map<String, List<String>>,
  val body: ByteArray,
  val durationMs: Double,
) {
  val isSuccessful: Boolean get() = statusCode in 200..299
  fun bodyAsString(): String = body.toString(Charsets.UTF_8)
  fun header(name: String): String? =
    headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()
}

fun interface VasdkHttpInterceptor {
  fun intercept(chain: Chain): VasdkResult<VasdkHttpResponse>

  interface Chain {
    val request: VasdkHttpRequest
    fun proceed(request: VasdkHttpRequest): VasdkResult<VasdkHttpResponse>
  }
}

class VasdkHeaderInterceptor(
  private val defaultHeaders: Map<String, String>,
) : VasdkHttpInterceptor {
  override fun intercept(chain: VasdkHttpInterceptor.Chain): VasdkResult<VasdkHttpResponse> {
    val merged = LinkedHashMap<String, String>()
    val lowerToKey = HashMap<String, String>()
    for ((k, v) in defaultHeaders) {
      val lower = k.lowercase()
      lowerToKey[lower] = k
      merged[k] = v
    }
    for ((k, v) in chain.request.headers) {
      val lower = k.lowercase()
      val existingKey = lowerToKey[lower]
      if (existingKey != null && existingKey != k) {
        merged.remove(existingKey)
      }
      lowerToKey[lower] = k
      merged[k] = v
    }
    return chain.proceed(chain.request.copy(headers = merged))
  }
}

/**
 * SHA-256 SubjectPublicKeyInfo certificate pinner for HTTPS and WSS connections (`sha256/<base64>` pins).
 * Supports exact hosts and wildcard patterns (`*.example.com`).
 */
class VasdkCertificatePinner(
  private val pinsByHost: Map<String, Set<String>>,
) {
  fun verify(host: String, certificates: List<Certificate>): VasdkResult<Unit> {
    val lowerHost = host.lowercase()
    val expectedPins = linkedSetOf<String>()
    pinsByHost[lowerHost]?.let { expectedPins.addAll(it) }
    for ((pattern, pins) in pinsByHost) {
      val lowerPattern = pattern.lowercase()
      if (lowerPattern.startsWith("*.")) {
        val suffix = lowerPattern.removePrefix("*.")
        val firstDot = lowerHost.indexOf('.')
        if (firstDot > 0 && lowerHost.substring(firstDot + 1) == suffix) {
          expectedPins.addAll(pins)
        }
      }
    }
    if (expectedPins.isEmpty()) return VasdkResult.Success(Unit)
    for (cert in certificates) {
      val pin = sha256Pin(cert)
      if (pin in expectedPins) {
        return VasdkResult.Success(Unit)
      }
    }
    return VasdkResult.Failure(
      VasdkError.Security("TLS certificate pinning check failed for host '$host'"),
    )
  }

  companion object {
    fun sha256Pin(certificate: Certificate): String {
      val digest = MessageDigest.getInstance("SHA-256").digest(certificate.publicKey.encoded)
      return "sha256/${Base64.encodeToString(digest, Base64.NO_WRAP)}"
    }
  }
}

class VasdkLoggingInterceptor(private val tag: String = "VasdkHttp") : VasdkHttpInterceptor {
  override fun intercept(chain: VasdkHttpInterceptor.Chain): VasdkResult<VasdkHttpResponse> {
    val req = chain.request
    VasdkLogger.d(tag, "--> ${req.method.wireName} ${req.url}")
    val res = chain.proceed(req)
    res.onSuccess {
      VasdkLogger.d(tag, "<-- ${it.statusCode} ${req.url} (${"%.1f".format(it.durationMs)} ms)")
    }.onFailure {
      VasdkLogger.w(tag, "<-- FAIL ${req.url}: ${it.message}")
    }
    return res
  }
}

class VasdkRetryInterceptor(
  private val maxRetries: Int = 2,
  private val initialDelayMs: Long = 120L,
) : VasdkHttpInterceptor {
  override fun intercept(chain: VasdkHttpInterceptor.Chain): VasdkResult<VasdkHttpResponse> {
    return VasdkTaskScheduler.executeWithRetry(
      maxAttempts = maxRetries + 1,
      initialDelayMs = initialDelayMs,
    ) {
      val result = chain.proceed(chain.request)
      if (result is VasdkResult.Failure) {
        val err = result.error
        if (err is VasdkError.Network && !err.isRetryable) {
          return@executeWithRetry result
        }
      }
      result
    }
  }
}

/**
 * Lightweight, independent HTTP/HTTPS client built over standard HttpURLConnection
 * with an interceptor pipeline and structured cancellation.
 */
class VasdkHttpClient(
  private val interceptors: List<VasdkHttpInterceptor> = listOf(VasdkLoggingInterceptor()),
  private val certificatePinner: VasdkCertificatePinner? = null,
) {

  fun execute(request: VasdkHttpRequest, token: VasdkTaskToken = VasdkTaskToken()): VasdkResult<VasdkHttpResponse> {
    if (token.isCancelled) return VasdkResult.Failure(VasdkError.Cancelled())

    val terminalInterceptor = VasdkHttpInterceptor { chain ->
      performNetworkCall(chain.request, token)
    }
    val pipeline = interceptors + terminalInterceptor

    fun createChain(index: Int, req: VasdkHttpRequest): VasdkHttpInterceptor.Chain =
      object : VasdkHttpInterceptor.Chain {
        override val request: VasdkHttpRequest = req
        override fun proceed(request: VasdkHttpRequest): VasdkResult<VasdkHttpResponse> {
          if (token.isCancelled) return VasdkResult.Failure(VasdkError.Cancelled())
          return pipeline[index].intercept(createChain(index + 1, request))
        }
      }

    return pipeline.first().intercept(createChain(1, request))
  }

  fun enqueue(
    request: VasdkHttpRequest,
    token: VasdkTaskToken = VasdkTaskToken(),
  ): VasdkTask<VasdkHttpResponse> = VasdkTaskScheduler.launch(VasdkDispatchers.io, token) {
    execute(request, token).getOrThrow()
  }

  private fun performNetworkCall(request: VasdkHttpRequest, token: VasdkTaskToken): VasdkResult<VasdkHttpResponse> {
    val startNs = System.nanoTime()
    var connection: HttpURLConnection? = null
    return try {
      val url = URL(request.url)
      connection = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = request.method.wireName
        connectTimeout = request.connectTimeoutMs
        readTimeout = request.readTimeoutMs
        doInput = true
        for ((k, v) in request.headers) {
          setRequestProperty(k, v)
        }
        if (request.method.allowsBody && request.body != null) {
          doOutput = true
          outputStream.use { it.write(request.body) }
        }
      }

      val cancelBinding = token.onCancel {
        runCatching { connection.disconnect() }
      }

      try {
        val code = connection.responseCode
        if (connection is HttpsURLConnection && certificatePinner != null) {
          val pinResult = certificatePinner.verify(url.host, connection.serverCertificates.toList())
          if (pinResult is VasdkResult.Failure) {
            return pinResult
          }
        }
        val stream = if (code >= 400) connection.errorStream else connection.inputStream
        val bytes = stream?.use { input ->
          val buffer = ByteArrayOutputStream()
          val chunk = ByteArray(4096)
          while (true) {
            token.throwIfCancelled()
            val read = input.read(chunk)
            if (read == -1) break
            buffer.write(chunk, 0, read)
          }
          buffer.toByteArray()
        } ?: ByteArray(0)

        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        VasdkDiagnostics.increment("network.requests")
        val headers = connection.headerFields.filterKeys { it != null }
        val response = VasdkHttpResponse(code, headers, bytes, elapsedMs)
        if (response.isSuccessful) {
          VasdkResult.Success(response)
        } else {
          VasdkResult.Failure(
            VasdkError.Network(
              message = "HTTP $code from ${request.url}",
              statusCode = code,
              isRetryable = code >= 500 || code == 429,
            ),
          )
        }
      } finally {
        cancelBinding.dispose()
      }
    } catch (e: IOException) {
      if (token.isCancelled) {
        VasdkResult.Failure(VasdkError.Cancelled())
      } else {
        VasdkResult.Failure(
          VasdkError.Network(
            message = e.message ?: "Network I/O failure",
            isRetryable = true,
            cause = e,
          ),
        )
      }
    } catch (t: Throwable) {
      if (token.isCancelled) {
        VasdkResult.Failure(VasdkError.Cancelled())
      } else {
        VasdkResult.Failure(VasdkError.Unexpected(t.message ?: "Unexpected HTTP error", cause = t))
      }
    } finally {
      connection?.disconnect()
    }
  }
}
