package com.valdevra.vas.runtime

import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkException
import com.valdevra.vas.core.VasdkVersion

data class VasdkModuleDescriptor(
  val id: String,
  val version: VasdkVersion = VasdkVersion.CURRENT,
  val dependencies: List<String> = emptyList(),
)

/**
 * Contract for modular VASDK subsystems initialized in topological dependency order.
 */
interface VasdkModule {
  val descriptor: VasdkModuleDescriptor
  fun onInitialize(runtime: VasdkRuntime)
  fun onShutdown(runtime: VasdkRuntime) {}
}

internal object VasdkModuleSorter {
  fun resolveOrder(modules: List<VasdkModule>): List<VasdkModule> {
    val byId = LinkedHashMap<String, VasdkModule>()
    for (module in modules) {
      val id = module.descriptor.id
      if (byId.containsKey(id)) {
        throw VasdkException(VasdkError.State("Duplicate VASDK module registered: '$id'"))
      }
      byId[id] = module
    }

    val state = HashMap<String, Int>() // 0 = unvisited, 1 = visiting, 2 = visited
    val ordered = ArrayList<VasdkModule>(modules.size)

    fun visit(id: String) {
      when (state[id] ?: 0) {
        1 -> throw VasdkException(VasdkError.State("Circular module dependency detected involving '$id'"))
        2 -> return
      }
      val module = byId[id]
        ?: throw VasdkException(VasdkError.State("Missing required VASDK module dependency: '$id'"))
      state[id] = 1
      for (dep in module.descriptor.dependencies) {
        visit(dep)
      }
      state[id] = 2
      ordered.add(module)
    }

    for (id in byId.keys) {
      visit(id)
    }
    return ordered
  }
}
