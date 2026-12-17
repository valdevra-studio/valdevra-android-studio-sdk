package com.example.studio

import android.app.Application
import android.content.ContentValues
import androidx.lifecycle.AndroidViewModel
import com.valdevra.vas.architecture.VasdkBindingInfo
import com.valdevra.vas.architecture.VasdkContainer
import com.valdevra.vas.architecture.VasdkNavEntry
import com.valdevra.vas.architecture.VasdkNavigator
import com.valdevra.vas.concurrency.VasdkDispatchers
import com.valdevra.vas.concurrency.VasdkMutableState
import com.valdevra.vas.concurrency.VasdkTaskScheduler
import com.valdevra.vas.core.VasdkCapability
import com.valdevra.vas.core.VasdkCompositeDisposable
import com.valdevra.vas.core.VasdkDiagnostics
import com.valdevra.vas.core.VasdkLogEntry
import com.valdevra.vas.core.VasdkLogger
import com.valdevra.vas.core.VasdkMetricSnapshot
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.data.VasdkDatabase
import com.valdevra.vas.data.VasdkJson
import com.valdevra.vas.data.VasdkMemoryCache
import com.valdevra.vas.network.VasdkConnectivityMonitor
import com.valdevra.vas.network.VasdkHeaderInterceptor
import com.valdevra.vas.network.VasdkHttpClient
import com.valdevra.vas.network.VasdkHttpRequest
import com.valdevra.vas.network.VasdkLoggingInterceptor
import com.valdevra.vas.network.VasdkNetworkTransport
import com.valdevra.vas.network.VasdkRetryInterceptor
import com.valdevra.vas.platform.VasdkDeviceCapabilities
import com.valdevra.vas.platform.VasdkDeviceProfile
import com.valdevra.vas.runtime.VasdkModuleDescriptor
import com.valdevra.vas.runtime.VasdkRuntime
import com.valdevra.vas.runtime.VasdkRuntimeState
import com.valdevra.vas.security.VasdkAesGcmCipher
import com.valdevra.vas.security.VasdkHashing
import com.valdevra.vas.security.VasdkKeyStore
import com.valdevra.vas.services.VasdkHealthMonitor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.ServerSocket
import javax.crypto.SecretKey

data class VasdkDataRecord(
  val id: Long,
  val title: String,
  val payload: String,
  val createdAtMs: Long,
)

data class NativeCanvasModel(
  val counter: Int = 6,
  val series: List<Float> = listOf(18f, 34f, 28f, 52f, 44f, 68f, 62f, 84f),
  val switchOn: Boolean = true,
  val sliderLevel: Float = 0.65f,
  val noteText: String = "VAS Native Canvas",
)

data class VasdkStudioUiState(
  val darkTheme: Boolean = true,
  val runtimeState: VasdkRuntimeState = VasdkRuntimeState.UNINITIALIZED,
  val sdkVersion: String = "0.1.0",
  val startupMs: Double = 0.0,
  val modules: List<VasdkModuleDescriptor> = emptyList(),
  val capabilities: List<VasdkCapability> = emptyList(),
  val metrics: VasdkMetricSnapshot = VasdkMetricSnapshot(emptyMap(), emptyMap()),
  val deviceProfile: VasdkDeviceProfile? = null,
  val healthSummary: String = "",
  val logs: List<VasdkLogEntry> = emptyList(),
  val verificationResults: List<VasdkModuleCheck> = emptyList(),
  val isVerifying: Boolean = false,
  val nativeCounter: Int = 6,
  val nativeThemePreset: Int = 0, // 0=Obsidian, 1=Daylight, 2=AmberNight
  val nativeTreeDump: String = "",
  val records: List<VasdkDataRecord> = emptyList(),
  val cryptoPlaintext: String = "vasdk-secret-token-2026",
  val cryptoCiphertext: String = "",
  val cryptoDecrypted: String = "",
  val cryptoSha256: String = "",
  val cryptoSourceLabel: String = "AndroidKeyStore AES-256-GCM",
  val navStack: List<VasdkNavEntry> = emptyList(),
  val diBindings: List<VasdkBindingInfo> = emptyList(),
  val connectivityTransport: VasdkNetworkTransport = VasdkNetworkTransport.NONE,
  val networkStatus: String = "Ready — tap Run HTTP Loopback Benchmark",
  val isNetworkRunning: Boolean = false,
)

class VasdkStudioViewModel(application: Application) : AndroidViewModel(application) {

  private val db = VasdkDatabase(
    context = application,
    name = "vasdk_studio.db",
    version = 1,
    onCreateSql = listOf(
      """
      CREATE TABLE IF NOT EXISTS vasdk_records (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        title TEXT NOT NULL,
        payload TEXT NOT NULL,
        created_at_ms INTEGER NOT NULL
      )
      """.trimIndent(),
    ),
  )

  private val cache = VasdkMemoryCache<String, String>(maxEntries = 32, defaultTtlMs = 60_000L)
  private val connectivityMonitor = VasdkConnectivityMonitor(application)
  private val navigator = VasdkNavigator("studio/home").apply {
    registerDeepLink("vasdk://module/{name}", "studio/module_detail")
  }
  private val container = VasdkContainer().apply {
    singleton { db }
    singleton { cache }
    factory { VasdkHttpClient() }
    scoped { navigator }
  }

  private val fallbackKey: SecretKey by lazy { VasdkAesGcmCipher.generateInMemoryAes256Key() }
  private var cipherSourceLabel: String = "AndroidKeyStore AES-256-GCM"
  private val cipher: VasdkAesGcmCipher by lazy {
    when (val res = VasdkKeyStore.createKeystoreCipher("vasdk_studio_master_key")) {
      is VasdkResult.Success -> {
        cipherSourceLabel = "AndroidKeyStore AES-256-GCM"
        res.value
      }
      is VasdkResult.Failure -> {
        cipherSourceLabel = "In-Memory AES-256-GCM (JVM fallback)"
        VasdkAesGcmCipher { fallbackKey }
      }
    }
  }

  val nativeCanvasState = VasdkMutableState(NativeCanvasModel())

  private val disposables = VasdkCompositeDisposable()

  private val _uiState = MutableStateFlow(VasdkStudioUiState())
  val uiState: StateFlow<VasdkStudioUiState> = _uiState.asStateFlow()

  init {
    seedDatabaseIfEmpty()
    disposables.add(
      navigator.state.observe { stack ->
        _uiState.update { it.copy(navStack = stack.entries) }
      },
    )
    disposables.add(
      nativeCanvasState.observe { model ->
        _uiState.update { it.copy(nativeCounter = model.counter) }
      },
    )
    runCryptoDemo(_uiState.value.cryptoPlaintext)
    refreshDiagnostics()
  }

  private fun seedDatabaseIfEmpty() {
    val countRes = db.count("vasdk_records")
    if (countRes is VasdkResult.Success && countRes.value == 0L) {
      insertRecord("VasdkCore", "Zero external deps • SemVer & VasdkResult")
      insertRecord("VasdkUi", "Independent Canvas layout, Bezier sparkline & gauges")
    }
    loadRecords()
  }

  fun verifyAllSdkModules() {
    if (_uiState.value.isVerifying) return
    _uiState.update { it.copy(isVerifying = true) }
    VasdkTaskScheduler.launch(VasdkDispatchers.io) {
      val results = VasdkVerifier.runAll(getApplication())
      VasdkLogger.i(
        "VasdkVerifier",
        "Verified ${results.count { it.passed }}/${results.size} SDK modules",
      )
      VasdkDispatchers.main.dispatch {
        _uiState.update {
          it.copy(
            verificationResults = results,
            isVerifying = false,
          )
        }
        refreshDiagnostics()
      }
    }
  }

  fun toggleAppTheme() {
    _uiState.update { it.copy(darkTheme = !it.darkTheme) }
  }

  fun selectNativeThemePreset(preset: Int) {
    _uiState.update { it.copy(nativeThemePreset = preset) }
  }

  fun stepNativeCounter(delta: Int) {
    nativeCanvasState.update { current ->
      val nextCount = (current.counter + delta).coerceIn(1, 20)
      val nextPoint = (20f + nextCount * 4.2f + (if (delta > 0) 9f else -6f)).coerceIn(10f, 100f)
      val nextSeries = (current.series.drop(1) + nextPoint)
      current.copy(counter = nextCount, series = nextSeries)
    }
    VasdkDiagnostics.increment("native_ui.interactions")
  }

  fun toggleNativeSwitch(enabled: Boolean) {
    nativeCanvasState.update { it.copy(switchOn = enabled) }
  }

  fun updateNativeSlider(level: Float) {
    val clamped = level.coerceIn(0f, 1f)
    val mappedCounter = (clamped * 19f + 1f).toInt().coerceIn(1, 20)
    nativeCanvasState.update { it.copy(sliderLevel = clamped, counter = mappedCounter) }
  }

  fun updateNativeNote(text: String) {
    nativeCanvasState.update { it.copy(noteText = text) }
  }

  fun resetNativeCounter() {
    nativeCanvasState.set(NativeCanvasModel())
  }

  fun updateTreeDump(dump: String) {
    _uiState.update { it.copy(nativeTreeDump = dump) }
  }

  fun refreshDiagnostics() {
    val runtime = VasdkRuntime.currentOrNull()
    val profile = VasdkDeviceCapabilities.inspect(getApplication())
    val health = VasdkHealthMonitor.snapshot(getApplication())
    val heapPct = (health.memory.heapUsageRatio * 100f).toInt()
    val summary = "${health.adaptiveProfile.formFactor} • Heap ${heapPct}% • Locale ${health.activeLocale} • Healthy=${health.isHealthy}"
    _uiState.update {
      it.copy(
        runtimeState = runtime?.state ?: VasdkRuntimeState.UNINITIALIZED,
        sdkVersion = runtime?.version?.toString() ?: "0.1.0",
        startupMs = runtime?.startupDurationMs ?: 0.0,
        modules = runtime?.registeredModules().orEmpty(),
        capabilities = runtime?.capabilities?.all().orEmpty(),
        metrics = VasdkDiagnostics.snapshot(),
        deviceProfile = profile,
        healthSummary = summary,
        logs = VasdkLogger.ringBuffer.snapshot().asReversed().take(30),
        diBindings = container.registeredBindings(),
        connectivityTransport = connectivityMonitor.currentTransport(),
      )
    }
  }

  fun insertRecord(title: String, payload: String) {
    if (title.isBlank()) return
    val values = ContentValues().apply {
      put("title", title.trim())
      put("payload", payload.trim().ifBlank { "Recorded via VasdkDatabase" })
      put("created_at_ms", System.currentTimeMillis())
    }
    db.insert("vasdk_records", values)
    VasdkLogger.i("VasdkData", "Inserted SQLite record: $title")
    loadRecords()
    refreshDiagnostics()
  }

  fun deleteRecord(id: Long) {
    db.delete("vasdk_records", "id = ?", arrayOf(id.toString()))
    loadRecords()
    refreshDiagnostics()
  }

  private fun loadRecords() {
    val result = db.query("SELECT id, title, payload, created_at_ms FROM vasdk_records ORDER BY id DESC") { cursor ->
      VasdkDataRecord(
        id = cursor.getLong(0),
        title = cursor.getString(1),
        payload = cursor.getString(2),
        createdAtMs = cursor.getLong(3),
      )
    }
    if (result is VasdkResult.Success) {
      _uiState.update { it.copy(records = result.value) }
    }
  }

  fun runCryptoDemo(plaintext: String) {
    val sha = VasdkHashing.sha256Hex(plaintext)
    val encrypted = cipher.encryptString(plaintext).getOrNull().orEmpty()
    val decrypted = if (encrypted.isNotEmpty()) cipher.decryptString(encrypted).getOrNull().orEmpty() else ""
    VasdkDiagnostics.increment("security.encrypt_ops")
    _uiState.update {
      it.copy(
        cryptoPlaintext = plaintext,
        cryptoCiphertext = encrypted,
        cryptoDecrypted = decrypted,
        cryptoSha256 = sha,
        cryptoSourceLabel = cipherSourceLabel,
      )
    }
  }

  fun pushNavRoute(route: String) {
    navigator.navigate(route)
  }

  fun triggerDeepLink(moduleName: String) {
    navigator.navigateDeepLink("vasdk://module/$moduleName?source=studio")
  }

  fun popNavRoute() {
    navigator.popBackStack()
  }

  fun runLoopbackNetworkBenchmark() {
    if (_uiState.value.isNetworkRunning) return
    _uiState.update { it.copy(isNetworkRunning = true, networkStatus = "Running loopback HTTP/1.1 request...") }

    VasdkTaskScheduler.launch(VasdkDispatchers.io) {
      val server = ServerSocket(0)
      val port = server.localPort
      val serverThread = Thread {
        runCatching {
          server.accept().use { socket ->
            val reader = socket.getInputStream().bufferedReader()
            while (true) {
              val line = reader.readLine() ?: break
              if (line.isEmpty()) break
            }
            val body = VasdkJson.buildObject {
              put("sdk", "VAS — Valdevra Android Studio SDK")
              put("artifact", "com.valdevra:valdevra-android-studio-sdk")
              put("status", "ok")
              put("transport", "HttpURLConnection")
            }
            val httpResp = "HTTP/1.1 200 OK\r\n" +
              "Content-Type: application/json\r\n" +
              "Content-Length: ${body.toByteArray().size}\r\n" +
              "Connection: close\r\n\r\n$body"
            socket.getOutputStream().write(httpResp.toByteArray(Charsets.UTF_8))
            socket.getOutputStream().flush()
          }
        }
        runCatching { server.close() }
      }.apply { isDaemon = true; start() }

      val client = VasdkHttpClient(
        interceptors = listOf(
          VasdkHeaderInterceptor(mapOf("X-VASDK-Client" to "0.1.0")),
          VasdkLoggingInterceptor(),
          VasdkRetryInterceptor(maxRetries = 1),
        ),
      )

      val result = client.execute(VasdkHttpRequest.get("http://127.0.0.1:$port/vasdk/health"))
      serverThread.join(1000L)

      val statusMsg = result.fold(
        onSuccess = { resp ->
          "HTTP ${resp.statusCode} in ${"%.2f".format(resp.durationMs)} ms\n${resp.bodyAsString()}"
        },
        onFailure = { err ->
          "Failed: ${err.code} — ${err.message}"
        },
      )

      VasdkDispatchers.main.dispatch {
        _uiState.update { it.copy(isNetworkRunning = false, networkStatus = statusMsg) }
        refreshDiagnostics()
      }
    }
  }

  override fun onCleared() {
    super.onCleared()
    disposables.dispose()
    container.dispose()
    db.dispose()
  }
}
