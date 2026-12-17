package com.valdevra.vas.data

import android.content.Context
import android.content.SharedPreferences
import android.util.LruCache
import com.valdevra.vas.concurrency.VasdkDisposableObservable
import com.valdevra.vas.concurrency.VasdkMutableState
import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.runCatchingVasdk
import org.json.JSONArray
import org.json.JSONObject

/**
 * Typed key-value persistence over Android SharedPreferences with reactive VasdkObservable support.
 */
class VasdkPreferences(
  context: Context,
  name: String = "vasdk_prefs",
) {
  private val prefs: SharedPreferences =
    (context.applicationContext ?: context).getSharedPreferences(name, Context.MODE_PRIVATE)

  fun putString(key: String, value: String) = prefs.edit().putString(key, value).apply()
  fun getString(key: String, defaultValue: String = ""): String = prefs.getString(key, defaultValue) ?: defaultValue

  fun putInt(key: String, value: Int) = prefs.edit().putInt(key, value).apply()
  fun getInt(key: String, defaultValue: Int = 0): Int = prefs.getInt(key, defaultValue)

  fun putLong(key: String, value: Long) = prefs.edit().putLong(key, value).apply()
  fun getLong(key: String, defaultValue: Long = 0L): Long = prefs.getLong(key, defaultValue)

  fun putFloat(key: String, value: Float) = prefs.edit().putFloat(key, value).apply()
  fun getFloat(key: String, defaultValue: Float = 0f): Float = prefs.getFloat(key, defaultValue)

  fun putBoolean(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
  fun getBoolean(key: String, defaultValue: Boolean = false): Boolean = prefs.getBoolean(key, defaultValue)

  fun putStringSet(key: String, value: Set<String>) = prefs.edit().putStringSet(key, HashSet(value)).apply()
  fun getStringSet(key: String, defaultValue: Set<String> = emptySet()): Set<String> =
    prefs.getStringSet(key, null)?.let { HashSet(it) } ?: defaultValue

  fun contains(key: String): Boolean = prefs.contains(key)
  fun remove(key: String) = prefs.edit().remove(key).apply()
  fun clear() = prefs.edit().clear().apply()

  fun observeString(key: String, defaultValue: String = ""): VasdkDisposableObservable<String> {
    val state = VasdkMutableState(getString(key, defaultValue))
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
      if (changedKey == key || changedKey == null) {
        state.set(getString(key, defaultValue))
      }
    }
    prefs.registerOnSharedPreferenceChangeListener(listener)
    return object : VasdkDisposableObservable<String> {
      // Hold a strong reference to listener for the lifetime of this observable because SharedPreferences stores listeners weakly.
      private val strongListener = listener
      override val value: String get() = state.value

      override fun observe(notifyImmediately: Boolean, observer: (String) -> Unit): VasdkDisposable =
        state.observe(notifyImmediately, observer)

      override fun dispose() {
        prefs.unregisterOnSharedPreferenceChangeListener(strongListener)
      }
    }
  }
}

/**
 * Thread-safe bounded LRU memory cache with optional per-entry TTL expiration.
 */
class VasdkMemoryCache<K : Any, V : Any>(
  maxEntries: Int = 128,
  private val defaultTtlMs: Long = 0L,
) {
  private data class Entry<V>(val value: V, val expiresAtMs: Long)

  private val lru = LruCache<K, Entry<V>>(maxEntries)

  @Synchronized
  fun put(key: K, value: V, ttlMs: Long = defaultTtlMs) {
    val expiresAt = if (ttlMs > 0L) System.currentTimeMillis() + ttlMs else Long.MAX_VALUE
    lru.put(key, Entry(value, expiresAt))
  }

  @Synchronized
  fun get(key: K): V? {
    val entry = lru.get(key) ?: return null
    if (System.currentTimeMillis() > entry.expiresAtMs) {
      lru.remove(key)
      return null
    }
    return entry.value
  }

  @Synchronized
  fun remove(key: K) {
    lru.remove(key)
  }

  @Synchronized
  fun size(): Int = lru.size()

  @Synchronized
  fun clear() = lru.evictAll()
}

/**
 * Lightweight zero-dependency JSON utilities over Android's native org.json API.
 */
object VasdkJson {
  fun parseObject(raw: String): VasdkResult<JSONObject> = runCatchingVasdk(
    errorMapper = { VasdkError.Validation("Invalid JSON object: ${it.message}", cause = it) },
  ) {
    JSONObject(raw)
  }

  fun parseArray(raw: String): VasdkResult<JSONArray> = runCatchingVasdk(
    errorMapper = { VasdkError.Validation("Invalid JSON array: ${it.message}", cause = it) },
  ) {
    JSONArray(raw)
  }

  inline fun buildObject(block: JSONObject.() -> Unit): String = JSONObject().apply(block).toString()
}
