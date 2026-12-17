package com.valdevra.vas.core

import java.util.concurrent.ConcurrentHashMap

data class VasdkConfig(
  val appId: String = "vasdk.app",
  val environment: Environment = Environment.PRODUCTION,
  val minLogLevel: VasdkLogLevel = VasdkLogLevel.INFO,
  val enableDiagnostics: Boolean = true,
  val properties: Map<String, String> = emptyMap(),
) {
  enum class Environment { DEVELOPMENT, STAGING, PRODUCTION }

  class Builder {
    private var appId: String = "vasdk.app"
    private var environment: Environment = Environment.PRODUCTION
    private var minLogLevel: VasdkLogLevel = VasdkLogLevel.INFO
    private var enableDiagnostics: Boolean = true
    private val properties = mutableMapOf<String, String>()

    fun appId(id: String) = apply { this.appId = id }
    fun environment(env: Environment) = apply { this.environment = env }
    fun minLogLevel(level: VasdkLogLevel) = apply { this.minLogLevel = level }
    fun enableDiagnostics(enabled: Boolean) = apply { this.enableDiagnostics = enabled }
    fun property(key: String, value: String) = apply { this.properties[key] = value }

    fun build(): VasdkConfig = VasdkConfig(
      appId = appId,
      environment = environment,
      minLogLevel = minLogLevel,
      enableDiagnostics = enableDiagnostics,
      properties = properties.toMap(),
    )
  }
}

data class VasdkCapability(
  val id: String,
  val available: Boolean,
  val detail: String = "",
)

class VasdkCapabilityRegistry {
  private val capabilities = ConcurrentHashMap<String, VasdkCapability>()

  fun register(capability: VasdkCapability) {
    capabilities[capability.id] = capability
  }

  fun isAvailable(id: String): Boolean = capabilities[id]?.available == true

  fun get(id: String): VasdkCapability? = capabilities[id]

  fun all(): List<VasdkCapability> = capabilities.values.sortedBy { it.id }
}
