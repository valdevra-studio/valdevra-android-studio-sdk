package com.valdevra.vas.services

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration

enum class VasdkFormFactor { PHONE, TABLET, FOLDABLE_OR_LARGE, TV, WATCH, AUTOMOTIVE }

enum class VasdkAdaptiveSizeClass { COMPACT, MEDIUM, EXPANDED }

enum class VasdkDevicePosture { NORMAL, WIDE_SPAN }

data class VasdkAdaptiveProfile(
  val formFactor: VasdkFormFactor,
  val widthClass: VasdkAdaptiveSizeClass,
  val heightClass: VasdkAdaptiveSizeClass,
  val posture: VasdkDevicePosture,
  val widthDp: Int,
  val heightDp: Int,
  val suggestedColumns: Int,
  val useNavigationRail: Boolean,
)

/**
 * Native adaptive layout & multi-device capability inspector (Phone, Tablet, Foldable, TV, Watch, Auto)
 * implemented without AndroidX WindowManager or Compose dependencies.
 */
object VasdkAdaptiveInspector {

  fun inspect(context: Context): VasdkAdaptiveProfile {
    val res = context.resources
    val cfg = res.configuration
    val dm = res.displayMetrics
    val widthDp = if (cfg.screenWidthDp > 0) cfg.screenWidthDp else (dm.widthPixels / dm.density).toInt()
    val heightDp = if (cfg.screenHeightDp > 0) cfg.screenHeightDp else (dm.heightPixels / dm.density).toInt()

    val widthClass = when {
      widthDp < 600 -> VasdkAdaptiveSizeClass.COMPACT
      widthDp < 840 -> VasdkAdaptiveSizeClass.MEDIUM
      else -> VasdkAdaptiveSizeClass.EXPANDED
    }
    val heightClass = when {
      heightDp < 480 -> VasdkAdaptiveSizeClass.COMPACT
      heightDp < 900 -> VasdkAdaptiveSizeClass.MEDIUM
      else -> VasdkAdaptiveSizeClass.EXPANDED
    }

    val pm = context.packageManager
    val uiMode = (context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType
      ?: Configuration.UI_MODE_TYPE_NORMAL

    val formFactor = when {
      pm.hasSystemFeature(PackageManager.FEATURE_WATCH) || uiMode == Configuration.UI_MODE_TYPE_WATCH -> VasdkFormFactor.WATCH
      pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE) || uiMode == Configuration.UI_MODE_TYPE_CAR -> VasdkFormFactor.AUTOMOTIVE
      pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) || uiMode == Configuration.UI_MODE_TYPE_TELEVISION -> VasdkFormFactor.TV
      widthDp >= 840 -> VasdkFormFactor.FOLDABLE_OR_LARGE
      cfg.smallestScreenWidthDp >= 600 -> VasdkFormFactor.TABLET
      else -> VasdkFormFactor.PHONE
    }

    val posture = if (widthDp >= 720 && widthDp > heightDp) {
      VasdkDevicePosture.WIDE_SPAN
    } else {
      VasdkDevicePosture.NORMAL
    }

    val columns = when (widthClass) {
      VasdkAdaptiveSizeClass.COMPACT -> 1
      VasdkAdaptiveSizeClass.MEDIUM -> 2
      VasdkAdaptiveSizeClass.EXPANDED -> 3
    }

    return VasdkAdaptiveProfile(
      formFactor = formFactor,
      widthClass = widthClass,
      heightClass = heightClass,
      posture = posture,
      widthDp = widthDp,
      heightDp = heightDp,
      suggestedColumns = columns,
      useNavigationRail = widthClass != VasdkAdaptiveSizeClass.COMPACT,
    )
  }
}
