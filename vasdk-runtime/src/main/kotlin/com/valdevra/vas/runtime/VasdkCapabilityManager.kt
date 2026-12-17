package com.valdevra.vas.runtime

import android.os.Build
import com.valdevra.vas.core.VasdkCapability
import com.valdevra.vas.core.VasdkCapabilityContract
import com.valdevra.vas.core.VasdkCapabilityDescriptor
import com.valdevra.vas.core.VasdkCapabilityGraphResolver
import com.valdevra.vas.core.VasdkCapabilityRegistry
import com.valdevra.vas.core.VasdkCapabilityState
import com.valdevra.vas.core.VasdkDiagnostics
import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import java.util.concurrent.ConcurrentHashMap

/**
 * Runtime Adaptive Capability Architecture (ACA) coordinator providing lazy activation,
 * dependency & conflict resolution, atomic rollback on failure, and ordered disposal.
 */
class VasdkCapabilityManager(
  private val registry: VasdkCapabilityRegistry = VasdkCapabilityRegistry(),
  private val apiLevelProvider: () -> Int = { Build.VERSION.SDK_INT },
) : VasdkDisposable {

  private class Entry<T : Any>(
    val contract: VasdkCapabilityContract<T>,
  ) {
    var state: VasdkCapabilityState = VasdkCapabilityState.REGISTERED
    var instance: T? = null
  }

  private val entries = ConcurrentHashMap<String, Entry<*>>()
  private val activationOrder = ArrayList<String>()
  private val lock = Any()

  fun <T : Any> register(contract: VasdkCapabilityContract<T>) {
    synchronized(lock) {
      val id = contract.descriptor.id
      val apiLevel = apiLevelProvider()
      val supported = contract.isSupported(apiLevel)
      val entry = Entry(contract).apply {
        state = if (supported) VasdkCapabilityState.INACTIVE else VasdkCapabilityState.UNAVAILABLE
      }
      entries[id] = entry
      registry.register(
        VasdkCapability(
          id = id,
          available = supported,
          detail = if (supported) "Registered (${entry.state.name.lowercase()})" else "Requires API ${contract.descriptor.minApiLevel}",
        ),
      )
    }
  }

  fun stateOf(id: String): VasdkCapabilityState = entries[id]?.state ?: VasdkCapabilityState.UNAVAILABLE

  fun descriptors(): List<VasdkCapabilityDescriptor> =
    entries.values.map { it.contract.descriptor }.sortedBy { it.id }

  fun activate(id: String): VasdkResult<Any> = synchronized(lock) {
    val existing = entries[id]
      ?: return VasdkResult.Failure(VasdkError.State("Capability '$id' is not registered"))
    val existingInstance = existing.instance
    if (existing.state == VasdkCapabilityState.ACTIVE && existingInstance != null) {
      return VasdkResult.Success(existingInstance)
    }

    val apiLevel = apiLevelProvider()
    val descMap = entries.mapValues { it.value.contract.descriptor }
    val orderResult = VasdkCapabilityGraphResolver.resolveActivationOrder(listOf(id), descMap, apiLevel)
    val order = when (orderResult) {
      is VasdkResult.Success -> orderResult.value
      is VasdkResult.Failure -> return orderResult
    }

    // Check conflicts with already-active capabilities outside the target subgraph
    val activeIds = entries.filterValues { it.state == VasdkCapabilityState.ACTIVE }.keys
    for (candidateId in order) {
      val candidateDesc = descMap[candidateId] ?: continue
      for (conflictId in candidateDesc.conflictsWith) {
        if (conflictId in activeIds && conflictId !in order) {
          return VasdkResult.Failure(
            VasdkError.State("Cannot activate '$candidateId': conflicts with active capability '$conflictId'"),
          )
        }
      }
      for (activeId in activeIds) {
        val activeDesc = descMap[activeId] ?: continue
        if (candidateId in activeDesc.conflictsWith && activeId !in order) {
          return VasdkResult.Failure(
            VasdkError.State("Cannot activate '$candidateId': conflicts with active capability '$activeId'"),
          )
        }
      }
    }

    val newlyActivated = mutableListOf<String>()
    for (stepId in order) {
      val entry = entries[stepId] ?: continue
      if (entry.state == VasdkCapabilityState.ACTIVE && entry.instance != null) continue
      val created = activateSingle(entry)
      if (created is VasdkResult.Failure) {
        for (rollbackId in newlyActivated.asReversed()) {
          entries[rollbackId]?.let { disposeSingle(it) }
        }
        return created
      }
      newlyActivated.add(stepId)
      if (!activationOrder.contains(stepId)) {
        activationOrder.add(stepId)
      }
    }

    val targetInstance = entries[id]?.instance
      ?: return VasdkResult.Failure(VasdkError.State("Capability '$id' produced null instance"))
    return VasdkResult.Success(targetInstance)
  }

  inline fun <reified T : Any> getOrActivate(id: String): VasdkResult<T> =
    activate(id).flatMap { instance ->
      if (instance is T) {
        VasdkResult.Success(instance)
      } else {
        VasdkResult.Failure(
          VasdkError.State("Capability '$id' instance is ${instance::class.java.simpleName}, expected ${T::class.java.simpleName}"),
        )
      }
    }

  fun disposeCapability(id: String): Boolean = synchronized(lock) {
    val entry = entries[id] ?: return false
    if (entry.instance == null && entry.state != VasdkCapabilityState.ACTIVE) return false
    disposeSingle(entry)
    activationOrder.remove(id)
    true
  }

  override fun dispose() {
    synchronized(lock) {
      for (id in activationOrder.asReversed().toList()) {
        entries[id]?.let { disposeSingle(it) }
      }
      activationOrder.clear()
    }
  }

  @Suppress("UNCHECKED_CAST")
  private fun <T : Any> activateSingle(entry: Entry<T>): VasdkResult<T> {
    val id = entry.contract.descriptor.id
    return VasdkDiagnostics.measure("capability.activate.$id") {
      val created = entry.contract.create()
      when (created) {
        is VasdkResult.Success -> {
          val inst = created.value
          runCatching { entry.contract.onActivate(inst) }
            .onFailure {
              runCatching { entry.contract.onDispose(inst) }
              entry.state = VasdkCapabilityState.FAILED
              return@measure VasdkResult.Failure(
                VasdkError.State("Capability '$id' activation hook failed: ${it.message}", cause = it),
              )
            }
          entry.instance = inst
          entry.state = VasdkCapabilityState.ACTIVE
          registry.register(VasdkCapability(id, true, "Active"))
          VasdkResult.Success(inst)
        }
        is VasdkResult.Failure -> {
          entry.state = VasdkCapabilityState.FAILED
          registry.register(VasdkCapability(id, false, "Failed: ${created.error.message}"))
          created
        }
      }
    }
  }

  private fun <T : Any> disposeSingle(entry: Entry<T>) {
    val inst = entry.instance
    if (inst != null) {
      runCatching { entry.contract.onDispose(inst) }
    }
    entry.instance = null
    entry.state = VasdkCapabilityState.DISPOSED
    registry.register(VasdkCapability(entry.contract.descriptor.id, false, "Disposed"))
  }
}
