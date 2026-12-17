package com.valdevra.vas.concurrency

import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

data class VasdkWorkConstraint(
  val name: String = "default",
  val isSatisfied: () -> Boolean = { true },
) {
  companion object {
    val None = VasdkWorkConstraint("none") { true }
  }
}

enum class VasdkWorkPolicy { KEEP, REPLACE }

enum class VasdkWorkStatus { ENQUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED }

data class VasdkWorkRequest(
  val id: String,
  val initialDelayMs: Long = 0L,
  val intervalMs: Long = 0L,
  val maxRetries: Int = 1,
  val constraints: List<VasdkWorkConstraint> = emptyList(),
  val task: (VasdkTaskToken) -> VasdkResult<Unit>,
)

/**
 * Lightweight, dependency-free background work scheduler supporting one-shot, periodic,
 * deduplicated unique work, constraint predicates, and live status observation.
 */
class VasdkWorkScheduler(
  private val dispatcher: VasdkDispatcher = VasdkDispatchers.io,
) : VasdkDisposable {

  private val timer = Executors.newSingleThreadScheduledExecutor { r ->
    Thread(r, "vasdk-work-timer").apply { isDaemon = true }
  }
  private val tokens = ConcurrentHashMap<String, VasdkTaskToken>()
  private val futures = ConcurrentHashMap<String, ScheduledFuture<*>>()
  private val statusesInternal = VasdkMutableState<Map<String, VasdkWorkStatus>>(emptyMap())
  val statuses: VasdkObservable<Map<String, VasdkWorkStatus>> = statusesInternal

  private val enqueueLock = Any()

  fun enqueue(
    request: VasdkWorkRequest,
    policy: VasdkWorkPolicy = VasdkWorkPolicy.REPLACE,
  ): VasdkTaskToken = synchronized(enqueueLock) {
    val existing = tokens[request.id]
    if (policy == VasdkWorkPolicy.KEEP && existing != null && !existing.isCancelled) {
      val current = statusesInternal.value[request.id]
      if (current == VasdkWorkStatus.ENQUEUED || current == VasdkWorkStatus.RUNNING) {
        return existing
      }
    }
    if (policy == VasdkWorkPolicy.REPLACE) {
      cancel(request.id)
    }

    val token = VasdkTaskToken()
    tokens[request.id] = token
    updateStatus(request.id, VasdkWorkStatus.ENQUEUED)

    val runnable = object : Runnable {
      private var constraintAttempts = 0

      override fun run() {
        if (token.isCancelled) {
          updateStatus(request.id, VasdkWorkStatus.CANCELLED)
          return
        }
        if (request.constraints.any { !it.isSatisfied() }) {
          if (request.intervalMs <= 0L) {
            constraintAttempts++
            if (constraintAttempts <= request.maxRetries.coerceAtLeast(1)) {
              val retryDelayMs = 25L * constraintAttempts
              val rescheduled = timer.schedule(this, retryDelayMs, TimeUnit.MILLISECONDS)
              futures[request.id] = rescheduled
            } else {
              updateStatus(request.id, VasdkWorkStatus.FAILED)
            }
          }
          return
        }
        dispatcher.dispatch {
          if (token.isCancelled) {
            updateStatus(request.id, VasdkWorkStatus.CANCELLED)
            return@dispatch
          }
          updateStatus(request.id, VasdkWorkStatus.RUNNING)
          val outcome = VasdkTaskScheduler.executeWithRetry(
            maxAttempts = request.maxRetries.coerceAtLeast(1),
            initialDelayMs = 25L,
            token = token,
          ) {
            try {
              request.task(token)
            } catch (t: Throwable) {
              VasdkResult.Failure(VasdkError.Unexpected(t.message ?: "Work execution error", cause = t))
            }
          }
          when {
            token.isCancelled -> updateStatus(request.id, VasdkWorkStatus.CANCELLED)
            outcome.isSuccess -> updateStatus(request.id, VasdkWorkStatus.SUCCEEDED)
            else -> updateStatus(request.id, VasdkWorkStatus.FAILED)
          }
        }
      }
    }

    val future = if (request.intervalMs > 0L) {
      timer.scheduleAtFixedRate(
        runnable,
        request.initialDelayMs.coerceAtLeast(0L),
        request.intervalMs,
        TimeUnit.MILLISECONDS,
      )
    } else {
      timer.schedule(runnable, request.initialDelayMs.coerceAtLeast(0L), TimeUnit.MILLISECONDS)
    }
    futures[request.id] = future
    return token
  }

  fun statusOf(id: String): VasdkWorkStatus? = statusesInternal.value[id]

  fun cancel(id: String) {
    tokens.remove(id)?.cancel()
    futures.remove(id)?.cancel(false)
    if (statusesInternal.value.containsKey(id)) {
      updateStatus(id, VasdkWorkStatus.CANCELLED)
    }
  }

  private fun updateStatus(id: String, status: VasdkWorkStatus) {
    statusesInternal.update { it + (id to status) }
  }

  override fun dispose() {
    tokens.keys.toList().forEach { cancel(it) }
    timer.shutdownNow()
  }
}
