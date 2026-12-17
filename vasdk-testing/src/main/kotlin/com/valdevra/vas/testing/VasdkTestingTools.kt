package com.valdevra.vas.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.valdevra.vas.concurrency.VasdkDispatcher
import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.ui.VasdkHostView
import com.valdevra.vas.ui.VasdkNode
import java.lang.ref.WeakReference
import java.util.ArrayDeque
import java.util.PriorityQueue

/**
 * Deterministic manual-pump dispatcher for testing VASDK asynchronous and delayed tasks without thread flakiness.
 */
class VasdkTestDispatcher(override val name: String = "vasdk-test-dispatcher") : VasdkDispatcher {
  private data class ScheduledItem(val runAtMs: Long, val seq: Long, val task: Runnable) : Comparable<ScheduledItem> {
    override fun compareTo(other: ScheduledItem): Int {
      val cmp = runAtMs.compareTo(other.runAtMs)
      return if (cmp != 0) cmp else seq.compareTo(other.seq)
    }
  }

  private val queue = ArrayDeque<Runnable>()
  private val delayed = PriorityQueue<ScheduledItem>()
  private var currentTimeMs = 0L
  private var seqGen = 0L

  @Synchronized
  override fun dispatch(task: Runnable) {
    queue.addLast(task)
  }

  @Synchronized
  override fun dispatchDelayed(delayMs: Long, task: Runnable): VasdkDisposable {
    if (delayMs <= 0L) {
      queue.addLast(task)
      return VasdkDisposable { synchronized(this) { queue.remove(task) } }
    }
    val item = ScheduledItem(currentTimeMs + delayMs, seqGen++, task)
    delayed.add(item)
    return VasdkDisposable { synchronized(this) { delayed.remove(item) } }
  }

  @Synchronized
  fun pendingCount(): Int = queue.size

  fun runCurrent(): Int {
    val snapshot = synchronized(this) {
      val list = queue.toList()
      queue.clear()
      list
    }
    snapshot.forEach { it.run() }
    return snapshot.size
  }

  fun advanceTimeBy(deltaMs: Long): Int {
    require(deltaMs >= 0L) { "Cannot rewind dispatcher time" }
    val targetTime = synchronized(this) {
      currentTimeMs += deltaMs
      currentTimeMs
    }
    var ran = 0
    while (true) {
      val due = synchronized(this) {
        val next = delayed.peek()
        if (next != null && next.runAtMs <= targetTime) delayed.poll() else null
      } ?: break
      due.task.run()
      ran++
    }
    return ran + runUntilIdle()
  }

  fun runUntilIdle(maxIterations: Int = 500): Int {
    var total = 0
    var loops = 0
    while (pendingCount() > 0 && loops < maxIterations) {
      total += runCurrent()
      loops++
    }
    return total
  }
}

/**
 * Controllable clock for deterministic timeout, TTL, and scheduler testing.
 */
class VasdkTestClock(initialEpochMs: Long = 1_700_000_000_000L) {
  @Volatile
  var nowMs: Long = initialEpochMs
    private set

  fun advanceByMs(deltaMs: Long): Long {
    require(deltaMs >= 0L) { "Cannot rewind test clock" }
    nowMs += deltaMs
    return nowMs
  }
}

/**
 * UI test driver for mounting, rendering, tapping, scrolling, and inspecting native VasdkHostView trees.
 */
class VasdkUiTestDriver(
  private val hostView: VasdkHostView,
  private val widthPx: Int = 480,
  private val heightPx: Int = 800,
) {
  fun layoutAndRender(): Bitmap {
    hostView.measure(
      View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.AT_MOST),
    )
    hostView.layout(0, 0, hostView.measuredWidth, hostView.measuredHeight)
    val bmp = Bitmap.createBitmap(
      hostView.measuredWidth.coerceAtLeast(1),
      hostView.measuredHeight.coerceAtLeast(1),
      Bitmap.Config.ARGB_8888,
    )
    hostView.draw(Canvas(bmp))
    return bmp
  }

  fun requireNode(tag: String): VasdkNode =
    hostView.findNodeByTag(tag) ?: throw AssertionError("No VasdkNode found with tag='$tag'\n${hostView.inspectTree()}")

  private fun dispatchMotion(ev: MotionEvent) {
    try {
      hostView.dispatchTouchEvent(ev)
    } finally {
      ev.recycle()
    }
  }

  fun tap(tag: String) {
    val node = requireNode(tag)
    val cx = (node.bounds.left + node.bounds.right) / 2f
    val cy = (node.bounds.top + node.bounds.bottom) / 2f
    dispatchMotion(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, cx, cy, 0))
    dispatchMotion(MotionEvent.obtain(0L, 12L, MotionEvent.ACTION_UP, cx, cy, 0))
  }

  fun doubleTap(tag: String) {
    val node = requireNode(tag)
    val cx = (node.bounds.left + node.bounds.right) / 2f
    val cy = (node.bounds.top + node.bounds.bottom) / 2f
    dispatchMotion(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, cx, cy, 0))
    dispatchMotion(MotionEvent.obtain(0L, 10L, MotionEvent.ACTION_UP, cx, cy, 0))
    dispatchMotion(MotionEvent.obtain(80L, 80L, MotionEvent.ACTION_DOWN, cx, cy, 0))
    dispatchMotion(MotionEvent.obtain(80L, 92L, MotionEvent.ACTION_UP, cx, cy, 0))
  }

  fun longTap(
    tag: String,
    holdMs: Long = android.view.ViewConfiguration.getLongPressTimeout().toLong() + 50L,
    advanceLooper: (Long) -> Unit = {},
  ) {
    val node = requireNode(tag)
    val cx = (node.bounds.left + node.bounds.right) / 2f
    val cy = (node.bounds.top + node.bounds.bottom) / 2f
    dispatchMotion(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, cx, cy, 0))
    advanceLooper(holdMs)
    dispatchMotion(MotionEvent.obtain(0L, holdMs, MotionEvent.ACTION_UP, cx, cy, 0))
  }

  fun drag(
    tag: String,
    startFractionX: Float = 0.1f,
    endFractionX: Float = 0.9f,
    steps: Int = 6,
  ) {
    val node = requireNode(tag)
    val stepCount = steps.coerceAtLeast(1)
    val y = (node.bounds.top + node.bounds.bottom) / 2f
    val startX = node.bounds.left + node.bounds.width * startFractionX.coerceIn(0f, 1f)
    val endX = node.bounds.left + node.bounds.width * endFractionX.coerceIn(0f, 1f)
    dispatchMotion(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, startX, y, 0))
    for (i in 1..stepCount) {
      val t = i.toFloat() / stepCount
      val x = startX + (endX - startX) * t
      dispatchMotion(MotionEvent.obtain(0L, i * 16L, MotionEvent.ACTION_MOVE, x, y, 0))
    }
    dispatchMotion(MotionEvent.obtain(0L, (stepCount + 1) * 16L, MotionEvent.ACTION_UP, endX, y, 0))
  }

  fun scroll(tag: String, deltaYPx: Int, steps: Int = 5) {
    if (deltaYPx == 0) return
    val node = requireNode(tag)
    val stepCount = steps.coerceAtLeast(1)
    val cx = (node.bounds.left + node.bounds.right) / 2f
    val startY = (node.bounds.top + node.bounds.bottom) / 2f
    val endY = startY - deltaYPx
    dispatchMotion(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, cx, startY, 0))
    for (i in 1..stepCount) {
      val t = i.toFloat() / stepCount
      val y = startY + (endY - startY) * t
      dispatchMotion(MotionEvent.obtain(0L, i * 16L, MotionEvent.ACTION_MOVE, cx, y, 0))
    }
    dispatchMotion(MotionEvent.obtain(0L, (stepCount + 1) * 16L, MotionEvent.ACTION_UP, cx, endY, 0))
  }

  fun typeText(tag: String, text: String, submit: Boolean = false) {
    tap(tag)
    val ic = hostView.onCreateInputConnection(android.view.inputmethod.EditorInfo())
      ?: throw AssertionError("Node with tag='$tag' did not open a VasdkTextEditable InputConnection")
    if (text.isNotEmpty()) {
      ic.commitText(text, 1)
    }
    if (submit) {
      ic.performEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
    }
  }

  fun sendKey(keyCode: Int) {
    hostView.onKeyDown(keyCode, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
  }
}

/**
 * WeakReference-based memory leak probe verifying disposables and views are garbage-collectable.
 */
object VasdkLeakTracker {
  fun isCollectedAfterGc(target: Any, attempts: Int = 6): Boolean {
    val ref = WeakReference(target)
    repeat(attempts) {
      if (ref.get() == null) return true
      Runtime.getRuntime().gc()
      Thread.sleep(20L)
    }
    return ref.get() == null
  }
}

data class VasdkBenchmarkResult(
  val name: String,
  val iterations: Int,
  val minMs: Double,
  val medianMs: Double,
  val p95Ms: Double,
  val meanMs: Double,
)

/**
 * Lightweight microbenchmark runner for performance budget regression checks.
 */
object VasdkBenchmark {
  fun measure(
    name: String,
    warmupIterations: Int = 5,
    iterations: Int = 25,
    block: () -> Unit,
  ): VasdkBenchmarkResult {
    repeat(warmupIterations) { block() }
    val samples = DoubleArray(iterations) {
      val start = System.nanoTime()
      block()
      (System.nanoTime() - start) / 1_000_000.0
    }.sorted()
    val p95Idx = ((iterations - 1) * 0.95).toInt().coerceIn(0, iterations - 1)
    return VasdkBenchmarkResult(
      name = name,
      iterations = iterations,
      minMs = samples.first(),
      medianMs = samples[iterations / 2],
      p95Ms = samples[p95Idx],
      meanMs = samples.average(),
    )
  }
}
