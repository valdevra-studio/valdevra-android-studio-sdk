package com.valdevra.vas

import android.content.Context
import com.valdevra.vas.core.VasdkConfig
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.VasdkVersion
import com.valdevra.vas.runtime.VasdkModule
import com.valdevra.vas.runtime.VasdkRuntime

/**
 * Official entry point and identity manifest for **VAS — Valdevra Android Studio SDK**.
 *
 * Tagline: *Build Native. Build Independently. Build with Valdevra.*
 */
object VasSdk {
  const val PROJECT_NAME: String = "Valdevra Android Studio SDK"
  const val SHORT_NAME: String = "VAS"
  const val TAGLINE: String = "Build Native. Build Independently. Build with Valdevra."
  const val DESCRIPTION: String =
    "An independent, lightweight, high-performance native Android SDK and development ecosystem for building modern Android applications."
  const val GITHUB_REPOSITORY: String = "valdevra-android-studio-sdk"
  const val GITHUB_URL: String = "https://github.com/valdevra/valdevra-android-studio-sdk"
  const val MAVEN_GROUP_ID: String = "com.valdevra"
  const val MAVEN_ARTIFACT_ID: String = "valdevra-android-studio-sdk"
  const val ROOT_PACKAGE: String = "com.valdevra.vas"

  @JvmField
  val VERSION: VasdkVersion = VasdkVersion.CURRENT

  @JvmStatic
  fun initialize(
    context: Context,
    config: VasdkConfig = VasdkConfig.Builder().build(),
    modules: List<VasdkModule> = emptyList(),
  ): VasdkResult<VasdkRuntime> = VasdkRuntime.initialize(
    context = context,
    config = config,
    modules = modules,
  )

  @JvmStatic
  fun currentOrNull(): VasdkRuntime? = VasdkRuntime.currentOrNull()
}
