package com.valdevra.vas.concurrency

import com.valdevra.vas.core.VasdkError
import com.valdevra.vas.core.VasdkResult
import com.valdevra.vas.core.runCatchingVasdk

/**
 * Structured task runner supporting async dispatch, cancellation, and exponential backoff retries.
 */
object VasdkTaskScheduler {

  fun <T> launch(
    dispatcher: VasdkDispatcher = VasdkDispatchers.io,
    token: VasdkTaskToken = VasdkTaskToken(),
    block: (VasdkTaskToken) -> T,
  ): VasdkTask<T> {
    val task = VasdkTask<T>(token)
    if (token.isCancelled) {
      task.complete(VasdkResult.Failure(VasdkError.Cancelled()))
      return task
    }
    dispatcher.dispatch {
      if (token.isCancelled) {
        task.complete(VasdkResult.Failure(VasdkError.Cancelled()))
        return@dispatch
      }
      val result = runCatchingVasdk { block(token) }
      task.complete(result)
    }
    return task
  }

  fun <T> executeWithRetry(
    maxAttempts: Int = 3,
    initialDelayMs: Long = 100L,
    backoffMultiplier: Double = 2.0,
    token: VasdkTaskToken = VasdkTaskToken(),
    block: (attempt: Int) -> VasdkResult<T>,
  ): VasdkResult<T> {
    require(maxAttempts >= 1) { "maxAttempts must be >= 1" }
    var delayMs = initialDelayMs
    var lastError: VasdkError = VasdkError.Unexpected("No attempts executed")
    for (attempt in 1..maxAttempts) {
      if (token.isCancelled) {
        return VasdkResult.Failure(VasdkError.Cancelled())
      }
      val result = block(attempt)
      if (result is VasdkResult.Success) return result
      lastError = (result as VasdkResult.Failure).error
      if (attempt < maxAttempts && delayMs > 0L) {
        try {
          Thread.sleep(delayMs)
        } catch (_: InterruptedException) {
          Thread.currentThread().interrupt()
          return VasdkResult.Failure(VasdkError.Cancelled())
        }
        delayMs = (delayMs * backoffMultiplier).toLong().coerceAtLeast(delayMs)
      }
    }
    return VasdkResult.Failure(lastError)
  }
}
