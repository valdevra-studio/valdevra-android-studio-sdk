package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
  primary = VasdkCyan,
  onPrimary = Color(0xFF082F49),
  primaryContainer = Color(0xFF0C4A6E),
  onPrimaryContainer = Color(0xFFE0F2FE),
  secondary = VasdkAmber,
  onSecondary = Color(0xFF451A03),
  secondaryContainer = Color(0xFF78350F),
  onSecondaryContainer = Color(0xFFFEF3C7),
  tertiary = VasdkEmerald,
  background = ObsidianBg,
  onBackground = SlateTextPrimary,
  surface = ObsidianSurface,
  onSurface = SlateTextPrimary,
  surfaceVariant = ObsidianSurfaceAlt,
  onSurfaceVariant = SlateTextMuted,
  outline = ObsidianOutline,
  error = VasdkRose,
)

private val LightColorScheme = lightColorScheme(
  primary = VasdkCyanDeep,
  onPrimary = Color.White,
  primaryContainer = Color(0xFFE0F2FE),
  onPrimaryContainer = Color(0xFF0C4A6E),
  secondary = VasdkAmberDeep,
  onSecondary = Color.White,
  secondaryContainer = Color(0xFFFEF3C7),
  onSecondaryContainer = Color(0xFF78350F),
  tertiary = Color(0xFF059669),
  background = LightBg,
  onBackground = LightTextPrimary,
  surface = LightSurface,
  onSurface = LightTextPrimary,
  surfaceVariant = LightSurfaceAlt,
  onSurfaceVariant = LightTextMuted,
  outline = LightOutline,
  error = Color(0xFFDC2626),
)

@Composable
fun VasdkStudioTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
  MaterialTheme(
    colorScheme = colorScheme,
    typography = Typography,
    content = content,
  )
}
