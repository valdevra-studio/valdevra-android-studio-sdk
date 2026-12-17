package com.valdevra.vas.concurrency

import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VasdkConcurrencyTest {

  @Test
  fun `observable emits distinct values and supports map and combine`() {
    val a = VasdkMutableState(2)
    val b = VasdkMutableState(3)
    val sum = a.combineWith(b) { x, y -> x + y }
    val doubled = sum.map { it * 2 }

    assertEquals(10, doubled.value)
    a.set(5)
    assertEquals(16, doubled.value)

    var notifications = 0
    val sub = doubled.observe(notifyImmediately = false) { notifications++ }
    a.set(6)
    assertEquals(1, notifications)

    sub.dispose()
    doubled.dispose()
    sum.dispose()
    a.set(7)
    b.set(4)
    assertEquals(1, notifications)
  }

  @Test
  fun `parent task token cancels child tokens`() {
    val parent = VasdkTaskToken()
    val child = parent.createChild()
    var childCancelledCallback = false
    child.onCancel { childCancelledCallback = true }

    parent.cancel()
    assertTrue(child.isCancelled)
    assertTrue(childCancelledCallback)
  }

  @Test
  fun `task scheduler retries until success`() {
    var attempts = 0
    val res = VasdkTaskScheduler.executeWithRetry(maxAttempts = 3, initialDelayMs = 1L) { attempt ->
      attempts = attempt
      if (attempt < 3) VasdkResult.Failure(VasdkError.Io("transient")) else VasdkResult.Success("ok")
    }
    assertEquals("ok", res.getOrNull())
    assertEquals(3, attempts)
  }

  @Test
  fun `work scheduler executes unique work and honors constraints`() {
    val scheduler = VasdkWorkScheduler()
    val latch = java.util.concurrent.CountDownLatch(1)
    try {
      scheduler.enqueue(
        VasdkWorkRequest(
          id = "sync_job",
          constraints = listOf(VasdkWorkConstraint("online") { true }),
        ) {
          latch.countDown()
          VasdkResult.Success(Unit)
        },
        policy = VasdkWorkPolicy.KEEP,
      )
      assertTrue(latch.await(2, java.util.concurrent.TimeUnit.SECONDS))
      Thread.sleep(50L)
      assertEquals(VasdkWorkStatus.SUCCEEDED, scheduler.statusOf("sync_job"))
    } finally {
      scheduler.dispose()
    }
  }

  @Test
  fun `work scheduler defers one-shot work until constraint becomes satisfied`() {
    val scheduler = VasdkWorkScheduler()
    val gate = java.util.concurrent.atomic.AtomicInteger(0)
    val latch = java.util.concurrent.CountDownLatch(1)
    try {
      scheduler.enqueue(
        VasdkWorkRequest(
          id = "deferred_job",
          maxRetries = 4,
          constraints = listOf(VasdkWorkConstraint("ready") { gate.incrementAndGet() >= 2 }),
        ) {
          latch.countDown()
          VasdkResult.Success(Unit)
        },
      )
      assertTrue(latch.await(2, java.util.concurrent.TimeUnit.SECONDS))
      Thread.sleep(50L)
      assertEquals(VasdkWorkStatus.SUCCEEDED, scheduler.statusOf("deferred_job"))
    } finally {
      scheduler.dispose()
    }
  }

  @Test
  fun `channel and stream operators filter, distinct, debounce, throttle, and zip accurately`() {
    val channel = VasdkChannel<String>(capacity = 2)
    assertTrue(channel.trySend("one"))
    assertTrue(channel.trySend("two"))
    assertTrue(!channel.trySend("overflow"))
    assertEquals("one", channel.tryReceive())
    assertEquals("two", channel.tryReceive())
    channel.close()

    val src = VasdkMutableState(1)
    val distinct = src.distinctUntilChanged { a, b -> (a / 10) == (b / 10) }
    val distinctValues = mutableListOf<Int>()
    distinct.observe { distinctValues.add(it) }
    src.set(2)
    src.set(15)
    assertEquals(listOf(1, 15), distinctValues)
    distinct.dispose()

    var fakeClock = 1000L
    val throttled = src.throttleFirst(windowMs = 100L, clockMs = { fakeClock })
    val throttledValues = mutableListOf<Int>()
    throttled.observe(notifyImmediately = false) { throttledValues.add(it) }
    src.set(20)
    fakeClock = 1050L
    src.set(21)
    fakeClock = 1120L
    src.set(22)
    assertEquals(listOf(20, 22), throttledValues)
    throttled.dispose()

    val debouncedSrc = VasdkMutableState("a")
    val debounced = debouncedSrc.debounce(40L)
    debouncedSrc.set("b")
    debouncedSrc.set("c")
    Thread.sleep(90L)
    assertEquals("c", debounced.value)
    debounced.dispose()

    val left = VasdkMutableState("L0")
    val right = VasdkMutableState(0)
    val zipped = left.zipWith(right) { l, r -> "$l:$r" }
    left.set("L1")
    right.set(1)
    assertEquals("L1:1", zipped.value)
    zipped.dispose()
  }

  @Test
  fun `scan, buffer, and VasdkStore reducer support middleware and transactions`() {
    val events = VasdkMutableState(0)
    val runningSum = events.scan(0) { acc, x -> acc + x }
    val pairs = events.buffer(2)

    events.set(3)
    events.set(4)
    assertEquals(7, runningSum.value)
    assertEquals(listOf(3, 4), pairs.value)
    runningSum.dispose()
    pairs.dispose()

    val store = VasdkStore<Int, Int>(0) { s, a -> s + a }
    val seen = mutableListOf<Int>()
    store.addMiddleware { _, action, next ->
      seen.add(action)
      next(action * 2)
    }
    assertEquals(10, store.dispatch(5))
    assertEquals(listOf(5), seen)

    assertEquals(16, store.transaction(listOf(1, 2, 3)))
    assertEquals(16, store.currentState)
    store.dispose()
  }

  @Test
  fun `store handles reentrant observer dispatch without deadlock and completed tasks detach from parent token`() {
    val store = VasdkStore<Int, Int>(0) { s, a -> s + a }
    val observed = mutableListOf<Int>()
    val sub = store.state.observe(notifyImmediately = false) { value ->
      observed.add(value)
      if (value == 1) {
        store.dispatch(2)
      }
    }
    store.dispatch(1)
    assertEquals(3, store.currentState)
    assertTrue(observed.containsAll(listOf(1, 3)))
    sub.dispose()
    store.dispose()

    val parent = VasdkTaskToken()
    var cancelFiredOnCompleted = false
    val child = parent.createChild()
    val task = VasdkTask<String>(child)
    child.onCancel { cancelFiredOnCompleted = true }
    task.complete(VasdkResult.Success("done"))
    parent.cancel()
    assertTrue(!cancelFiredOnCompleted)
  }
}

