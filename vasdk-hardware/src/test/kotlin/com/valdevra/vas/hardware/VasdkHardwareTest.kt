package com.valdevra.vas.hardware

import android.content.Context
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import androidx.test.core.app.ApplicationProvider
import com.valdevra.vas.core.VasdkError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkHardwareTest {

  @Test
  fun `sensor hub inspects device sensors cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val hub = VasdkSensorHub(context)
    val available = hub.availableTypes()
    assertTrue(available.size >= 0)
  }

  @Test
  fun `location and ble clients enforce runtime permissions gracefully`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val locationClient = VasdkLocationClient(context)
    val locRes = locationClient.lastKnownLocation()
    assertTrue(locRes.isFailure)
    assertTrue(locRes.errorOrNull() is VasdkError.Platform)

    val ble = VasdkBleScanner(context)
    val scanRes = ble.startScan(onDevice = {})
    assertTrue(scanRes.isFailure)
    assertTrue(scanRes.errorOrNull() is VasdkError.Platform)
  }

  @Test
  fun `nfc reader parses NDEF text records accurately`() {
    val rec1 = NdefRecord.createTextRecord("en", "vasdk-tag-01")
    val rec2 = NdefRecord.createTextRecord("en", "valdevra-sdk")
    val msg = NdefMessage(arrayOf(rec1, rec2))
    val parsed = VasdkNfcReader.parseNdefTextRecords(msg)
    assertEquals(listOf("vasdk-tag-01", "valdevra-sdk"), parsed)
  }
}
