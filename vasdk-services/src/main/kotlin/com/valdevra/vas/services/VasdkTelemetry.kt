package com.valdevra.vas.services

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.valdevra.vas.core.VasdkLogger
import com.valdevra.vas.data.VasdkFileStore
import com.valdevra.vas.data.VasdkJson
import java.io.PrintWriter
import java.io.StringWriter
import java.util.concurrent.ConcurrentHashMap

data class VasdkMemorySnapshot(
  val heapUsedBytes: Long,
  val heapMaxBytes: Long,
  val systemAvailableBytes: Long,
  val systemTotalBytes: Long,
  val lowMemory: Boolean,
) {
  val heapUsageRatio: Float
    get() = if (heapMaxBytes > 0L) heapUsedBytes.toFloat() / heapMaxBytes.toFloat() else 0f
}

data class VasdkCrashReport(
  val timestampMs: Long,
  val threadName: String,
  val exceptionType: String,
  val message: String,
  val stackTrace: String,
)

/**
 * Heap and system memory telemetry monitor.
 */
object VasdkMemoryMonitor {
  fun snapshot(context: Context): VasdkMemorySnapshot {
    val rt = Runtime.getRuntime()
    val heapUsed = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
    val heapMax = rt.maxMemory().coerceAtLeast(1L)

    val am = (context.applicationContext ?: context).getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    am?.getMemoryInfo(memInfo)

    return VasdkMemorySnapshot(
      heapUsedBytes = heapUsed,
      heapMaxBytes = heapMax,
      systemAvailableBytes = memInfo.availMem,
      systemTotalBytes = memInfo.totalMem,
      lowMemory = memInfo.lowMemory,
    )
  }
}

/**
 * Non-intrusive crash persistence monitor writing structured JSON crash reports to VasdkFileStore.
 */
class VasdkCrashMonitor(
  context: Context,
) {
  private val store = VasdkFileStore(context, "vasdk_crashes")
  private var installed = false
  private var previousHandler: Thread.UncaughtExceptionHandler? = null

  @Synchronized
  fun install() {
    if (installed) return
    installed = true
    previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      recordCrash(thread.name, throwable)
      previousHandler?.uncaughtException(thread, throwable)
    }
  }

  @Synchronized
  fun uninstall() {
    if (!installed) return
    Thread.setDefaultUncaughtExceptionHandler(previousHandler)
    previousHandler = null
    installed = false
  }

  @Synchronized
  fun isInstalled(): Boolean = installed

  fun recordCrash(threadName: String, throwable: Throwable) {
    val sw = StringWriter()
    throwable.printStackTrace(PrintWriter(sw))
    val payload = VasdkJson.buildObject {
      put("timestampMs", System.currentTimeMillis())
      put("threadName", threadName)
      put("exceptionType", throwable::class.java.name)
      put("message", throwable.message ?: "")
      put("stackTrace", sw.toString().take(4096))
    }
    store.writeText("last_crash.json", payload)
    VasdkLogger.e("VasdkCrash", "Recorded uncaught exception on $threadName", throwable)
  }

  fun readLastCrash(): VasdkCrashReport? {
    val raw = store.readText("last_crash.json").getOrNull() ?: return null
    val obj = VasdkJson.parseObject(raw).getOrNull() ?: return null
    return VasdkCrashReport(
      timestampMs = obj.optLong("timestampMs", 0L),
      threadName = obj.optString("threadName", ""),
      exceptionType = obj.optString("exceptionType", ""),
      message = obj.optString("message", ""),
      stackTrace = obj.optString("stackTrace", ""),
    )
  }

  fun clearLastCrash(): Boolean = store.delete("last_crash.json")
}

/**
 * Lightweight phase-by-phase startup timing tracker.
 */
object VasdkStartupTracker {
  private val startNs = ConcurrentHashMap<String, Long>()
  private val durationsMs = ConcurrentHashMap<String, Double>()

  fun beginPhase(name: String) {
    startNs[name] = System.nanoTime()
  }

  fun endPhase(name: String): Double {
    val begin = startNs.remove(name) ?: return 0.0
    val ms = (System.nanoTime() - begin) / 1_000_000.0
    durationsMs[name] = ms
    return ms
  }

  fun snapshot(): Map<String, Double> = durationsMs.toMap()

  fun reset() {
    startNs.clear()
    durationsMs.clear()
  }
}

data class VasdkHealthReport(
  val timestampMs: Long,
  val adaptiveProfile: VasdkAdaptiveProfile,
  val memory: VasdkMemorySnapshot,
  val startupSpansMs: Map<String, Double>,
  val lastCrash: VasdkCrashReport?,
  val activeLocale: String,
) {
  val hasPendingCrash: Boolean get() = lastCrash != null
  val isHealthy: Boolean get() = !memory.lowMemory && !hasPendingCrash
}

/**
 * Unified SDK runtime health snapshot aggregating adaptive device profile, heap memory,
 * startup timings, locale, and persisted crash reports.
 */
object VasdkHealthMonitor {
  fun snapshot(context: Context): VasdkHealthReport {
    val crashMonitor = VasdkCrashMonitor(context)
    return VasdkHealthReport(
      timestampMs = System.currentTimeMillis(),
      adaptiveProfile = VasdkAdaptiveInspector.inspect(context),
      memory = VasdkMemoryMonitor.snapshot(context),
      startupSpansMs = VasdkStartupTracker.snapshot(),
      lastCrash = crashMonitor.readLastCrash(),
      activeLocale = java.util.Locale.getDefault().toLanguageTag(),
    )
  }
}

enum class VasdkBatteryPlugSource { BATTERY, AC, USB, WIRELESS, UNKNOWN }

enum class VasdkBatteryHealth { GOOD, OVERHEAT, DEAD, OVER_VOLTAGE, COLD, UNKNOWN }

data class VasdkBatterySnapshot(
  val levelPercent: Int,
  val isCharging: Boolean,
  val plugSource: VasdkBatteryPlugSource,
  val temperatureCelsius: Float,
  val voltageMv: Int,
  val health: VasdkBatteryHealth,
)

/**
 * Battery level, charging status, thermal, and health monitor using sticky ACTION_BATTERY_CHANGED broadcast.
 */
object VasdkBatteryMonitor {
  fun inspect(context: Context): VasdkBatterySnapshot {
    val appCtx = context.applicationContext ?: context
    val intent = appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    if (intent == null) {
      return VasdkBatterySnapshot(
        levelPercent = -1,
        isCharging = false,
        plugSource = VasdkBatteryPlugSource.UNKNOWN,
        temperatureCelsius = 0f,
        voltageMv = 0,
        health = VasdkBatteryHealth.UNKNOWN,
      )
    }
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
    val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else -1

    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

    val plugSource = when (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
      0 -> VasdkBatteryPlugSource.BATTERY
      BatteryManager.BATTERY_PLUGGED_AC -> VasdkBatteryPlugSource.AC
      BatteryManager.BATTERY_PLUGGED_USB -> VasdkBatteryPlugSource.USB
      BatteryManager.BATTERY_PLUGGED_WIRELESS -> VasdkBatteryPlugSource.WIRELESS
      else -> VasdkBatteryPlugSource.UNKNOWN
    }

    val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
    val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
    val health = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)) {
      BatteryManager.BATTERY_HEALTH_GOOD -> VasdkBatteryHealth.GOOD
      BatteryManager.BATTERY_HEALTH_OVERHEAT -> VasdkBatteryHealth.OVERHEAT
      BatteryManager.BATTERY_HEALTH_DEAD -> VasdkBatteryHealth.DEAD
      BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> VasdkBatteryHealth.OVER_VOLTAGE
      BatteryManager.BATTERY_HEALTH_COLD -> VasdkBatteryHealth.COLD
      else -> VasdkBatteryHealth.UNKNOWN
    }

    return VasdkBatterySnapshot(
      levelPercent = pct,
      isCharging = charging,
      plugSource = plugSource,
      temperatureCelsius = tempTenths / 10f,
      voltageMv = voltageMv,
      health = health,
    )
  }
}
