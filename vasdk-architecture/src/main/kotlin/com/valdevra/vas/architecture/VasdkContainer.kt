package com.valdevra.vas.architecture

import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkException
import java.util.concurrent.ConcurrentHashMap

enum class VasdkBindingScope { SINGLETON, FACTORY, SCOPED }

data class VasdkBindingInfo(
  val key: String,
  val scope: VasdkBindingScope,
)

/**
 * Lightweight, reflection-free dependency injection container with cycle detection and scoped child containers.
 */
class VasdkContainer(private val parent: VasdkContainer? = null) : VasdkDisposable {
  private class Binding<T : Any>(
    val scope: VasdkBindingScope,
    val provider: VasdkContainer.() -> T,
  )

  private val bindings = ConcurrentHashMap<Class<*>, Binding<*>>()
  private val singletons = ConcurrentHashMap<Class<*>, Any>()
  private val resolutionStack = ThreadLocal<MutableSet<Class<*>>>()

  fun <T : Any> singleton(type: Class<T>, provider: VasdkContainer.() -> T) {
    bindings[type] = Binding(VasdkBindingScope.SINGLETON, provider)
    singletons.remove(type)
  }

  fun <T : Any> factory(type: Class<T>, provider: VasdkContainer.() -> T) {
    bindings[type] = Binding(VasdkBindingScope.FACTORY, provider)
  }

  fun <T : Any> scoped(type: Class<T>, provider: VasdkContainer.() -> T) {
    bindings[type] = Binding(VasdkBindingScope.SCOPED, provider)
    singletons.remove(type)
  }

  inline fun <reified T : Any> singleton(noinline provider: VasdkContainer.() -> T) =
    singleton(T::class.java, provider)

  inline fun <reified T : Any> factory(noinline provider: VasdkContainer.() -> T) =
    factory(T::class.java, provider)

  inline fun <reified T : Any> scoped(noinline provider: VasdkContainer.() -> T) =
    scoped(T::class.java, provider)

  fun <T : Any> resolve(type: Class<T>): T {
    val stack = resolutionStack.get() ?: LinkedHashSet<Class<*>>().also { resolutionStack.set(it) }
    if (!stack.add(type)) {
      throw VasdkException(VasdkError.State("Circular DI dependency detected resolving ${type.name}"))
    }
    try {
      @Suppress("UNCHECKED_CAST")
      val binding = bindings[type] as? Binding<T>
      if (binding != null) {
        return when (binding.scope) {
          VasdkBindingScope.SINGLETON, VasdkBindingScope.SCOPED -> {
            @Suppress("UNCHECKED_CAST")
            val cached = singletons[type] as? T
            if (cached != null) {
              cached
            } else {
              val created = binding.provider(this)
              val raced = singletons.putIfAbsent(type, created)
              @Suppress("UNCHECKED_CAST")
              (raced as? T) ?: created
            }
          }
          VasdkBindingScope.FACTORY -> binding.provider(this)
        }
      }
      if (parent != null) {
        return parent.resolve(type)
      }
      throw VasdkException(VasdkError.State("No DI binding registered for ${type.name}"))
    } finally {
      stack.remove(type)
      if (stack.isEmpty()) {
        resolutionStack.remove()
      }
    }
  }

  inline fun <reified T : Any> resolve(): T = resolve(T::class.java)

  fun contains(type: Class<*>): Boolean = bindings.containsKey(type) || (parent?.contains(type) == true)

  inline fun <reified T : Any> contains(): Boolean = contains(T::class.java)

  fun unregister(type: Class<*>): Boolean {
    singletons.remove(type)
    return bindings.remove(type) != null
  }

  fun createScope(): VasdkContainer = VasdkContainer(parent = this)

  fun registeredBindings(): List<VasdkBindingInfo> =
    bindings.entries.map { VasdkBindingInfo(it.key.simpleName, it.value.scope) }.sortedBy { it.key }

  override fun dispose() {
    for (instance in singletons.values) {
      if (instance is AutoCloseable) {
        runCatching { instance.close() }
      }
    }
    singletons.clear()
    bindings.clear()
  }
}
