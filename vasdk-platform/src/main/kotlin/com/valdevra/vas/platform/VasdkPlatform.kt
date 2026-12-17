package com.valdevra.vas.platform

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets

enum class VasdkWindowSizeClass { COMPACT, MEDIUM, EXPANDED }

data class VasdkDeviceProfile(
  val apiLevel: Int,
  val releaseVersion: String,
  val manufacturer: String,
  val model: String,
  val screenWidthDp: Int,
  val screenHeightDp: Int,
  val windowSizeClass: VasdkWindowSizeClass,
  val isDarkMode: Boolean,
  val hasBluetooth: Boolean,
  val hasNfc: Boolean,
  val hasCamera: Boolean,
  val hasBiometrics: Boolean,
)

/**
 * Platform capability & adaptive form-factor inspector built over native PackageManager & Configuration.
 */
object VasdkDeviceCapabilities {
  @JvmStatic
  fun inspect(context: Context): VasdkDeviceProfile {
    val config = context.resources.configuration
    val widthDp = config.screenWidthDp
    val heightDp = config.screenHeightDp
    val sizeClass = when {
      widthDp >= 840 -> VasdkWindowSizeClass.EXPANDED
      widthDp >= 600 -> VasdkWindowSizeClass.MEDIUM
      else -> VasdkWindowSizeClass.COMPACT
    }
    val isDark = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val pm = context.packageManager

    return VasdkDeviceProfile(
      apiLevel = Build.VERSION.SDK_INT,
      releaseVersion = Build.VERSION.RELEASE ?: "unknown",
      manufacturer = Build.MANUFACTURER ?: "unknown",
      model = Build.MODEL ?: "unknown",
      screenWidthDp = widthDp,
      screenHeightDp = heightDp,
      windowSizeClass = sizeClass,
      isDarkMode = isDark,
      hasBluetooth = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH),
      hasNfc = pm.hasSystemFeature(PackageManager.FEATURE_NFC),
      hasCamera = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY),
      hasBiometrics = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT) || pm.hasSystemFeature(PackageManager.FEATURE_FACE)
      } else {
        pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
      },
    )
  }
}

object VasdkPermissionManager {
  @JvmStatic
  fun isGranted(context: Context, permission: String): Boolean =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

  @JvmStatic
  fun areAllGranted(context: Context, permissions: List<String>): Boolean =
    permissions.all { isGranted(context, it) }

  @JvmStatic
  fun missingPermissions(context: Context, permissions: List<String>): List<String> =
    permissions.filter { !isGranted(context, it) }
}

object VasdkClipboard {
  @JvmStatic
  fun copyText(context: Context, label: String, text: String): Boolean {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
    return true
  }

  @JvmStatic
  fun readText(context: Context): String? {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = manager.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
  }
}

object VasdkHaptics {
  @JvmStatic
  fun performConfirm(view: View) {
    val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      HapticFeedbackConstants.CONFIRM
    } else {
      HapticFeedbackConstants.KEYBOARD_TAP
    }
    view.performHapticFeedback(constant)
  }
}

/**
 * Native NotificationChannel & Notification builder helper without AndroidX Compat bloat.
 */
object VasdkNotificationHelper {
  @JvmStatic
  fun ensureChannel(
    context: Context,
    channelId: String,
    channelName: String,
    importance: Int = NotificationManager.IMPORTANCE_DEFAULT,
  ) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      if (manager.getNotificationChannel(channelId) == null) {
        manager.createNotificationChannel(NotificationChannel(channelId, channelName, importance))
      }
    }
  }

  @JvmStatic
  fun buildNotification(
    context: Context,
    channelId: String,
    title: String,
    text: String,
    smallIconRes: Int,
  ): Notification {
    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      Notification.Builder(context, channelId)
    } else {
      @Suppress("DEPRECATION")
      Notification.Builder(context)
    }
    return builder
      .setContentTitle(title)
      .setContentText(text)
      .setSmallIcon(smallIconRes)
      .setAutoCancel(true)
      .build()
  }
}

data class VasdkSafeInsets(
  val leftPx: Int = 0,
  val topPx: Int = 0,
  val rightPx: Int = 0,
  val bottomPx: Int = 0,
  val imeBottomPx: Int = 0,
  val hasDisplayCutout: Boolean = false,
)

/**
 * Native WindowInsets and DisplayCutout inspector without AndroidX Window/Core dependencies.
 */
object VasdkWindowInsetsHelper {
  @JvmStatic
  fun fromActivity(activity: Activity): VasdkSafeInsets {
    val decor = activity.window?.decorView ?: return VasdkSafeInsets()
    return inspect(decor)
  }

  @JvmStatic
  @Suppress("DEPRECATION")
  fun inspect(view: View): VasdkSafeInsets {
    val rootInsets = view.rootWindowInsets ?: return VasdkSafeInsets()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      val bars = rootInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
      val ime = rootInsets.getInsets(WindowInsets.Type.ime())
      return VasdkSafeInsets(
        leftPx = bars.left,
        topPx = bars.top,
        rightPx = bars.right,
        bottomPx = bars.bottom,
        imeBottomPx = ime.bottom,
        hasDisplayCutout = rootInsets.displayCutout != null,
      )
    }
    val hasCutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      rootInsets.displayCutout != null
    } else {
      false
    }
    return VasdkSafeInsets(
      leftPx = rootInsets.systemWindowInsetLeft,
      topPx = rootInsets.systemWindowInsetTop,
      rightPx = rootInsets.systemWindowInsetRight,
      bottomPx = rootInsets.systemWindowInsetBottom,
      imeBottomPx = 0,
      hasDisplayCutout = hasCutout,
    )
  }
}
