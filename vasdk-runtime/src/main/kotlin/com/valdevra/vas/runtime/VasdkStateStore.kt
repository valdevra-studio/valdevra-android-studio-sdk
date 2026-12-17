package com.valdevra.vas.runtime

import android.os.Bundle
import java.util.concurrent.ConcurrentHashMap

/**
 * Saved-state store supporting configuration changes and process-death Bundle serialization.
 */
class VasdkStateStore(initialBundle: Bundle? = null) {
  private val values = ConcurrentHashMap<String, Any>()

  init {
    if (initialBundle != null) {
      restoreFromBundle(initialBundle)
    }
  }

  fun putString(key: String, value: String) {
    values[key] = value
  }

  fun getString(key: String, defaultValue: String? = null): String? =
    (values[key] as? String) ?: defaultValue

  fun putInt(key: String, value: Int) {
    values[key] = value
  }

  fun getInt(key: String, defaultValue: Int = 0): Int =
    (values[key] as? Int) ?: defaultValue

  fun putLong(key: String, value: Long) {
    values[key] = value
  }

  fun getLong(key: String, defaultValue: Long = 0L): Long =
    (values[key] as? Long) ?: defaultValue

  fun putBoolean(key: String, value: Boolean) {
    values[key] = value
  }

  fun getBoolean(key: String, defaultValue: Boolean = false): Boolean =
    (values[key] as? Boolean) ?: defaultValue

  fun putDouble(key: String, value: Double) {
    values[key] = value
  }

  fun getDouble(key: String, defaultValue: Double = 0.0): Double =
    (values[key] as? Double) ?: defaultValue

  fun putFloat(key: String, value: Float) {
    values[key] = value
  }

  fun getFloat(key: String, defaultValue: Float = 0f): Float =
    (values[key] as? Float) ?: defaultValue

  fun putByteArray(key: String, value: ByteArray) {
    values[key] = value.copyOf()
  }

  fun getByteArray(key: String): ByteArray? =
    (values[key] as? ByteArray)?.copyOf()

  fun putStringList(key: String, value: List<String>) {
    values[key] = ArrayList(value)
  }

  @Suppress("UNCHECKED_CAST")
  fun getStringList(key: String): List<String>? =
    (values[key] as? List<String>)?.toList()

  fun remove(key: String) {
    values.remove(key)
  }

  fun clear() {
    values.clear()
  }

  fun contains(key: String): Boolean = values.containsKey(key)

  fun keys(): Set<String> = values.keys.toSet()

  fun saveToBundle(): Bundle {
    val bundle = Bundle()
    for ((k, v) in values) {
      when (v) {
        is String -> bundle.putString(k, v)
        is Int -> bundle.putInt(k, v)
        is Long -> bundle.putLong(k, v)
        is Boolean -> bundle.putBoolean(k, v)
        is Double -> bundle.putDouble(k, v)
        is Float -> bundle.putFloat(k, v)
        is ByteArray -> bundle.putByteArray(k, v)
        is ArrayList<*> -> {
          @Suppress("UNCHECKED_CAST")
          bundle.putStringArrayList(k, ArrayList(v.filterIsInstance<String>()))
        }
      }
    }
    return bundle
  }

  @Suppress("DEPRECATION")
  fun restoreFromBundle(bundle: Bundle) {
    for (key in bundle.keySet()) {
      val v = bundle.get(key)
      if (v != null) {
        values[key] = v
      }
    }
  }
}
