package com.valdevra.vas.compat

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.valdevra.vas.concurrency.VasdkDispatchers
import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkLogger
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.data.VasdkJson
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

typealias VasdkJsMethodHandler = (argsJson: String) -> VasdkResult<String>

data class VasdkJsEvent(
  val name: String,
  val payloadJson: String,
)

/**
 * Thread-safe registry mapping named native Kotlin modules & methods to JSON-serialized JS bridge calls.
 */
class VasdkNativeModuleRegistry {
  private val modules = ConcurrentHashMap<String, ConcurrentHashMap<String, VasdkJsMethodHandler>>()
  private val eventListeners = CopyOnWriteArrayList<(VasdkJsEvent) -> Unit>()

  fun registerMethod(moduleName: String, methodName: String, handler: VasdkJsMethodHandler) {
    require(moduleName.isNotBlank() && methodName.isNotBlank()) { "Module and method names must be non-blank" }
    modules.computeIfAbsent(moduleName) { ConcurrentHashMap() }[methodName] = handler
  }

  fun unregisterModule(moduleName: String) {
    modules.remove(moduleName)
  }

  fun registeredModules(): Map<String, List<String>> =
    modules.mapValues { (_, methods) -> methods.keys.sorted() }.toSortedMap()

  fun invoke(moduleName: String, methodName: String, argsJson: String = "{}"): VasdkResult<String> {
    val module = modules[moduleName]
      ?: return VasdkResult.Failure(VasdkError.State("JS native module '$moduleName' is not registered"))
    val handler = module[methodName]
      ?: return VasdkResult.Failure(VasdkError.State("Method '$methodName' not found on native module '$moduleName'"))
    return try {
      handler(argsJson)
    } catch (t: Throwable) {
      VasdkResult.Failure(VasdkError.Unexpected(t.message ?: "Native bridge invocation error", cause = t))
    }
  }

  fun emitEvent(name: String, payloadJson: String = "{}") {
    val event = VasdkJsEvent(name, payloadJson)
    for (listener in eventListeners) {
      runCatching { listener(event) }
    }
  }

  fun addEventListener(listener: (VasdkJsEvent) -> Unit): VasdkDisposable {
    eventListeners.add(listener)
    return VasdkDisposable { eventListeners.remove(listener) }
  }
}

/**
 * Bidirectional JSON Promise & event marshaling bridge + lightweight JS runtime shims.
 */
class VasdkJsBridge(
  val registry: VasdkNativeModuleRegistry = VasdkNativeModuleRegistry(),
) {
  fun dispatchCall(requestId: String, moduleName: String, methodName: String, argsJson: String = "{}"): String {
    val result = registry.invoke(moduleName, methodName, argsJson)
    return when (result) {
      is VasdkResult.Success -> VasdkJson.buildObject {
        put("id", requestId)
        put("ok", true)
        put("result", result.value)
      }
      is VasdkResult.Failure -> VasdkJson.buildObject {
        put("id", requestId)
        put("ok", false)
        put("errorCode", result.error.code)
        put("error", result.error.message)
      }
    }
  }

  fun buildResolveScript(envelopeJson: String): String {
    val quoted = JSONObject.quote(envelopeJson)
    return "window.__vasdkResolve && window.__vasdkResolve($quoted);"
  }

  fun buildEventScript(event: VasdkJsEvent): String {
    val quotedName = JSONObject.quote(event.name)
    val quotedPayload = JSONObject.quote(event.payloadJson)
    return "window.__vasdkDispatchEvent && window.__vasdkDispatchEvent($quotedName, $quotedPayload);"
  }

  fun generateRuntimeShimsJs(envVars: Map<String, String> = emptyMap()): String {
    val envJson = VasdkJson.buildObject {
      envVars.forEach { (k, v) -> put(k, v) }
    }
    return """
      (function(g) {
        if (!g.process) g.process = {};
        if (!g.process.env) g.process.env = $envJson;
        var pending = {};
        var listeners = {};
        var seq = 0;
        g.__vasdkResolve = function(raw) {
          var msg = typeof raw === 'string' ? JSON.parse(raw) : raw;
          var p = pending[msg.id];
          if (!p) return;
          delete pending[msg.id];
          if (msg.ok) {
            try { p.resolve(JSON.parse(msg.result)); } catch (_) { p.resolve(msg.result); }
          } else {
            p.reject(new Error(msg.error || 'VASDK bridge error'));
          }
        };
        g.__vasdkDispatchEvent = function(name, rawPayload) {
          var arr = listeners[name] || [];
          var parsed = rawPayload;
          try { parsed = JSON.parse(rawPayload); } catch (_) {}
          for (var i = 0; i < arr.length; i++) arr[i](parsed);
        };
        g.vasdkBridge = {
          invoke: function(mod, method, args) {
            var id = 'vasdk_' + (++seq);
            var argsStr = typeof args === 'string' ? args : JSON.stringify(args || {});
            return new Promise(function(resolve, reject) {
              pending[id] = { resolve: resolve, reject: reject };
              if (g.__vasdkNativeHost && g.__vasdkNativeHost.postMessage) {
                g.__vasdkNativeHost.postMessage(id, mod, method, argsStr);
              } else {
                delete pending[id];
                reject(new Error('VASDK native host not attached'));
              }
            });
          },
          on: function(eventName, cb) {
            if (!listeners[eventName]) listeners[eventName] = [];
            listeners[eventName].push(cb);
          }
        };
      })(globalThis);
    """.trimIndent()
  }
}

/**
 * Lightweight Android WebView JS host adapter binding VasdkJsBridge with zero external V8 binary overhead.
 */
class VasdkWebViewJsHost(
  private val webView: WebView,
  val bridge: VasdkJsBridge = VasdkJsBridge(),
) : VasdkDisposable {

  @Volatile
  private var attached = false
  private var eventSub: VasdkDisposable? = null

  private inner class HostInterface {
    @JavascriptInterface
    fun postMessage(requestId: String, moduleName: String, methodName: String, argsJson: String) {
      if (!attached) return
      VasdkDispatchers.io.dispatch {
        if (!attached) return@dispatch
        val envelope = bridge.dispatchCall(requestId, moduleName, methodName, argsJson)
        val js = bridge.buildResolveScript(envelope)
        VasdkDispatchers.main.dispatch {
          if (!attached) return@dispatch
          runCatching { webView.evaluateJavascript(js, null) }
            .onFailure { VasdkLogger.w("VasdkCompat", "WebView eval failed: ${it.message}") }
        }
      }
    }
  }

  @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
  fun attach(envVars: Map<String, String> = emptyMap()): VasdkResult<Unit> {
    return try {
      eventSub?.dispose()
      eventSub = null
      webView.settings.javaScriptEnabled = true
      webView.addJavascriptInterface(HostInterface(), "__vasdkNativeHost")
      webView.evaluateJavascript(bridge.generateRuntimeShimsJs(envVars), null)
      attached = true
      eventSub = bridge.registry.addEventListener { event ->
        if (!attached) return@addEventListener
        val js = bridge.buildEventScript(event)
        VasdkDispatchers.main.dispatch {
          if (!attached) return@dispatch
          runCatching { webView.evaluateJavascript(js, null) }
        }
      }
      VasdkResult.Success(Unit)
    } catch (t: Throwable) {
      attached = false
      VasdkResult.Failure(VasdkError.Platform("Failed to attach VasdkWebViewJsHost: ${t.message}", cause = t))
    }
  }

  fun evaluate(script: String, onResult: ((String?) -> Unit)? = null) {
    if (!attached) return
    VasdkDispatchers.main.dispatch {
      if (!attached) return@dispatch
      webView.evaluateJavascript(script) { value -> onResult?.invoke(value) }
    }
  }

  override fun dispose() {
    attached = false
    eventSub?.dispose()
    eventSub = null
    runCatching { webView.removeJavascriptInterface("__vasdkNativeHost") }
  }
}
