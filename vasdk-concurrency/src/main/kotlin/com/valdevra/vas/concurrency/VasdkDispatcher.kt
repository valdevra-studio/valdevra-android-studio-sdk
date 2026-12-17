package com.valdevra.vas.concurrency

import com.valdevra.vas.core.VasdkDisposable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Execution dispatcher contract owned by VASDK.
 */
interface VasdkDispatcher {
  val name: String
  fun dispatch(task: Runnable)
  fun dispatchDelayed(delayMs: Long, task: Runnable): VasdkDisposable
  fun isCurrentThreadDispatchThread(): Boolean = false
}

class VasdkExecutorDispatcher(
  override val name: String,
  private val executor: ExecutorService,
  private val scheduler: ScheduledExecutorService = defaultScheduler,
) : VasdkDispatcher {

  override fun dispatch(task: Runnable) {
    executor.execute(task)
  }

  override fun dispatchDelayed(delayMs: Long, task: Runnable): VasdkDisposable {
    if (delayMs <= 0L) {
      dispatch(task)
      return VasdkDisposable { }
    }
    val future = scheduler.schedule({ executor.execute(task) }, delayMs, TimeUnit.MILLISECONDS)
    return VasdkDisposable { future.cancel(false) }
  }

  companion object {
    private val threadCounter = AtomicInteger(1)
    private val defaultScheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
      Thread(runnable, "vasdk-timer").apply { isDaemon = true }
    }

    fun namedFixed(name: String, threads: Int): VasdkExecutorDispatcher {
      val pool = Executors.newFixedThreadPool(threads) { runnable ->
        Thread(runnable, "$name-${threadCounter.getAndIncrement()}").apply { isDaemon = true }
      }
      return VasdkExecutorDispatcher(name, pool)
    }

    fun namedCached(name: String): VasdkExecutorDispatcher {
      val pool = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "$name-${threadCounter.getAndIncrement()}").apply { isDaemon = true }
      }
      return VasdkExecutorDispatcher(name, pool)
    }
  }
}

object VasdkImmediateDispatcher : VasdkDispatcher {
  override val name: String = "Immediate"
  override fun dispatch(task: Runnable) = task.run()
  override fun dispatchDelayed(delayMs: Long, task: Runnable): VasdkDisposable {
    task.run()
    return VasdkDisposable { }
  }
  override fun isCurrentThreadDispatchThread(): Boolean = true
}

/**
 * Central dispatcher registry. `:vasdk-runtime` installs the Android Main Looper dispatcher at bootstrap.
 */
object VasdkDispatchers {
  @Volatile
  var main: VasdkDispatcher = VasdkImmediateDispatcher

  @Volatile
  var io: VasdkDispatcher = VasdkExecutorDispatcher.namedCached("vasdk-io")

  @Volatile
  var computation: VasdkDispatcher = VasdkExecutorDispatcher.namedFixed(
    name = "vasdk-cpu",
    threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6),
  )

  fun resetDefaults() {
    main = VasdkImmediateDispatcher
  }
}
