package com.valdevra.vas.concurrency

import com.valdevra.vas.core.VasdkCompositeDisposable
import com.valdevra.vas.core.VasdkDisposable
import java.util.ArrayDeque
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Bounded, thread-safe FIFO channel for producer-consumer async pipelines without external runtime deps.
 */
class VasdkChannel<T>(
  val capacity: Int = 64,
) {
  init {
    require(capacity > 0) { "Channel capacity must be > 0" }
  }

  private val lock = ReentrantLock()
  private val notEmpty = lock.newCondition()
  private val notFull = lock.newCondition()
  private val buffer = ArrayDeque<T>(capacity.coerceAtMost(256))
  private var closed = false

  fun isClosed(): Boolean = lock.withLock { closed }

  fun size(): Int = lock.withLock { buffer.size }

  fun trySend(value: T): Boolean = lock.withLock {
    if (closed || buffer.size >= capacity) return false
    buffer.addLast(value)
    notEmpty.signal()
    true
  }

  fun sendBlocking(value: T, timeoutMs: Long = Long.MAX_VALUE): Boolean = lock.withLock {
    val deadlineNs = if (timeoutMs == Long.MAX_VALUE) Long.MAX_VALUE else System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    while (buffer.size >= capacity && !closed) {
      if (timeoutMs == Long.MAX_VALUE) {
        notFull.await()
      } else {
        val rem = deadlineNs - System.nanoTime()
        if (rem <= 0L) return false
        notFull.awaitNanos(rem)
      }
    }
    if (closed) return false
    buffer.addLast(value)
    notEmpty.signal()
    true
  }

  fun tryReceive(): T? = lock.withLock {
    if (buffer.isEmpty()) return null
    val item = buffer.removeFirst()
    notFull.signal()
    item
  }

  fun receiveBlocking(timeoutMs: Long = Long.MAX_VALUE): T? = lock.withLock {
    val deadlineNs = if (timeoutMs == Long.MAX_VALUE) Long.MAX_VALUE else System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    while (buffer.isEmpty() && !closed) {
      if (timeoutMs == Long.MAX_VALUE) {
        notEmpty.await()
      } else {
        val rem = deadlineNs - System.nanoTime()
        if (rem <= 0L) return null
        notEmpty.awaitNanos(rem)
      }
    }
    if (buffer.isEmpty()) return null
    val item = buffer.removeFirst()
    notFull.signal()
    item
  }

  fun close() = lock.withLock {
    closed = true
    notEmpty.signalAll()
    notFull.signalAll()
  }

  fun consumeEach(
    dispatcher: VasdkDispatcher = VasdkDispatchers.io,
    consumer: (T) -> Unit,
  ): VasdkDisposable {
    val active = AtomicBoolean(true)
    dispatcher.dispatch {
      while (active.get()) {
        val item = receiveBlocking(timeoutMs = 150L)
        if (item != null) {
          consumer(item)
        } else if (isClosed() && size() == 0) {
          break
        }
      }
    }
    return VasdkDisposable { active.set(false) }
  }
}

private class VasdkOperatorObservable<T>(
  private val backing: VasdkMutableState<T>,
  private val cleanup: VasdkDisposable,
) : VasdkDisposableObservable<T> {
  override val value: T get() = backing.value

  override fun observe(notifyImmediately: Boolean, observer: (T) -> Unit): VasdkDisposable =
    backing.observe(notifyImmediately, observer)

  override fun dispose() {
    cleanup.dispose()
  }
}

private object VasdkDebounceSchedulerHolder {
  val executor: ScheduledExecutorService by lazy {
    Executors.newSingleThreadScheduledExecutor { r ->
      Thread(r, "vasdk-debounce").apply { isDaemon = true }
    }
  }
}

fun <T> VasdkObservable<T>.distinctUntilChanged(
  areEquivalent: (T, T) -> Boolean = { a, b -> a == b },
): VasdkDisposableObservable<T> {
  val derived = VasdkMutableState(value, distinctUntilChanged = false)
  val lastEmitted = AtomicReference(value)
  val sub = observe(notifyImmediately = false) { next ->
    val prev = lastEmitted.get()
    if (!areEquivalent(prev, next)) {
      lastEmitted.set(next)
      derived.set(next)
    }
  }
  return VasdkOperatorObservable(derived, sub)
}

fun <T> VasdkObservable<T>.filter(
  initialValue: T = value,
  predicate: (T) -> Boolean,
): VasdkDisposableObservable<T> {
  val derived = VasdkMutableState(initialValue)
  val sub = observe(notifyImmediately = false) { next ->
    if (predicate(next)) {
      derived.set(next)
    }
  }
  return VasdkOperatorObservable(derived, sub)
}

fun <T> VasdkObservable<T>.debounce(
  timeoutMs: Long,
  scheduler: ScheduledExecutorService = VasdkDebounceSchedulerHolder.executor,
): VasdkDisposableObservable<T> {
  require(timeoutMs >= 0L) { "debounce timeoutMs must be >= 0" }
  val derived = VasdkMutableState(value)
  val pending = AtomicReference<ScheduledFuture<*>?>(null)
  val lock = Any()

  val sub = observe(notifyImmediately = false) { next ->
    if (timeoutMs == 0L) {
      derived.set(next)
    } else {
      synchronized(lock) {
        pending.getAndSet(
          scheduler.schedule({ derived.set(next) }, timeoutMs, TimeUnit.MILLISECONDS),
        )?.cancel(false)
      }
    }
  }
  val cleanup = VasdkDisposable {
    sub.dispose()
    synchronized(lock) {
      pending.getAndSet(null)?.cancel(false)
    }
  }
  return VasdkOperatorObservable(derived, cleanup)
}

fun <T> VasdkObservable<T>.throttleFirst(
  windowMs: Long,
  clockMs: () -> Long = System::currentTimeMillis,
): VasdkDisposableObservable<T> {
  require(windowMs >= 0L) { "throttleFirst windowMs must be >= 0" }
  val derived = VasdkMutableState(value)
  val lastEmitMs = AtomicLong(Long.MIN_VALUE / 2)
  val sub = observe(notifyImmediately = false) { next ->
    val now = clockMs()
    val prev = lastEmitMs.get()
    if (now - prev >= windowMs && lastEmitMs.compareAndSet(prev, now)) {
      derived.set(next)
    }
  }
  return VasdkOperatorObservable(derived, sub)
}

fun <A, B, R> VasdkObservable<A>.zipWith(
  other: VasdkObservable<B>,
  zipper: (A, B) -> R,
): VasdkDisposableObservable<R> {
  val derived = VasdkMutableState(zipper(this.value, other.value), distinctUntilChanged = false)
  val queueA = ArrayDeque<A>()
  val queueB = ArrayDeque<B>()
  val lock = Any()
  val disposables = VasdkCompositeDisposable()

  fun drainIfReady() {
    val pair: Pair<A, B>? = synchronized(lock) {
      if (queueA.isNotEmpty() && queueB.isNotEmpty()) {
        queueA.removeFirst() to queueB.removeFirst()
      } else {
        null
      }
    }
    if (pair != null) {
      derived.set(zipper(pair.first, pair.second))
    }
  }

  disposables.add(
    this.observe(notifyImmediately = false) { a ->
      synchronized(lock) { queueA.addLast(a) }
      drainIfReady()
    },
  )
  disposables.add(
    other.observe(notifyImmediately = false) { b ->
      synchronized(lock) { queueB.addLast(b) }
      drainIfReady()
    },
  )
  return VasdkOperatorObservable(derived, disposables)
}

fun <T, R> VasdkObservable<T>.scan(
  initial: R,
  includeInitialEmission: Boolean = false,
  accumulator: (acc: R, value: T) -> R,
): VasdkDisposableObservable<R> {
  var acc = if (includeInitialEmission) accumulator(initial, value) else initial
  val derived = VasdkMutableState(acc, distinctUntilChanged = false)
  val lock = Any()
  val sub = observe(notifyImmediately = false) { next ->
    val nextAcc = synchronized(lock) {
      acc = accumulator(acc, next)
      acc
    }
    derived.set(nextAcc)
  }
  return VasdkOperatorObservable(derived, sub)
}

fun <T> VasdkObservable<T>.buffer(count: Int): VasdkDisposableObservable<List<T>> {
  require(count > 0) { "buffer count must be > 0" }
  val derived = VasdkMutableState<List<T>>(emptyList(), distinctUntilChanged = false)
  val batch = ArrayList<T>(count)
  val lock = Any()
  val sub = observe(notifyImmediately = false) { next ->
    val ready: List<T>? = synchronized(lock) {
      batch.add(next)
      if (batch.size >= count) {
        val snapshot = batch.toList()
        batch.clear()
        snapshot
      } else {
        null
      }
    }
    if (ready != null) {
      derived.set(ready)
    }
  }
  return VasdkOperatorObservable(derived, sub)
}

fun interface VasdkStoreMiddleware<S, A> {
  fun onDispatch(currentState: S, action: A, next: (A) -> S): S
}

/**
 * Unidirectional reducer-driven state container supporting atomic transactions and middleware.
 */
class VasdkStore<S, A>(
  initialState: S,
  private val reducer: (state: S, action: A) -> S,
) : VasdkDisposable {
  private val stateInternal = VasdkMutableState(initialState)
  private val middlewares = mutableListOf<VasdkStoreMiddleware<S, A>>()
  private val lock = Any()
  private var disposed = false

  val state: VasdkObservable<S> get() = stateInternal
  val currentState: S get() = stateInternal.value

  fun addMiddleware(middleware: VasdkStoreMiddleware<S, A>): VasdkDisposable {
    synchronized(lock) { middlewares.add(middleware) }
    return VasdkDisposable {
      synchronized(lock) { middlewares.remove(middleware) }
    }
  }

  fun dispatch(action: A): S {
    val (updated, snapshot) = synchronized(lock) {
      check(!disposed) { "VasdkStore is already disposed" }
      val chain: (A) -> S = middlewares.foldRight({ act: A -> reducer(stateInternal.value, act) }) { mw, next ->
        { act -> mw.onDispatch(stateInternal.value, act, next) }
      }
      val nextState = chain(action)
      nextState to stateInternal.commitAndSnapshot(nextState)
    }
    snapshot?.let { stateInternal.notifySnapshot(it, updated) }
    return updated
  }

  fun transaction(actions: List<A>): S {
    val (updated, snapshot) = synchronized(lock) {
      check(!disposed) { "VasdkStore is already disposed" }
      var working = stateInternal.value
      for (action in actions) {
        working = reducer(working, action)
      }
      working to stateInternal.commitAndSnapshot(working)
    }
    snapshot?.let { stateInternal.notifySnapshot(it, updated) }
    return updated
  }

  override fun dispose() {
    synchronized(lock) {
      disposed = true
      middlewares.clear()
    }
  }
}

