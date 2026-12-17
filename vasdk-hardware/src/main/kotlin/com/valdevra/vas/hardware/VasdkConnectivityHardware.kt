package com.valdevra.vas.hardware

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.os.Build
import android.os.Looper
import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.runCatchingVasdk
import java.nio.charset.Charset

data class VasdkLocationSnapshot(
  val latitude: Double,
  val longitude: Double,
  val accuracyMeters: Float,
  val provider: String,
  val timestampMs: Long,
)

/**
 * Permission-guarded native Android LocationManager client (zero Google Play Services dependency).
 */
class VasdkLocationClient(private val context: Context) {
  private val locationManager: LocationManager? =
    (context.applicationContext ?: context).getSystemService(Context.LOCATION_SERVICE) as? LocationManager

  fun hasLocationPermission(): Boolean {
    val fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarse = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
  }

  fun isProviderEnabled(provider: String = LocationManager.GPS_PROVIDER): Boolean =
    runCatching { locationManager?.isProviderEnabled(provider) ?: false }.getOrDefault(false)

  @SuppressLint("MissingPermission")
  fun lastKnownLocation(): VasdkResult<VasdkLocationSnapshot?> {
    if (!hasLocationPermission()) {
      return VasdkResult.Failure(
        VasdkError.Platform(
          message = "Location permission required",
          missingPermission = Manifest.permission.ACCESS_COARSE_LOCATION,
        ),
      )
    }
    val mgr = locationManager ?: return VasdkResult.Failure(VasdkError.Platform("LocationManager unavailable"))
    return runCatchingVasdk(errorMapper = { VasdkError.Platform("Location lookup failed: ${it.message}", cause = it) }) {
      val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
      val best: Location? = providers
        .mapNotNull { p -> runCatching { mgr.getLastKnownLocation(p) }.getOrNull() }
        .maxByOrNull { it.time }
      best?.let {
        VasdkLocationSnapshot(
          latitude = it.latitude,
          longitude = it.longitude,
          accuracyMeters = it.accuracy,
          provider = it.provider ?: "unknown",
          timestampMs = it.time,
        )
      }
    }
  }

  @SuppressLint("MissingPermission")
  fun requestUpdates(
    provider: String = LocationManager.GPS_PROVIDER,
    minTimeMs: Long = 5_000L,
    minDistanceM: Float = 10f,
    onLocation: (VasdkLocationSnapshot) -> Unit,
  ): VasdkResult<VasdkDisposable> {
    if (!hasLocationPermission()) {
      return VasdkResult.Failure(
        VasdkError.Platform(
          message = "Location permission required",
          missingPermission = Manifest.permission.ACCESS_FINE_LOCATION,
        ),
      )
    }
    val mgr = locationManager ?: return VasdkResult.Failure(VasdkError.Platform("LocationManager unavailable"))
    val listener = LocationListener { loc ->
      onLocation(
        VasdkLocationSnapshot(
          latitude = loc.latitude,
          longitude = loc.longitude,
          accuracyMeters = loc.accuracy,
          provider = loc.provider ?: provider,
          timestampMs = loc.time,
        ),
      )
    }
    return runCatchingVasdk(errorMapper = { VasdkError.Platform("Location updates failed: ${it.message}", cause = it) }) {
      mgr.requestLocationUpdates(provider, minTimeMs, minDistanceM, listener, Looper.getMainLooper())
      VasdkDisposable { mgr.removeUpdates(listener) }
    }
  }
}

data class VasdkBleDevice(
  val address: String,
  val name: String?,
  val rssi: Int,
)

/**
 * Native Bluetooth Low Energy scanner with API-level-aware permission checks.
 */
class VasdkBleScanner(private val context: Context) {
  private val adapter: BluetoothAdapter? =
    ((context.applicationContext ?: context).getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

  fun isBleAvailable(): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE) && adapter != null

  fun isBluetoothEnabled(): Boolean = runCatching { adapter?.isEnabled ?: false }.getOrDefault(false)

  fun requiredScanPermission(): String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    Manifest.permission.BLUETOOTH_SCAN
  } else {
    Manifest.permission.ACCESS_FINE_LOCATION
  }

  @SuppressLint("MissingPermission")
  fun startScan(
    onDevice: (VasdkBleDevice) -> Unit,
    onError: (VasdkError) -> Unit = {},
  ): VasdkResult<VasdkDisposable> {
    val perm = requiredScanPermission()
    if (context.checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
      return VasdkResult.Failure(VasdkError.Platform("Missing BLE scan permission", missingPermission = perm))
    }
    val scanner = adapter?.bluetoothLeScanner
      ?: return VasdkResult.Failure(VasdkError.Platform("BluetoothLeScanner unavailable"))

    val cb = object : ScanCallback() {
      override fun onScanResult(callbackType: Int, result: ScanResult) {
        onDevice(
          VasdkBleDevice(
            address = result.device?.address ?: "00:00:00:00:00:00",
            name = result.scanRecord?.deviceName,
            rssi = result.rssi,
          ),
        )
      }

      override fun onScanFailed(errorCode: Int) {
        onError(VasdkError.Platform("BLE scan failed with code $errorCode"))
      }
    }

    return runCatchingVasdk(errorMapper = { VasdkError.Platform("BLE scan start failed: ${it.message}", cause = it) }) {
      scanner.startScan(cb)
      VasdkDisposable { runCatching { scanner.stopScan(cb) } }
    }
  }
}

/**
 * Native Android NFC status inspector and NDEF text record decoder.
 */
object VasdkNfcReader {
  fun isSupported(context: Context): Boolean =
    (context.getSystemService(Context.NFC_SERVICE) as? NfcManager)?.defaultAdapter != null

  fun isEnabled(context: Context): Boolean =
    (context.getSystemService(Context.NFC_SERVICE) as? NfcManager)?.defaultAdapter?.isEnabled ?: false

  @Suppress("DEPRECATION")
  fun extractNdefMessages(intent: Intent): List<NdefMessage> {
    val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES, NdefMessage::class.java)
    } else {
      intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
    } ?: return emptyList()
    return raw.mapNotNull { it as? NdefMessage }
  }

  fun parseNdefTextRecords(message: NdefMessage): List<String> =
    message.records.mapNotNull { record ->
      val payload = record.payload
      if (payload.isEmpty()) return@mapNotNull null
      val status = payload[0].toInt()
      val isUtf16 = (status and 0x80) != 0
      val langLen = status and 0x3F
      if (1 + langLen > payload.size) return@mapNotNull null
      val charset: Charset = if (isUtf16) Charsets.UTF_16 else Charsets.UTF_8
      String(payload, 1 + langLen, payload.size - 1 - langLen, charset)
    }
}
