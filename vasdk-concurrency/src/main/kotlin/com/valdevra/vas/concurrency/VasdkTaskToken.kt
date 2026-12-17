package com.valdevra.vas.concurrency

import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Structured cancellation token supporting parent-child hierarchical cancellation.
 */
class VasdkTaskToken(private val parent: VasdkTaskToken? = null) : VasdkDisposable {
  private val cancelled = AtomicBoolean(false)
  private val children = CopyOnWriteArrayList<VasdkTaskToken>()
  private val listeners = CopyOnWriteArrayList<() -> Unit>()
  private var parentBinding: VasdkDisposable? = null

  init {
    if (parent != null) {
      if (parent.isCancelled) {
        cancelled.set(true)
      } else {
        parent.children.add(this)
        parentBinding = parent.onCancel { cancel() }
      }
    }
  }

  val isCancelled: Boolean get() = cancelled.get()

  fun createChild(): VasdkTaskToken = VasdkTaskToken(this)

  fun onCancel(listener: () -> Unit): VasdkDisposable {
    if (cancelled.get()) {
      listener()
      return VasdkDisposable { }
    }
    listeners.add(listener)
    if (cancelled.get() && listeners.remove(listener)) {
      listener()
    }
    return VasdkDisposable { listeners.remove(listener) }
  }

  fun throwIfCancelled() {
    if (isCancelled) {
      throw VasdkError.Cancelled().toException()
    }
  }

  fun cancel() {
    if (!cancelled.compareAndSet(false, true)) return
    parentBinding?.dispose()
    parent?.children?.remove(this)
    for (child in children) {
      child.cancel()
    }
    children.clear()
    for (listener in listeners) {
      runCatching { listener() }
    }
    listeners.clear()
  }

  internal fun detachFromParent() {
    parentBinding?.dispose()
    parentBinding = null
    parent?.children?.remove(this)
  }

  override fun dispose() = cancel()
}

/**
 * Lightweight asynchronous task handle with cancellation, completion callback, and blocking await.
 */
class VasdkTask<T>(val token: VasdkTaskToken = VasdkTaskToken()) : VasdkDisposable {
  private val latch = CountDownLatch(1)
  private val outcome = AtomicReference<VasdkResult<T>?>(null)
  private val callbacks = CopyOnWriteArrayList<(VasdkResult<T>) -> Unit>()

  init {
    token.onCancel {
      complete(VasdkResult.Failure(VasdkError.Cancelled()))
    }
  }

  val isDone: Boolean get() = outcome.get() != null

  fun complete(result: VasdkResult<T>) {
    if (!outcome.compareAndSet(null, result)) return
    token.detachFromParent()
    latch.countDown()
    for (callback in callbacks) {
      runCatching { callback(result) }
    }
    callbacks.clear()
  }

  fun onComplete(dispatcher: VasdkDispatcher = VasdkImmediateDispatcher, callback: (VasdkResult<T>) -> Unit): VasdkDisposable {
    val existing = outcome.get()
    if (existing != null) {
      dispatcher.dispatch { callback(existing) }
      return VasdkDisposable { }
    }
    val wrapped: (VasdkResult<T>) -> Unit = { res -> dispatcher.dispatch { callback(res) } }
    callbacks.add(wrapped)
    val afterAdd = outcome.get()
    if (afterAdd != null && callbacks.remove(wrapped)) {
      dispatcher.dispatch { callback(afterAdd) }
    }
    return VasdkDisposable { callbacks.remove(wrapped) }
  }

  fun await(timeoutMs: Long = 30_000L): VasdkResult<T> {
    val existing = outcome.get()
    if (existing != null) return existing
    val completed = latch.await(timeoutMs, TimeUnit.MILLISECONDS)
    return outcome.get() ?: if (completed) {
      VasdkResult.Failure(VasdkError.Unexpected("Task completed without outcome"))
    } else {
      VasdkResult.Failure(VasdkError.Io("Timed out awaiting task after ${timeoutMs}ms"))
    }
  }

  override fun dispose() = token.cancel()
}
