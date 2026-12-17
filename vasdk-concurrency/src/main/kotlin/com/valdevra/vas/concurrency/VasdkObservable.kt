package com.valdevra.vas.concurrency

import com.valdevra.vas.core.VasdkCompositeDisposable
import com.valdevra.vas.core.VasdkDisposable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

/**
 * Read-only reactive state container owned by VASDK.
 * Thread-safe, lightweight, zero reflection, zero external reactive runtime dependency.
 */
interface VasdkObservable<out T> {
  val value: T
  fun observe(notifyImmediately: Boolean = true, observer: (T) -> Unit): VasdkDisposable
}

/**
 * Derived observable that owns upstream subscriptions and releases them via [dispose].
 */
interface VasdkDisposableObservable<out T> : VasdkObservable<T>, VasdkDisposable

/**
 * Mutable reactive state holder with atomic updates, ordered initial emission, and equality-guarded emission.
 */
class VasdkMutableState<T>(
  initialValue: T,
  private val distinctUntilChanged: Boolean = true,
) : VasdkObservable<T> {

  private val state = AtomicReference(initialValue)
  private val observers = CopyOnWriteArrayList<(T) -> Unit>()
  private val writeLock = Any()

  override val value: T
    get() = state.get()

  fun set(newValue: T) {
    val snapshotObservers = commitAndSnapshot(newValue)
    snapshotObservers?.let { notifySnapshot(it, newValue) }
  }

  internal fun commitAndSnapshot(newValue: T): List<(T) -> Unit>? = synchronized(writeLock) {
    val prev = state.get()
    val changed = !distinctUntilChanged || prev != newValue
    if (changed) {
      state.set(newValue)
      observers.toList()
    } else {
      null
    }
  }

  fun update(transform: (T) -> T): T {
    val next: T
    val snapshotObservers: List<(T) -> Unit>?
    synchronized(writeLock) {
      val prev = state.get()
      next = transform(prev)
      val changed = !distinctUntilChanged || prev != next
      if (changed) {
        state.set(next)
        snapshotObservers = observers.toList()
      } else {
        snapshotObservers = null
      }
    }
    snapshotObservers?.let { notifySnapshot(it, next) }
    return next
  }

  override fun observe(notifyImmediately: Boolean, observer: (T) -> Unit): VasdkDisposable {
    val initial: T
    synchronized(writeLock) {
      observers.add(observer)
      initial = state.get()
    }
    if (notifyImmediately) {
      observer(initial)
    }
    return VasdkDisposable { observers.remove(observer) }
  }

  fun observerCount(): Int = observers.size

  internal fun notifySnapshot(snapshot: List<(T) -> Unit>, newValue: T) {
    for (observer in snapshot) {
      observer(newValue)
    }
  }
}

private class VasdkDerivedState<T>(
  private val backing: VasdkMutableState<T>,
  private val upstream: VasdkCompositeDisposable,
) : VasdkDisposableObservable<T> {
  override val value: T get() = backing.value

  override fun observe(notifyImmediately: Boolean, observer: (T) -> Unit): VasdkDisposable =
    backing.observe(notifyImmediately, observer)

  override fun dispose() {
    upstream.dispose()
  }
}

fun <T, R> VasdkObservable<T>.map(transform: (T) -> R): VasdkDisposableObservable<R> {
  val derived = VasdkMutableState(transform(value))
  val disposables = VasdkCompositeDisposable()
  disposables.add(
    observe(notifyImmediately = false) { next ->
      derived.set(transform(next))
    },
  )
  return VasdkDerivedState(derived, disposables)
}

fun <A, B, R> VasdkObservable<A>.combineWith(
  other: VasdkObservable<B>,
  combiner: (A, B) -> R,
): VasdkDisposableObservable<R> {
  val derived = VasdkMutableState(combiner(this.value, other.value))
  val disposables = VasdkCompositeDisposable()
  disposables.add(this.observe(notifyImmediately = false) { a -> derived.set(combiner(a, other.value)) })
  disposables.add(other.observe(notifyImmediately = false) { b -> derived.set(combiner(this.value, b)) })
  return VasdkDerivedState(derived, disposables)
}
