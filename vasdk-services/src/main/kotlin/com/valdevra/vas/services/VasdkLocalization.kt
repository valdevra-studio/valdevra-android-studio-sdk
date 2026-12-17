package com.valdevra.vas.services

import android.text.TextUtils
import android.view.View
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight, dependency-free localization and formatting helper built on standard JVM/Android APIs.
 */
class VasdkFormatter(
  val locale: Locale = Locale.getDefault(),
) {
  val isRtl: Boolean
    get() = TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL

  fun formatNumber(value: Number, maxFractionDigits: Int = 2): String =
    NumberFormat.getNumberInstance(locale).apply {
      maximumFractionDigits = maxFractionDigits
    }.format(value)

  fun formatCurrency(amount: Double, currencyCode: String = "USD"): String =
    NumberFormat.getCurrencyInstance(locale).apply {
      runCatching { currency = Currency.getInstance(currencyCode) }
    }.format(amount)

  fun formatDate(epochMs: Long, style: Int = DateFormat.MEDIUM): String =
    DateFormat.getDateInstance(style, locale).format(Date(epochMs))

  fun formatRelativeTime(targetMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val diffSec = (nowMs - targetMs) / 1000L
    val absSec = kotlin.math.abs(diffSec)
    val suffix = if (diffSec >= 0) "ago" else "from now"
    return when {
      absSec < 5 -> "just now"
      absSec < 60 -> "${absSec}s $suffix"
      absSec < 3600 -> "${absSec / 60}m $suffix"
      absSec < 86400 -> "${absSec / 3600}h $suffix"
      else -> "${absSec / 86400}d $suffix"
    }
  }
}

/**
 * Runtime multi-locale string catalog supporting placeholder interpolation ({key}) and locale fallback.
 */
class VasdkStringCatalog(
  private val defaultLanguageTag: String = "en",
) {
  private val tables = ConcurrentHashMap<String, MutableMap<String, String>>()

  fun register(languageTag: String, entries: Map<String, String>) {
    val normalized = languageTag.lowercase(Locale.ROOT)
    val map = tables.getOrPut(normalized) { ConcurrentHashMap() }
    map.putAll(entries)
  }

  fun resolve(
    key: String,
    locale: Locale = Locale.getDefault(),
    args: Map<String, Any?> = emptyMap(),
  ): String {
    val fullTag = locale.toLanguageTag().lowercase(Locale.ROOT)
    val langOnly = locale.language.lowercase(Locale.ROOT)
    val template = tables[fullTag]?.get(key)
      ?: tables[langOnly]?.get(key)
      ?: tables[defaultLanguageTag.lowercase(Locale.ROOT)]?.get(key)
      ?: key

    var out = template
    for ((argKey, argVal) in args) {
      out = out.replace("{$argKey}", argVal?.toString().orEmpty())
    }
    return out
  }
}
