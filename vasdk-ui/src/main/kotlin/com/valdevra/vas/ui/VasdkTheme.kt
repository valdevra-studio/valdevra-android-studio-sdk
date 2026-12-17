package com.valdevra.vas.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build

data class VasdkColorScheme(
  val primary: Int,
  val onPrimary: Int,
  val secondary: Int,
  val onSecondary: Int,
  val background: Int,
  val surface: Int,
  val surfaceVariant: Int,
  val onSurface: Int,
  val onSurfaceMuted: Int,
  val border: Int,
  val success: Int,
  val warning: Int,
  val error: Int,
)

data class VasdkTextStyle(
  val sizeSp: Float,
  val bold: Boolean = false,
  val monospace: Boolean = false,
  val lineHeightMultiplier: Float = 1.3f,
) {
  fun resolveTypeface(): Typeface = when {
    monospace && bold -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    monospace -> Typeface.MONOSPACE
    bold -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    else -> Typeface.SANS_SERIF
  }
}

data class VasdkTypography(
  val headline: VasdkTextStyle = VasdkTextStyle(sizeSp = 20f, bold = true),
  val title: VasdkTextStyle = VasdkTextStyle(sizeSp = 16f, bold = true),
  val body: VasdkTextStyle = VasdkTextStyle(sizeSp = 14f, bold = false),
  val label: VasdkTextStyle = VasdkTextStyle(sizeSp = 12f, bold = true),
  val code: VasdkTextStyle = VasdkTextStyle(sizeSp = 12f, bold = false, monospace = true),
)

data class VasdkTheme(
  val isDark: Boolean,
  val colors: VasdkColorScheme,
  val typography: VasdkTypography = VasdkTypography(),
  val defaultCornerRadiusDp: Float = 14f,
) {
  companion object {
    val Light = VasdkTheme(
      isDark = false,
      colors = VasdkColorScheme(
        primary = Color.parseColor("#0284C7"),
        onPrimary = Color.WHITE,
        secondary = Color.parseColor("#D97706"),
        onSecondary = Color.WHITE,
        background = Color.parseColor("#F8FAFC"),
        surface = Color.WHITE,
        surfaceVariant = Color.parseColor("#EFF6FF"),
        onSurface = Color.parseColor("#0F172A"),
        onSurfaceMuted = Color.parseColor("#475569"),
        border = Color.parseColor("#CBD5E1"),
        success = Color.parseColor("#059669"),
        warning = Color.parseColor("#D97706"),
        error = Color.parseColor("#DC2626"),
      ),
    )

    val Dark = VasdkTheme(
      isDark = true,
      colors = VasdkColorScheme(
        primary = Color.parseColor("#38BDF8"),
        onPrimary = Color.parseColor("#082F49"),
        secondary = Color.parseColor("#F59E0B"),
        onSecondary = Color.parseColor("#451A03"),
        background = Color.parseColor("#0B1120"),
        surface = Color.parseColor("#111C33"),
        surfaceVariant = Color.parseColor("#1E293B"),
        onSurface = Color.parseColor("#F1F5F9"),
        onSurfaceMuted = Color.parseColor("#94A3B8"),
        border = Color.parseColor("#334155"),
        success = Color.parseColor("#34D399"),
        warning = Color.parseColor("#FBBF24"),
        error = Color.parseColor("#F87171"),
      ),
    )

    @JvmStatic
    fun fromContext(context: Context, dynamicColor: Boolean = true): VasdkTheme {
      val nightFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
      val isDark = nightFlags == Configuration.UI_MODE_NIGHT_YES
      val base = if (isDark) Dark else Light
      if (!dynamicColor || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return base
      }
      return runCatching {
        val accent = context.getColor(
          if (isDark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600,
        )
        val secondary = context.getColor(
          if (isDark) android.R.color.system_accent2_200 else android.R.color.system_accent2_600,
        )
        base.copy(colors = base.colors.copy(primary = accent, secondary = secondary))
      }.getOrDefault(base)
    }

    fun withAlpha(color: Int, alphaFraction: Float): Int {
      val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
      return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }
  }
}
