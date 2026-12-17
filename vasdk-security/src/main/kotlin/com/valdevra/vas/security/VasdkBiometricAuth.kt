package com.valdevra.vas.security

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import java.util.concurrent.Executor

enum class VasdkBiometricAvailability {
  AVAILABLE,
  NOT_ENROLLED,
  NO_HARDWARE,
  SECURITY_UPDATE_REQUIRED,
  DEVICE_CREDENTIAL_FALLBACK,
  UNAVAILABLE,
}

sealed class VasdkBiometricResult {
  data object Succeeded : VasdkBiometricResult()
  data object Cancelled : VasdkBiometricResult()
  data class Failed(val error: VasdkError.Security) : VasdkBiometricResult()
}

/**
 * Native Android BiometricPrompt & Keyguard availability/authentication helper (zero AndroidX dependency).
 */
object VasdkBiometricAuth {

  fun checkAvailability(context: Context): VasdkBiometricAvailability {
    val app = context.applicationContext ?: context
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      if (app.checkSelfPermission(Manifest.permission.USE_BIOMETRIC) != PackageManager.PERMISSION_GRANTED) {
        return if (isDeviceSecure(app)) {
          VasdkBiometricAvailability.DEVICE_CREDENTIAL_FALLBACK
        } else {
          VasdkBiometricAvailability.UNAVAILABLE
        }
      }
      val bm = app.getSystemService(BiometricManager::class.java)
      if (bm != null) {
        return when (queryBiometricManager(bm)) {
          BiometricManager.BIOMETRIC_SUCCESS -> VasdkBiometricAvailability.AVAILABLE
          BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
            if (isDeviceSecure(app)) VasdkBiometricAvailability.DEVICE_CREDENTIAL_FALLBACK
            else VasdkBiometricAvailability.NOT_ENROLLED
          }
          BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
          BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> VasdkBiometricAvailability.NO_HARDWARE
          BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> VasdkBiometricAvailability.SECURITY_UPDATE_REQUIRED
          else -> VasdkBiometricAvailability.UNAVAILABLE
        }
      }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val hasFingerprint = app.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
      return if (hasFingerprint) VasdkBiometricAvailability.AVAILABLE else VasdkBiometricAvailability.NO_HARDWARE
    }
    return if (isDeviceSecure(app)) {
      VasdkBiometricAvailability.DEVICE_CREDENTIAL_FALLBACK
    } else {
      VasdkBiometricAvailability.UNAVAILABLE
    }
  }

  fun isDeviceSecure(context: Context): Boolean {
    val km = (context.applicationContext ?: context).getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    return km?.isDeviceSecure == true
  }

  fun authenticate(
    context: Context,
    title: String,
    subtitle: String = "",
    description: String = "",
    negativeButtonText: String = "Cancel",
    executor: Executor? = null,
    cancellationSignal: CancellationSignal = CancellationSignal(),
    onResult: (VasdkBiometricResult) -> Unit,
  ): VasdkResult<CancellationSignal> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
      return VasdkResult.Failure(
        VasdkError.Platform("Native BiometricPrompt requires Android API 28+ (current API ${Build.VERSION.SDK_INT})"),
      )
    }
    if (context.checkSelfPermission(Manifest.permission.USE_BIOMETRIC) != PackageManager.PERMISSION_GRANTED) {
      return VasdkResult.Failure(
        VasdkError.Platform(
          message = "USE_BIOMETRIC permission not granted",
          missingPermission = Manifest.permission.USE_BIOMETRIC,
        ),
      )
    }

    val resolvedExecutor = executor ?: context.mainExecutor
    val builder = BiometricPrompt.Builder(context)
      .setTitle(title)
      .apply {
        if (subtitle.isNotEmpty()) setSubtitle(subtitle)
        if (description.isNotEmpty()) setDescription(description)
        setNegativeButton(negativeButtonText, resolvedExecutor) { _, _ ->
          onResult(VasdkBiometricResult.Cancelled)
        }
      }

    launchBiometricPrompt(builder.build(), cancellationSignal, resolvedExecutor, onResult)
    return VasdkResult.Success(cancellationSignal)
  }

  @SuppressLint("MissingPermission")
  @Suppress("DEPRECATION")
  private fun queryBiometricManager(bm: BiometricManager): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) bm.canAuthenticate()
    else -1

  @SuppressLint("MissingPermission")
  private fun launchBiometricPrompt(
    prompt: BiometricPrompt,
    cancellationSignal: CancellationSignal,
    resolvedExecutor: Executor,
    onResult: (VasdkBiometricResult) -> Unit,
  ) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
    prompt.authenticate(
      cancellationSignal,
      resolvedExecutor,
      object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
          onResult(VasdkBiometricResult.Succeeded)
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
          if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
            errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
          ) {
            onResult(VasdkBiometricResult.Cancelled)
          } else {
            onResult(
              VasdkBiometricResult.Failed(
                VasdkError.Security("Biometric authentication error ($errorCode): ${errString ?: "unknown"}"),
              ),
            )
          }
        }

        override fun onAuthenticationFailed() {
          onResult(VasdkBiometricResult.Failed(VasdkError.Security("Biometric sample not recognized")))
        }
      },
    )
  }
}
