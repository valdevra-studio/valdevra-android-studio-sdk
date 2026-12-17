package com.valdevra.vas.runtime

import android.content.Context
import android.os.Build
import com.valdevra.vas.concurrency.VasdkDispatchers
import com.valdevra.vas.core.VasdkCapability
import com.valdevra.vas.core.VasdkCapabilityRegistry
import com.valdevra.vas.core.VasdkCompositeDisposable
import com.valdevra.vas.core.VasdkConfig
import com.valdevra.vas.core.VasdkDiagnostics
import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkLogger
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.VasdkServiceRegistry
import com.valdevra.vas.core.VasdkVersion
import java.util.concurrent.atomic.AtomicReference

enum class VasdkRuntimeState {
  UNINITIALIZED,
  INITIALIZING,
  RUNNING,
  SHUTTING_DOWN,
  STOPPED,
}

/**
 * Central VASDK runtime coordinator managing initialization, modules, services, and shutdown.
 */
class VasdkRuntime private constructor(
  val applicationContext: Context,
  val config: VasdkConfig,
) {
  val version: VasdkVersion = VasdkVersion.CURRENT
  val services: VasdkServiceRegistry = VasdkServiceRegistry()
  val capabilities: VasdkCapabilityRegistry = VasdkCapabilityRegistry()
  val capabilityManager: VasdkCapabilityManager = VasdkCapabilityManager(capabilities)
  val optimizationEngine: VasdkAdaptiveOptimizationEngine = VasdkAdaptiveOptimizationEngine(applicationContext)
  val disposables: VasdkCompositeDisposable = VasdkCompositeDisposable()

  private val stateRef = AtomicReference(VasdkRuntimeState.INITIALIZING)
  private var initializedModules: List<VasdkModule> = emptyList()
  var startupDurationMs: Double = 0.0
    private set

  val state: VasdkRuntimeState get() = stateRef.get()

  fun registeredModules(): List<VasdkModuleDescriptor> = initializedModules.map { it.descriptor }

  private fun bootstrap(modules: List<VasdkModule>) {
    val startNs = System.nanoTime()
    VasdkLogger.minimumLevel = config.minLogLevel
    VasdkLogger.addSink(VasdkLogcatSink)
    disposables.add(VasdkDisposable { VasdkLogger.removeSink(VasdkLogcatSink) })
    VasdkDiagnostics.enabled = config.enableDiagnostics
    VasdkDispatchers.main = VasdkAndroidMainDispatcher()
    disposables.add(optimizationEngine)
    disposables.add(capabilityManager)

    detectBaseCapabilities()

    val ordered = VasdkModuleSorter.resolveOrder(modules)
    val started = mutableListOf<VasdkModule>()
    try {
      for (module in ordered) {
        VasdkDiagnostics.measure("module.init.${module.descriptor.id}") {
          module.onInitialize(this)
        }
        started.add(module)
        VasdkLogger.i(TAG, "Initialized module ${module.descriptor.id} (${module.descriptor.version})")
      }
    } catch (t: Throwable) {
      for (module in started.asReversed()) {
        runCatching { module.onShutdown(this) }
      }
      disposables.dispose()
      services.clear()
      VasdkDispatchers.resetDefaults()
      stateRef.set(VasdkRuntimeState.STOPPED)
      throw t
    }
    initializedModules = started

    val elapsedNs = System.nanoTime() - startNs
    startupDurationMs = elapsedNs / 1_000_000.0
    VasdkDiagnostics.recordDurationNs("runtime.bootstrap", elapsedNs)
    stateRef.set(VasdkRuntimeState.RUNNING)
    VasdkLogger.i(TAG, "VASDK Runtime v$version started in ${"%.2f".format(startupDurationMs)} ms")
  }

  private fun detectBaseCapabilities() {
    capabilities.register(VasdkCapability("android.api", true, "API ${Build.VERSION.SDK_INT}"))
    capabilities.register(
      VasdkCapability(
        "android.keystore.strongbox",
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) "Supported (API 28+)" else "Requires API 28+",
      ),
    )
    capabilities.register(
      VasdkCapability(
        "android.dynamic_color",
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "Material You API 31+" else "Fallback palette",
      ),
    )
    capabilities.register(
      VasdkCapability(
        "android.notification_runtime_permission",
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) "Required (API 33+)" else "Install-time",
      ),
    )
  }

  fun shutdown() {
    if (!stateRef.compareAndSet(VasdkRuntimeState.RUNNING, VasdkRuntimeState.SHUTTING_DOWN)) return
    for (module in initializedModules.asReversed()) {
      runCatching { module.onShutdown(this) }
        .onFailure { VasdkLogger.e(TAG, "Error shutting down ${module.descriptor.id}", it) }
    }
    disposables.dispose()
    services.clear()
    VasdkDispatchers.resetDefaults()
    stateRef.set(VasdkRuntimeState.STOPPED)
    VasdkLogger.i(TAG, "VASDK Runtime shut down cleanly")
  }

  companion object {
    private const val TAG = "VasdkRuntime"
    private val lock = Any()

    @Volatile
    private var instance: VasdkRuntime? = null

    @JvmStatic
    @JvmOverloads
    fun initialize(
      context: Context,
      config: VasdkConfig = VasdkConfig(),
      modules: List<VasdkModule> = emptyList(),
    ): VasdkResult<VasdkRuntime> = synchronized(lock) {
      val existing = instance
      if (existing != null && existing.state == VasdkRuntimeState.RUNNING) {
        return VasdkResult.Success(existing)
      }
      return try {
        val runtime = VasdkRuntime(context.applicationContext ?: context, config)
        runtime.bootstrap(modules)
        instance = runtime
        VasdkResult.Success(runtime)
      } catch (t: Throwable) {
        VasdkLogger.e(TAG, "VASDK Runtime initialization failed", t)
        VasdkResult.Failure(
          VasdkError.State(
            message = t.message ?: "Runtime initialization failed",
            cause = t,
          ),
        )
      }
    }

    @JvmStatic
    fun currentOrNull(): VasdkRuntime? = instance

    @JvmStatic
    fun require(): VasdkRuntime =
      instance ?: throw IllegalStateException("VasdkRuntime is not initialized. Call VasdkRuntime.initialize(context) first.")

    @JvmStatic
    fun shutdownGlobal() = synchronized(lock) {
      instance?.shutdown()
      instance = null
    }
  }
}
