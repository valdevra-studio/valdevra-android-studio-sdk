package com.valdevra.vas.ui

/**
 * Independent composition-local key/value store and keyed memoization cache for VASDK UI trees.
 */
class VasdkCompositionLocal<T>(
  private val defaultFactory: () -> T,
) {
  private val stack = ArrayDeque<T>()

  val current: T
    get() = stack.lastOrNull() ?: defaultFactory()

  fun <R> provide(value: T, block: () -> R): R {
    stack.addLast(value)
    return try {
      block()
    } finally {
      stack.removeLast()
    }
  }
}

data class VasdkProvidedValue<T>(
  val local: VasdkCompositionLocal<T>,
  val value: T,
) {
  internal fun <R> runWith(block: () -> R): R = local.provide(value, block)
}

infix fun <T> VasdkCompositionLocal<T>.provides(value: T): VasdkProvidedValue<T> =
  VasdkProvidedValue(this, value)

object VasdkLocalProvider {
  fun <R> provide(vararg values: VasdkProvidedValue<*>, block: () -> R): R {
    fun applyFrom(index: Int): R {
      if (index >= values.size) return block()
      return values[index].runWith { applyFrom(index + 1) }
    }
    return applyFrom(0)
  }
}

/**
 * Keyed node/value memoization store enabling stable component identity & skipping unchanged subtrees.
 */
class VasdkMemoStore {
  private data class Entry(val keys: List<Any?>, val value: Any?)
  private val entries = HashMap<String, Entry>()

  @Suppress("UNCHECKED_CAST")
  fun <T> remember(slotKey: String, vararg keys: Any?, factory: () -> T): T {
    val keyList = keys.toList()
    val existing = entries[slotKey]
    if (existing != null && existing.keys == keyList) {
      return existing.value as T
    }
    val created = factory()
    entries[slotKey] = Entry(keyList, created)
    return created
  }

  fun clear() {
    entries.clear()
  }

  fun size(): Int = entries.size
}
