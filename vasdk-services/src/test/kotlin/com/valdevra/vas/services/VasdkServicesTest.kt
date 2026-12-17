package com.valdevra.vas.services

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkServicesTest {

  @Test
  fun `localization formatter handles RTL, currency, relative time, and string catalog fallback`() {
    val ar = VasdkFormatter(Locale("ar"))
    assertTrue(ar.isRtl)
    val en = VasdkFormatter(Locale.US)
    assertTrue(!en.isRtl)
    assertTrue(en.formatCurrency(12.5, "USD").contains("12.50"))
    assertTrue(en.formatRelativeTime(1_000L, 61_000L).contains("1m ago"))

    val catalog = VasdkStringCatalog("en")
    catalog.register("en", mapOf("greet" to "Hello {name}"))
    catalog.register("fr", mapOf("greet" to "Bonjour {name}"))
    assertEquals("Bonjour VASDK", catalog.resolve("greet", Locale.FRENCH, mapOf("name" to "VASDK")))
    assertEquals("Hello VASDK", catalog.resolve("greet", Locale.GERMAN, mapOf("name" to "VASDK")))
  }

  @Test
  fun `adaptive inspector, crash monitor, memory monitor, and startup tracker work`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val profile = VasdkAdaptiveInspector.inspect(context)
    assertTrue(profile.suggestedColumns >= 1)

    val crashMonitor = VasdkCrashMonitor(context)
    crashMonitor.clearLastCrash()
    crashMonitor.recordCrash("main", IllegalStateException("boom-test"))
    val report = crashMonitor.readLastCrash()
    assertNotNull(report)
    assertEquals("boom-test", report?.message)
    assertTrue(crashMonitor.clearLastCrash())
    assertNull(crashMonitor.readLastCrash())

    val mem = VasdkMemoryMonitor.snapshot(context)
    assertTrue(mem.heapMaxBytes > 0L)

    VasdkStartupTracker.reset()
    VasdkStartupTracker.beginPhase("init")
    val elapsed = VasdkStartupTracker.endPhase("init")
    assertTrue(elapsed >= 0.0)
    assertTrue(VasdkStartupTracker.snapshot().containsKey("init"))

    val health = VasdkHealthMonitor.snapshot(context)
    assertTrue(health.isHealthy)
    assertTrue(health.activeLocale.isNotBlank())
    assertTrue(health.startupSpansMs.containsKey("init"))

    val prior = Thread.getDefaultUncaughtExceptionHandler()
    crashMonitor.install()
    assertTrue(crashMonitor.isInstalled())
    crashMonitor.uninstall()
    assertTrue(!crashMonitor.isInstalled())
    assertEquals(prior, Thread.getDefaultUncaughtExceptionHandler())
  }

  @Test
  fun `battery monitor inspects charging status, level, temperature, and health`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val batteryIntent = android.content.Intent(android.content.Intent.ACTION_BATTERY_CHANGED).apply {
      putExtra(android.os.BatteryManager.EXTRA_LEVEL, 82)
      putExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
      putExtra(android.os.BatteryManager.EXTRA_STATUS, android.os.BatteryManager.BATTERY_STATUS_CHARGING)
      putExtra(android.os.BatteryManager.EXTRA_PLUGGED, android.os.BatteryManager.BATTERY_PLUGGED_USB)
      putExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 315)
      putExtra(android.os.BatteryManager.EXTRA_VOLTAGE, 4210)
      putExtra(android.os.BatteryManager.EXTRA_HEALTH, android.os.BatteryManager.BATTERY_HEALTH_GOOD)
    }
    @Suppress("DEPRECATION")
    context.sendStickyBroadcast(batteryIntent)

    val snapshot = VasdkBatteryMonitor.inspect(context)
    assertEquals(82, snapshot.levelPercent)
    assertTrue(snapshot.isCharging)
    assertEquals(VasdkBatteryPlugSource.USB, snapshot.plugSource)
    assertEquals(31.5f, snapshot.temperatureCelsius, 0.01f)
    assertEquals(4210, snapshot.voltageMv)
    assertEquals(VasdkBatteryHealth.GOOD, snapshot.health)
  }
}
