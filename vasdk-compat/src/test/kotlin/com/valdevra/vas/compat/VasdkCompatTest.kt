package com.valdevra.vas.compat

import android.content.Context
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.data.VasdkJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkCompatTest {

  @Test
  fun `npm compatibility analyzer classifies all 5 ecosystem compatibility levels accurately`() {
    val pureEsm = """{"name":"date-math","version":"1.2.0","type":"module","main":"./dist/index.js"}"""
    val r1 = VasdkNpmCompatibilityAnalyzer.analyze(pureEsm, "export function add(a,b){return a+b;}").getOrThrow()
    assertEquals(VasdkJsModuleFormat.ESM, r1.manifest.moduleFormat)
    assertEquals(VasdkNpmCompatibilityLevel.DIRECTLY_SUPPORTED, r1.level)

    val cjsAdapter = """{"name":"uuid-cjs","version":"2.0.0","main":"index.js"}"""
    val r2 = VasdkNpmCompatibilityAnalyzer.analyze(
      cjsAdapter,
      "const crypto = require('node:crypto'); const b = Buffer.from('x');",
    ).getOrThrow()
    assertEquals(VasdkJsModuleFormat.COMMONJS, r2.manifest.moduleFormat)
    assertEquals(VasdkNpmCompatibilityLevel.RUNTIME_ADAPTER, r2.level)
    assertTrue(r2.requiredShims.containsAll(listOf("crypto", "buffer")))

    val nativeBridge = """{"name":"config-reader","version":"1.0.0","type":"module","module":"index.mjs"}"""
    val r3 = VasdkNpmCompatibilityAnalyzer.analyze(nativeBridge, "import fs from 'node:fs';").getOrThrow()
    assertEquals(VasdkNpmCompatibilityLevel.NATIVE_BRIDGE, r3.level)
    assertTrue(r3.bridgeCandidates.contains("fs"))

    val domMod = """{"name":"dom-widget","version":"1.0.0","type":"module"}"""
    val r4 = VasdkNpmCompatibilityAnalyzer.analyze(domMod, "const el = document.createElement('div');").getOrThrow()
    assertEquals(VasdkNpmCompatibilityLevel.REQUIRES_MODIFICATION, r4.level)

    val gypUnsupported = """{"name":"sqlite-addon","version":"1.0.0","gypfile":true,"dependencies":{"node-gyp":"^9.0.0"}}"""
    val r5 = VasdkNpmCompatibilityAnalyzer.analyze(gypUnsupported).getOrThrow()
    assertEquals(VasdkNpmCompatibilityLevel.UNSUPPORTED, r5.level)

    val dynUnsupported = VasdkNpmCompatibilityAnalyzer.analyze(
      pureEsm,
      "async function load() { return await import('node:child_process'); }",
    ).getOrThrow()
    assertEquals(VasdkNpmCompatibilityLevel.UNSUPPORTED, dynUnsupported.level)
  }

  @Test
  fun `native module registry, js bridge envelopes, and WebView JS host operate cleanly`() {
    val bridge = VasdkJsBridge()
    bridge.registry.registerMethod("device", "platformInfo") { args ->
      val obj = VasdkJson.parseObject(args).getOrThrow()
      val tag = obj.optString("tag", "default")
      VasdkResult.Success(VasdkJson.buildObject { put("os", "Android"); put("tag", tag) })
    }

    val okJson = bridge.dispatchCall("req-1", "device", "platformInfo", """{"tag":"vasdk"}""")
    val okObj = VasdkJson.parseObject(okJson).getOrThrow()
    assertTrue(okObj.getBoolean("ok"))
    assertEquals("req-1", okObj.getString("id"))
    assertTrue(okObj.getString("result").contains("Android"))

    val errJson = bridge.dispatchCall("req-2", "missing", "noop")
    val errObj = VasdkJson.parseObject(errJson).getOrThrow()
    assertTrue(!errObj.getBoolean("ok"))
    assertEquals("VASDK_STATE", errObj.getString("errorCode"))

    val shims = bridge.generateRuntimeShimsJs(mapOf("VASDK_ENV" to "prod"))
    assertTrue(shims.contains("vasdkBridge"))
    assertTrue(shims.contains("VASDK_ENV"))

    val resolveJs = bridge.buildResolveScript(okJson)
    assertTrue(resolveJs.contains("__vasdkResolve"))

    val events = mutableListOf<VasdkJsEvent>()
    val sub = bridge.registry.addEventListener { events.add(it) }
    bridge.registry.emitEvent("syncComplete", """{"count":3}""")
    assertEquals(1, events.size)
    assertTrue(bridge.buildEventScript(events.first()).contains("__vasdkDispatchEvent"))
    sub.dispose()

    val context = ApplicationProvider.getApplicationContext<Context>()
    val webView = WebView(context)
    val host = VasdkWebViewJsHost(webView, bridge)
    assertTrue(host.attach(mapOf("MODE" to "sdk")).isSuccess)
    // Re-attaching should cleanly dispose prior subscription without duplicating events
    assertTrue(host.attach(mapOf("MODE" to "sdk2")).isSuccess)
    host.evaluate("1 + 1")
    host.dispose()
    host.evaluate("1 + 2")
    webView.destroy()
  }
}
