package com.example

import android.app.Application
import com.valdevra.vas.architecture.VasdkContainer
import com.valdevra.vas.core.VasdkConfig
import com.valdevra.vas.core.VasdkLogLevel
import com.valdevra.vas.core.VasdkLogger
import com.valdevra.vas.core.VasdkVersion
import com.valdevra.vas.runtime.VasdkModule
import com.valdevra.vas.runtime.VasdkModuleDescriptor
import com.valdevra.vas.runtime.VasdkRuntime

class VasdkStudioApp : Application() {
  override fun onCreate() {
    super.onCreate()
    val config = VasdkConfig.Builder()
      .appId(packageName)
      .environment(VasdkConfig.Environment.DEVELOPMENT)
      .minLogLevel(VasdkLogLevel.DEBUG)
      .enableDiagnostics(true)
      .property("sdk.name", "Valdevra Android Studio SDK")
      .property("sdk.shortName", "VAS")
      .property("sdk.group", "com.valdevra")
      .property("sdk.artifact", "valdevra-android-studio-sdk")
      .build()

    val coreModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-core", VasdkVersion.CURRENT)
      override fun onInitialize(runtime: VasdkRuntime) {
        VasdkLogger.d("VasdkStudioApp", "vasdk-core initialized")
      }
    }
    val concurrencyModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-concurrency", VasdkVersion.CURRENT, listOf("vasdk-core"))
      override fun onInitialize(runtime: VasdkRuntime) {
        VasdkLogger.d("VasdkStudioApp", "vasdk-concurrency dispatchers ready")
      }
    }
    val architectureModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-architecture", VasdkVersion.CURRENT, listOf("vasdk-core", "vasdk-concurrency"))
      override fun onInitialize(runtime: VasdkRuntime) {
        val container = VasdkContainer()
        container.singleton { config }
        runtime.services.register(container)
      }
    }
    val uiModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-ui", VasdkVersion.CURRENT, listOf("vasdk-core", "vasdk-concurrency"))
      override fun onInitialize(runtime: VasdkRuntime) {
        VasdkLogger.d("VasdkStudioApp", "vasdk-ui native canvas engine ready")
      }
    }
    val dataModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-data", VasdkVersion.CURRENT, listOf("vasdk-core"))
      override fun onInitialize(runtime: VasdkRuntime) {}
    }
    val networkModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-network", VasdkVersion.CURRENT, listOf("vasdk-core", "vasdk-concurrency"))
      override fun onInitialize(runtime: VasdkRuntime) {}
    }
    val securityModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-security", VasdkVersion.CURRENT, listOf("vasdk-core"))
      override fun onInitialize(runtime: VasdkRuntime) {}
    }
    val platformModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-platform", VasdkVersion.CURRENT, listOf("vasdk-core"))
      override fun onInitialize(runtime: VasdkRuntime) {}
    }
    val mediaModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-media", VasdkVersion.CURRENT, listOf("vasdk-core", "vasdk-data", "vasdk-network"))
      override fun onInitialize(runtime: VasdkRuntime) {}
    }
    val hardwareModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-hardware", VasdkVersion.CURRENT, listOf("vasdk-core", "vasdk-platform"))
      override fun onInitialize(runtime: VasdkRuntime) {}
    }
    val servicesModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-services", VasdkVersion.CURRENT, listOf("vasdk-core", "vasdk-data"))
      override fun onInitialize(runtime: VasdkRuntime) {}
    }
    val aiModule = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("vasdk-ai", VasdkVersion.CURRENT, listOf("vasdk-core", "vasdk-concurrency"))
      override fun onInitialize(runtime: VasdkRuntime) {}
    }

    VasdkRuntime.initialize(
      context = this,
      config = config,
      modules = listOf(
        aiModule,
        servicesModule,
        hardwareModule,
        mediaModule,
        platformModule,
        securityModule,
        networkModule,
        dataModule,
        uiModule,
        architectureModule,
        concurrencyModule,
        coreModule,
      ),
    )
  }
}
