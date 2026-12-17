package com.example.studio

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.view.View
import com.valdevra.vas.ai.VasdkAgent
import com.valdevra.vas.ai.VasdkAiMessage
import com.valdevra.vas.ai.VasdkAiProvider
import com.valdevra.vas.ai.VasdkAiRequest
import com.valdevra.vas.ai.VasdkAiResponse
import com.valdevra.vas.ai.VasdkAiUsage
import com.valdevra.vas.architecture.VasdkContainer
import com.valdevra.vas.architecture.VasdkMultiStackNavigator
import com.valdevra.vas.architecture.VasdkNavGuardDecision
import com.valdevra.vas.architecture.VasdkNavigator
import com.valdevra.vas.compat.VasdkJsBridge
import com.valdevra.vas.compat.VasdkNpmCompatibilityAnalyzer
import com.valdevra.vas.compat.VasdkNpmCompatibilityLevel
import com.valdevra.vas.concurrency.VasdkMutableState
import com.valdevra.vas.concurrency.VasdkStore
import com.valdevra.vas.concurrency.VasdkTaskScheduler
import com.valdevra.vas.concurrency.VasdkTaskToken
import com.valdevra.vas.concurrency.map
import com.valdevra.vas.core.VasdkCapabilityContract
import com.valdevra.vas.core.VasdkCapabilityDescriptor
import com.valdevra.vas.core.VasdkCapabilityState
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.VasdkVersion
import com.valdevra.vas.core.runCatchingVasdk
import com.valdevra.vas.data.VasdkBinaryCodec
import com.valdevra.vas.data.VasdkDatabase
import com.valdevra.vas.data.VasdkJson
import com.valdevra.vas.data.VasdkMemoryCache
import com.valdevra.vas.data.VasdkXml
import com.valdevra.vas.data.VasdkXmlNode
import com.valdevra.vas.hardware.VasdkLocationClient
import com.valdevra.vas.hardware.VasdkNfcReader
import com.valdevra.vas.hardware.VasdkSensorHub
import com.valdevra.vas.media.VasdkBitmapDecoder
import com.valdevra.vas.media.VasdkCameraController
import com.valdevra.vas.network.VasdkHeaderInterceptor
import com.valdevra.vas.network.VasdkHttpClient
import com.valdevra.vas.network.VasdkHttpRequest
import com.valdevra.vas.platform.VasdkClipboard
import com.valdevra.vas.platform.VasdkDeviceCapabilities
import com.valdevra.vas.runtime.VasdkLifecycleEvent
import com.valdevra.vas.runtime.VasdkLifecycleOwner
import com.valdevra.vas.runtime.VasdkLifecycleRegistry
import com.valdevra.vas.runtime.VasdkLifecycleState
import com.valdevra.vas.runtime.VasdkRuntime
import com.valdevra.vas.runtime.VasdkRuntimeState
import com.valdevra.vas.runtime.VasdkStateStore
import com.valdevra.vas.security.VasdkAesGcmCipher
import com.valdevra.vas.security.VasdkHashing
import com.valdevra.vas.security.VasdkInputValidator
import com.valdevra.vas.services.VasdkAdaptiveInspector
import com.valdevra.vas.services.VasdkBatteryMonitor
import com.valdevra.vas.services.VasdkFormatter
import com.valdevra.vas.services.VasdkHealthMonitor
import com.valdevra.vas.services.VasdkMemoryMonitor
import com.valdevra.vas.ui.VasdkAlignment
import com.valdevra.vas.ui.VasdkHostView
import com.valdevra.vas.ui.VasdkModifier
import com.valdevra.vas.ui.VasdkTextSpan
import com.valdevra.vas.ui.VasdkTheme
import com.valdevra.vas.ui.vasdkUi
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.util.Locale

data class VasdkModuleCheck(
  val moduleId: String,
  val summary: String,
  val passed: Boolean,
  val durationMs: Double,
  val detail: String,
)

/**
 * Live in-app verification suite exercising every runtime VASDK module end-to-end.
 */
object VasdkVerifier {

  fun runAll(context: Context): List<VasdkModuleCheck> = listOf(
    verifyCore(),
    verifyConcurrency(),
    verifyRuntime(),
    verifyArchitecture(),
    verifyNativeUi(context),
    verifyData(context),
    verifyNetwork(),
    verifySecurity(),
    verifyPlatform(context),
    verifyMedia(context),
    verifyHardware(context),
    verifyServices(context),
    verifyAi(),
    verifyCompat(),
  )

  private inline fun timedCheck(
    moduleId: String,
    summary: String,
    block: () -> String,
  ): VasdkModuleCheck {
    val start = System.nanoTime()
    return try {
      val detail = block()
      val ms = (System.nanoTime() - start) / 1_000_000.0
      VasdkModuleCheck(moduleId, summary, true, ms, detail)
    } catch (t: Throwable) {
      val ms = (System.nanoTime() - start) / 1_000_000.0
      VasdkModuleCheck(moduleId, summary, false, ms, t.message ?: t::class.java.simpleName)
    }
  }

  private fun verifyCore() = timedCheck(":vasdk-core", "SemVer, VasdkResult & Diagnostics") {
    val v = VasdkVersion.parse("1.4.2")
    check(v.isCompatibleWith(VasdkVersion(1, 0, 0)))
    check(!VasdkVersion(0, 2, 0).isCompatibleWith(VasdkVersion(0, 1, 0)))
    check(VasdkVersion.parse("1.0.0-alpha.10") > VasdkVersion.parse("1.0.0-alpha.2"))
    val res = runCatchingVasdk { 21 * 2 }.map { it + 8 }
    check(res.getOrThrow() == 50)
    "SemVer=$v, Result=50"
  }

  private fun verifyConcurrency() = timedCheck(":vasdk-concurrency", "Observable, Token & Retry") {
    val state = VasdkMutableState(10)
    val mapped = state.map { it * 3 }
    state.set(12)
    check(mapped.value == 36)

    val parent = VasdkTaskToken()
    val child = parent.createChild()
    parent.cancel()
    check(child.isCancelled)

    val retried = VasdkTaskScheduler.executeWithRetry(maxAttempts = 2, initialDelayMs = 0L) { attempt ->
      if (attempt == 1) VasdkResult.Failure(com.valdevra.vas.core.VasdkError.Io("retry"))
      else VasdkResult.Success("ok")
    }
    check(retried.getOrNull() == "ok")

    val store = VasdkStore(1) { s, a: Int -> s + a }
    check(store.dispatch(4) == 5)
    store.dispose()
    "Observable=36, Store=5, TreeCancel=OK"
  }

  private fun verifyRuntime() = timedCheck(":vasdk-runtime", "Lifecycle, ACA, Optimization & Bootstrap") {
    val rt = VasdkRuntime.require()
    check(rt.state == VasdkRuntimeState.RUNNING)
    val owner = object : VasdkLifecycleOwner {
      val reg = VasdkLifecycleRegistry(this)
      override val vasdkLifecycle get() = reg
    }
    owner.reg.handleEvent(VasdkLifecycleEvent.ON_CREATE)
    owner.reg.handleEvent(VasdkLifecycleEvent.ON_START)
    owner.reg.handleEvent(VasdkLifecycleEvent.ON_RESUME)
    check(owner.vasdkLifecycle.currentState.isAtLeast(VasdkLifecycleState.RESUMED))
    val store = VasdkStateStore().apply { putString("k", "vasdk") }
    val restored = VasdkStateStore(store.saveToBundle())
    check(restored.getString("k") == "vasdk")

    val capId = "studio.aca.verify"
    rt.capabilityManager.register(
      object : VasdkCapabilityContract<String> {
        override val descriptor = VasdkCapabilityDescriptor(id = capId)
        override fun create() = VasdkResult.Success("aca-ok")
      },
    )
    check(rt.capabilityManager.activate(capId).getOrThrow() == "aca-ok")
    check(rt.capabilityManager.stateOf(capId) == VasdkCapabilityState.ACTIVE)
    rt.capabilityManager.disposeCapability(capId)
    val policy = rt.optimizationEngine.refresh()
    "${rt.registeredModules().size} modules RUNNING, Policy=${policy.level}"
  }

  private fun verifyArchitecture() = timedCheck(":vasdk-architecture", "Container DI & Deep-Link Nav") {
    val container = VasdkContainer()
    container.singleton { "vasdk-di-ok" }
    check(container.contains<String>())
    check(container.resolve<String>() == "vasdk-di-ok")

    val nav = VasdkNavigator("home")
    nav.registerDeepLink("vasdk://sdk/{mod}", "detail")
    check(nav.navigateDeepLink("vasdk://sdk/vasdk-ui?mode=pro"))
    check(nav.current?.arg("mod") == "vasdk-ui")

    nav.addGuard { _, target, _ ->
      if (target == "locked") VasdkNavGuardDecision.Cancel() else VasdkNavGuardDecision.Allow
    }
    check(!nav.navigate("locked"))

    val store = VasdkStateStore()
    nav.saveTo(store)
    val restored = VasdkNavigator("home")
    check(restored.restoreFrom(store))
    check(restored.current?.arg("mode") == "pro")
    restored.replace("detail-v2", mapOf("step" to "2"))
    check(restored.current?.intArg("step") == 2)

    val multiNav = VasdkMultiStackNavigator("home", mapOf("home" to "feed", "tools" to "doctor"))
    multiNav.switchStack("tools")
    check(multiNav.currentEntry?.route == "doctor")
    container.dispose()
    "DI=OK, MultiStack=${multiNav.currentEntry?.route}"
  }

  private fun verifyNativeUi(context: Context) = timedCheck(":vasdk-ui", "Offscreen Canvas Measure & Draw") {
    val host = VasdkHostView(context)
    host.setTheme(VasdkTheme.Dark)
    host.setContent { theme ->
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().padding(12f)) {
        row(modifier = VasdkModifier.Empty.fillMaxWidth()) {
          badge("VASDK")
          spacer(modifier = VasdkModifier.Empty.weight(1f))
          badge("CANVAS")
        }
        gradientCard {
          text("Pro Canvas", style = theme.typography.title)
          annotatedText(listOf(VasdkTextSpan("VASDK ", bold = true), VasdkTextSpan("UI Engine", italic = true)))
          ratingBar(4, maxStars = 5) {}
          scrollRow(modifier = VasdkModifier.Empty.fillMaxWidth().height(48f), spacingDp = 6f) {
            badge("XML")
            badge("BIN")
            badge("CANVAS")
          }
          sparkline(listOf(1f, 3f, 2f, 5f, 4f))
          radialGauge(0.85f, "85%", "FPS")
          row(VasdkModifier.Empty.fillMaxWidth(), spacingDp = 8f) {
            switch(true) {}
            slider(0.7f, modifier = VasdkModifier.Empty.weight(1f)) {}
          }
          textInput("vasdk", placeholder = "Note", isPassword = true) {}
        }
      }
    }
    host.measure(
      View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.AT_MOST),
    )
    host.layout(0, 0, host.measuredWidth, host.measuredHeight)
    val bmp = Bitmap.createBitmap(host.measuredWidth.coerceAtLeast(1), host.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    host.draw(Canvas(bmp))
    bmp.recycle()
    "Canvas ${host.measuredWidth}x${host.measuredHeight}px"
  }

  private fun verifyData(context: Context) = timedCheck(":vasdk-data", "SQLite WAL, Upsert & JSON") {
    val verifyDb = VasdkDatabase(
      context = context,
      name = "vasdk_verify_tmp.db",
      version = 1,
      onCreateSql = listOf("CREATE TABLE IF NOT EXISTS checks (id INTEGER PRIMARY KEY, v TEXT NOT NULL)"),
      enableWal = true,
    )
    try {
      verifyDb.insertOrReplace(
        "checks",
        ContentValues().apply {
          put("id", 1L)
          put("v", "pass")
        },
      ).getOrThrow()
      check(verifyDb.exists("checks", "id = ?", arrayOf("1")).getOrThrow())
      val count = verifyDb.count("checks").getOrThrow()
      check(count >= 1L)
      val cache = VasdkMemoryCache<String, Int>(4)
      cache.put("a", 1)
      check(cache.get("a") == 1)
      val json = VasdkJson.buildObject { put("ok", true) }
      check(VasdkJson.parseObject(json).getOrThrow().getBoolean("ok"))
      val xml = VasdkXml.serialize(VasdkXmlNode("vasdk", text = "ok")).getOrThrow()
      check(VasdkXml.parse(xml).getOrThrow().text == "ok")
      val bin = VasdkBinaryCodec(1).encode { writeString("vasdk") }.getOrThrow()
      check(VasdkBinaryCodec(1).decode(bin) { readString() }.getOrThrow() == "vasdk")
      "SQLite=$count, JSON/XML/Bin=OK"
    } finally {
      verifyDb.dispose()
    }
  }

  private fun verifyNetwork() = timedCheck(":vasdk-network", "Loopback HTTP/1.1 & Interceptors") {
    val server = ServerSocket(0)
    val port = server.localPort
    val t = Thread {
      runCatching {
        server.accept().use { s ->
          val r = s.getInputStream().bufferedReader()
          while (true) {
            val l = r.readLine() ?: break
            if (l.isEmpty()) break
          }
          val body = """{"vasdk":"verified"}"""
          s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray())
          s.getOutputStream().flush()
        }
      }
      runCatching { server.close() }
    }.apply { isDaemon = true; start() }

    val client = VasdkHttpClient(listOf(VasdkHeaderInterceptor(mapOf("X-VASDK-Verify" to "1"))))
    val resp = client.execute(VasdkHttpRequest.get("http://127.0.0.1:$port/verify")).getOrThrow()
    t.join(1000L)
    check(resp.statusCode == 200)
    "HTTP 200 (${"%.1f".format(resp.durationMs)} ms)"
  }

  private fun verifySecurity() = timedCheck(":vasdk-security", "AES-256-GCM, Tamper & SHA-256") {
    val key = VasdkAesGcmCipher.generateInMemoryAes256Key()
    val cipher = VasdkAesGcmCipher { key }
    val enc = cipher.encryptString("vasdk-pro-2026").getOrThrow()
    check(cipher.decryptString(enc).getOrThrow() == "vasdk-pro-2026")
    check(cipher.decryptString(enc.dropLast(2) + "ZZ").isFailure)
    check(VasdkHashing.sha256Hex("vasdk").length == 64)
    check(VasdkInputValidator.isValidHttpsUrl("https://valdevra.dev"))
    "AES-GCM + Tamper Guard OK"
  }

  private fun verifyPlatform(context: Context) = timedCheck(":vasdk-platform", "Capabilities & Clipboard") {
    val profile = VasdkDeviceCapabilities.inspect(context)
    check(profile.apiLevel >= 24)
    check(VasdkClipboard.copyText(context, "vasdk", "VASDK Verified"))
    check(VasdkClipboard.readText(context) == "VASDK Verified")
    check(com.valdevra.vas.platform.VasdkPermissionManager.areAllGranted(context, emptyList()))
    "API ${profile.apiLevel}, ${profile.windowSizeClass}"
  }

  private fun verifyMedia(context: Context) = timedCheck(":vasdk-media", "Bitmap Sampler & Camera2 Probe") {
    val src = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
    val bytes = ByteArrayOutputStream().also { src.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    src.recycle()
    val sampled = VasdkBitmapDecoder.decodeSampled(bytes, 24, 24).getOrThrow()
    val w = sampled.width
    sampled.recycle()
    val cam = VasdkCameraController(context)
    val camCount = cam.inspectCameras().getOrNull()?.size ?: 0
    cam.dispose()
    "Decoded ${w}px, Cameras=$camCount"
  }

  private fun verifyHardware(context: Context) = timedCheck(":vasdk-hardware", "Sensors, Location Guard & NDEF") {
    val sensors = VasdkSensorHub(context).availableTypes().size
    val locGuarded = VasdkLocationClient(context).lastKnownLocation().isFailure
    val msg = NdefMessage(arrayOf(NdefRecord.createTextRecord("en", "vasdk")))
    val nfcText = VasdkNfcReader.parseNdefTextRecords(msg)
    check(nfcText == listOf("vasdk"))
    "Sensors=$sensors, LocGuard=$locGuarded, NDEF=OK"
  }

  private fun verifyServices(context: Context) = timedCheck(":vasdk-services", "Adaptive Profile, Memory & i18n") {
    val adaptive = VasdkAdaptiveInspector.inspect(context)
    val mem = VasdkMemoryMonitor.snapshot(context)
    val health = VasdkHealthMonitor.snapshot(context)
    val battery = VasdkBatteryMonitor.inspect(context)
    check(health.activeLocale.isNotBlank())
    val formatted = VasdkFormatter(Locale.US).formatCurrency(99.5, "USD")
    check(formatted.contains("99.50"))
    "${adaptive.formFactor}, Heap=${(mem.heapUsageRatio * 100).toInt()}%, Bat=${battery.levelPercent}%"
  }

  private fun verifyAi() = timedCheck(":vasdk-ai", "Provider-Agnostic Agent Contract") {
    val schema = com.valdevra.vas.ai.VasdkStructuredSchema(
      name = "Ping",
      fields = listOf(com.valdevra.vas.ai.VasdkSchemaField("status", com.valdevra.vas.ai.VasdkSchemaFieldType.STRING)),
    )
    check(schema.validateFlatObjectKeys("""{"status":"ok"}""").isSuccess)
    check(schema.validateFlatObjectKeys("""{"nested":{"status":"ok"}}""").isFailure)
    val provider = object : VasdkAiProvider {
      override val providerId = "vasdk-local-contract"
      override fun generate(request: VasdkAiRequest, token: VasdkTaskToken): VasdkResult<VasdkAiResponse> =
        VasdkResult.Success(VasdkAiResponse(VasdkAiMessage.assistant("agent-ready"), usage = VasdkAiUsage(4, 2)))
    }
    val res = VasdkAgent(provider, "vasdk-model").run("ping").getOrThrow()
    check(res.finalText == "agent-ready")
    "Agent steps=${res.stepsExecuted}, Tokens=${res.totalUsage.totalTokens}"
  }

  private fun verifyCompat() = timedCheck(":vasdk-compat", "JS/npm Analyzer & Native Bridge") {
    val report = VasdkNpmCompatibilityAnalyzer.analyze(
      packageJson = """{"name":"@valdevra/math","version":"1.0.0","type":"module","main":"index.js"}""",
      sourceSnippet = "export const add = (a, b) => a + b;",
    ).getOrThrow()
    check(report.level == VasdkNpmCompatibilityLevel.DIRECTLY_SUPPORTED)

    val bridge = VasdkJsBridge()
    bridge.registry.registerMethod("device", "ping") { _ -> VasdkResult.Success("""{"pong":true}""") }
    val envelope = bridge.dispatchCall("req-1", "device", "ping", "{}")
    check(envelope.contains(""""ok":true"""))
    "Compat=${report.level}, Bridge=OK"
  }
}
