package com.valdevra.vas.core

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Deterministic resource release contract across VASDK subsystems.
 */
fun interface VasdkDisposable : AutoCloseable {
  fun dispose()

  override fun close() = dispose()
}

/**
 * Thread-safe group of disposables that cleans up deterministically when disposed.
 */
class VasdkCompositeDisposable : VasdkDisposable {
  private val lock = Any()
  private val items = mutableListOf<VasdkDisposable>()
  private val disposed = AtomicBoolean(false)

  val isDisposed: Boolean get() = disposed.get()

  fun add(disposable: VasdkDisposable): Boolean {
    if (disposed.get()) {
      disposable.dispose()
      return false
    }
    synchronized(lock) {
      if (disposed.get()) {
        disposable.dispose()
        return false
      }
      items.add(disposable)
      return true
    }
  }

  fun remove(disposable: VasdkDisposable): Boolean = synchronized(lock) {
    items.remove(disposable)
  }

  fun size(): Int = synchronized(lock) { items.size }

  override fun dispose() {
    if (!disposed.compareAndSet(false, true)) return
    val snapshot = synchronized(lock) {
      val copy = items.toList()
      items.clear()
      copy
    }
    for (i in snapshot.indices.reversed()) {
      runCatching { snapshot[i].dispose() }
    }
  }
}
