package com.valdevra.vas.core

/**
 * Lifecycle state of an Adaptive Capability Architecture (ACA) unit.
 */
enum class VasdkCapabilityState {
  REGISTERED,
  INACTIVE,
  ACTIVE,
  DISPOSED,
  FAILED,
  UNAVAILABLE,
}

/**
 * Resource footprint classification for adaptive capability scheduling and budget enforcement.
 */
enum class VasdkResourceTier {
  MINIMAL,
  LOW,
  MEDIUM,
  HIGH,
}

/**
 * Versioned capability contract metadata with dependencies, conflicts, and minimum Android API level.
 */
data class VasdkCapabilityDescriptor(
  val id: String,
  val version: VasdkVersion = VasdkVersion.CURRENT,
  val requiredDependencies: List<String> = emptyList(),
  val optionalDependencies: List<String> = emptyList(),
  val conflictsWith: List<String> = emptyList(),
  val minApiLevel: Int = 24,
  val resourceTier: VasdkResourceTier = VasdkResourceTier.LOW,
  val lazyActivation: Boolean = true,
)

/**
 * Lazy-instantiated capability contract owned by VASDK ACA.
 */
interface VasdkCapabilityContract<T : Any> {
  val descriptor: VasdkCapabilityDescriptor

  fun isSupported(apiLevel: Int): Boolean = apiLevel >= descriptor.minApiLevel

  fun create(): VasdkResult<T>

  fun onActivate(instance: T) {}

  fun onDispose(instance: T) {}
}

/**
 * Deterministic dependency, conflict, and compatibility resolver for VASDK capabilities.
 */
object VasdkCapabilityGraphResolver {

  fun resolveActivationOrder(
    targetIds: Collection<String>,
    descriptors: Map<String, VasdkCapabilityDescriptor>,
    apiLevel: Int,
  ): VasdkResult<List<String>> {
    val ordered = ArrayList<String>()
    val visitState = HashMap<String, Int>() // 0 = unvisited, 1 = visiting, 2 = visited

    fun visit(id: String, required: Boolean): VasdkError? {
      val desc = descriptors[id]
      if (desc == null) {
        return if (required) {
          VasdkError.State("Missing required capability '$id'")
        } else {
          null
        }
      }
      if (apiLevel < desc.minApiLevel) {
        return if (required) {
          VasdkError.Platform("Capability '$id' requires API ${desc.minApiLevel} (device API $apiLevel)")
        } else {
          null
        }
      }
      when (visitState[id] ?: 0) {
        1 -> return VasdkError.State("Circular capability dependency detected involving '$id'")
        2 -> return null
      }
      visitState[id] = 1
      for (dep in desc.requiredDependencies) {
        val err = visit(dep, required = true)
        if (err != null) return err
      }
      for (opt in desc.optionalDependencies) {
        visit(opt, required = false)
      }
      visitState[id] = 2
      if (!ordered.contains(id)) {
        ordered.add(id)
      }
      return null
    }

    for (target in targetIds) {
      val err = visit(target, required = true)
      if (err != null) return VasdkResult.Failure(err)
    }

    val plannedSet = ordered.toSet()
    for (id in ordered) {
      val desc = descriptors[id] ?: continue
      for (conflict in desc.conflictsWith) {
        if (conflict != id && conflict in plannedSet) {
          return VasdkResult.Failure(
            VasdkError.State("Capability conflict between '$id' and '$conflict'"),
          )
        }
      }
    }

    return VasdkResult.Success(ordered)
  }
}
