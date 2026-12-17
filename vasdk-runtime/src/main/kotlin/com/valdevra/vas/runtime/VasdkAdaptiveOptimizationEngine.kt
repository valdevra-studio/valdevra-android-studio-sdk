package com.valdevra.vas.runtime

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.valdevra.vas.concurrency.VasdkMutableState
import com.valdevra.vas.concurrency.VasdkObservable
import com.valdevra.vas.core.VasdkDisposable
import java.util.concurrent.CopyOnWriteArrayList

enum class VasdkAdaptiveOptimizationLevel {
  NORMAL,
  BALANCED,
  POWER_SAVER,
  CRITICAL_MEMORY,
}

data class VasdkOptimizationPolicy(
  val level: VasdkAdaptiveOptimizationLevel,
  val maxConcurrentBackgroundTasks: Int,
  val cacheScaleFactor: Float,
  val animationsEnabled: Boolean,
  val telemetrySamplingRate: Float,
  val memoryTrimLevel: Int,
  val thermalStatus: Int,
  val batterySaverEnabled: Boolean,
)

/**
 * Native runtime Adaptive Optimization Engine reacting to memory trim pressure,
 * thermal status (API 29+), battery saver mode, and system animator scale.
 */
class VasdkAdaptiveOptimizationEngine(
  context: Context,
) : ComponentCallbacks2, VasdkDisposable {

  private val appContext: Context = context.applicationContext ?: context
  private val trimListeners = CopyOnWriteArrayList<(Int) -> Unit>()
  @Volatile private var lastTrimLevel: Int = 0
  @Volatile private var registered = false

  private val policyInternal = VasdkMutableState(computePolicy(trimLevel = 0))
  val policy: VasdkObservable<VasdkOptimizationPolicy> = policyInternal

  init {
    runCatching {
      appContext.registerComponentCallbacks(this)
      registered = true
    }
  }

  fun refresh(): VasdkOptimizationPolicy {
    val updated = computePolicy(lastTrimLevel)
    policyInternal.set(updated)
    return updated
  }

  fun addMemoryTrimListener(listener: (Int) -> Unit): VasdkDisposable {
    trimListeners.add(listener)
    return VasdkDisposable { trimListeners.remove(listener) }
  }

  override fun onTrimMemory(level: Int) {
    lastTrimLevel = level
    policyInternal.set(computePolicy(level))
    for (listener in trimListeners) {
      runCatching { listener(level) }
    }
  }

  @Deprecated("Deprecated in Java")
  @Suppress("DEPRECATION")
  override fun onLowMemory() {
    onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
  }

  override fun onConfigurationChanged(newConfig: Configuration) {
    refresh()
  }

  override fun dispose() {
    if (registered) {
      runCatching { appContext.unregisterComponentCallbacks(this) }
      registered = false
    }
    trimListeners.clear()
  }

  private fun computePolicy(trimLevel: Int): VasdkOptimizationPolicy {
    val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val batterySaver = pm?.isPowerSaveMode == true
    val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && pm != null) {
      runCatching { pm.currentThermalStatus }.getOrDefault(0)
    } else {
      0
    }

    val am = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    am?.getMemoryInfo(memInfo)

    val animatorScale = runCatching {
      Settings.Global.getFloat(appContext.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)

    @Suppress("DEPRECATION")
    val isCriticalMemory = memInfo.lowMemory ||
      trimLevel >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
      trimLevel == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL

    @Suppress("DEPRECATION")
    val isModerateMemory = trimLevel >= ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
      trimLevel == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW

    val highThermal = thermal >= 3 // THERMAL_STATUS_SEVERE or above

    val level = when {
      isCriticalMemory -> VasdkAdaptiveOptimizationLevel.CRITICAL_MEMORY
      batterySaver || highThermal -> VasdkAdaptiveOptimizationLevel.POWER_SAVER
      isModerateMemory || thermal >= 2 -> VasdkAdaptiveOptimizationLevel.BALANCED
      else -> VasdkAdaptiveOptimizationLevel.NORMAL
    }

    val cpus = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
    return when (level) {
      VasdkAdaptiveOptimizationLevel.NORMAL -> VasdkOptimizationPolicy(
        level = level,
        maxConcurrentBackgroundTasks = (cpus * 2).coerceIn(2, 8),
        cacheScaleFactor = 1.0f,
        animationsEnabled = animatorScale > 0f && !batterySaver,
        telemetrySamplingRate = 1.0f,
        memoryTrimLevel = trimLevel,
        thermalStatus = thermal,
        batterySaverEnabled = batterySaver,
      )
      VasdkAdaptiveOptimizationLevel.BALANCED -> VasdkOptimizationPolicy(
        level = level,
        maxConcurrentBackgroundTasks = cpus.coerceIn(2, 4),
        cacheScaleFactor = 0.65f,
        animationsEnabled = animatorScale > 0f,
        telemetrySamplingRate = 0.5f,
        memoryTrimLevel = trimLevel,
        thermalStatus = thermal,
        batterySaverEnabled = batterySaver,
      )
      VasdkAdaptiveOptimizationLevel.POWER_SAVER -> VasdkOptimizationPolicy(
        level = level,
        maxConcurrentBackgroundTasks = 2,
        cacheScaleFactor = 0.50f,
        animationsEnabled = false,
        telemetrySamplingRate = 0.25f,
        memoryTrimLevel = trimLevel,
        thermalStatus = thermal,
        batterySaverEnabled = batterySaver,
      )
      VasdkAdaptiveOptimizationLevel.CRITICAL_MEMORY -> VasdkOptimizationPolicy(
        level = level,
        maxConcurrentBackgroundTasks = 1,
        cacheScaleFactor = 0.20f,
        animationsEnabled = false,
        telemetrySamplingRate = 0.1f,
        memoryTrimLevel = trimLevel,
        thermalStatus = thermal,
        batterySaverEnabled = batterySaver,
      )
    }
  }
}
