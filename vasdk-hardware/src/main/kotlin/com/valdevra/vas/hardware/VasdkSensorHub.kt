package com.valdevra.vas.hardware

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult

enum class VasdkSensorType(val androidType: Int) {
  ACCELEROMETER(Sensor.TYPE_ACCELEROMETER),
  GYROSCOPE(Sensor.TYPE_GYROSCOPE),
  MAGNETOMETER(Sensor.TYPE_MAGNETIC_FIELD),
  LIGHT(Sensor.TYPE_LIGHT),
  PROXIMITY(Sensor.TYPE_PROXIMITY),
}

data class VasdkSensorReading(
  val type: VasdkSensorType,
  val values: FloatArray,
  val accuracy: Int,
  val timestampNs: Long,
) {
  override fun equals(other: Any?): Boolean =
    other is VasdkSensorReading && type == other.type && timestampNs == other.timestampNs && values.contentEquals(other.values)

  override fun hashCode(): Int = type.hashCode() * 31 + values.contentHashCode()
}

/**
 * Native SensorManager observer supporting lifecycle-safe disposable sensor streams.
 */
class VasdkSensorHub(context: Context) {
  private val sensorManager: SensorManager? =
    (context.applicationContext ?: context).getSystemService(Context.SENSOR_SERVICE) as? SensorManager

  fun isAvailable(type: VasdkSensorType): Boolean =
    sensorManager?.getDefaultSensor(type.androidType) != null

  fun availableTypes(): List<VasdkSensorType> =
    VasdkSensorType.entries.filter { isAvailable(it) }

  fun observe(
    type: VasdkSensorType,
    samplingPeriodUs: Int = SensorManager.SENSOR_DELAY_UI,
    onReading: (VasdkSensorReading) -> Unit,
  ): VasdkResult<VasdkDisposable> {
    val mgr = sensorManager
      ?: return VasdkResult.Failure(VasdkError.Platform("SensorManager unavailable on this device"))
    val sensor = mgr.getDefaultSensor(type.androidType)
      ?: return VasdkResult.Failure(VasdkError.Platform("Sensor ${type.name} not present on device"))

    val listener = object : SensorEventListener {
      override fun onSensorChanged(event: SensorEvent) {
        onReading(
          VasdkSensorReading(
            type = type,
            values = event.values.copyOf(),
            accuracy = event.accuracy,
            timestampNs = event.timestamp,
          ),
        )
      }

      override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    val registered = mgr.registerListener(listener, sensor, samplingPeriodUs)
    if (!registered) {
      return VasdkResult.Failure(VasdkError.Platform("Failed to register listener for ${type.name}"))
    }
    return VasdkResult.Success(VasdkDisposable { mgr.unregisterListener(listener) })
  }
}
