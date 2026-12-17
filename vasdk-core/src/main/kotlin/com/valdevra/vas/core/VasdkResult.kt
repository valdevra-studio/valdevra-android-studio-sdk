package com.valdevra.vas.core

/**
 * Lightweight, zero-allocation-friendly discriminated union for framework operations.
 */
sealed class VasdkResult<out T> {
  data class Success<out T>(val value: T) : VasdkResult<T>()
  data class Failure(val error: VasdkError) : VasdkResult<Nothing>()

  val isSuccess: Boolean get() = this is Success
  val isFailure: Boolean get() = this is Failure

  fun getOrNull(): T? = when (this) {
    is Success -> value
    is Failure -> null
  }

  fun errorOrNull(): VasdkError? = when (this) {
    is Success -> null
    is Failure -> error
  }

  fun getOrThrow(): T = when (this) {
    is Success -> value
    is Failure -> throw error.toException()
  }

  inline fun <R> map(transform: (T) -> R): VasdkResult<R> = when (this) {
    is Success -> Success(transform(value))
    is Failure -> this
  }

  inline fun <R> flatMap(transform: (T) -> VasdkResult<R>): VasdkResult<R> = when (this) {
    is Success -> transform(value)
    is Failure -> this
  }

  inline fun mapError(transform: (VasdkError) -> VasdkError): VasdkResult<T> = when (this) {
    is Success -> this
    is Failure -> Failure(transform(error))
  }

  inline fun onSuccess(action: (T) -> Unit): VasdkResult<T> {
    if (this is Success) action(value)
    return this
  }

  inline fun onFailure(action: (VasdkError) -> Unit): VasdkResult<T> {
    if (this is Failure) action(error)
    return this
  }

  inline fun <R> fold(onSuccess: (T) -> R, onFailure: (VasdkError) -> R): R = when (this) {
    is Success -> onSuccess(value)
    is Failure -> onFailure(error)
  }

  companion object {
    @JvmStatic
    fun <T> success(value: T): VasdkResult<T> = Success(value)

    @JvmStatic
    fun failure(error: VasdkError): VasdkResult<Nothing> = Failure(error)
  }
}

inline fun <T> VasdkResult<T>.recover(transform: (VasdkError) -> T): VasdkResult<T> = when (this) {
  is VasdkResult.Success -> this
  is VasdkResult.Failure -> VasdkResult.Success(transform(error))
}

inline fun <T> runCatchingVasdk(
  errorMapper: (Throwable) -> VasdkError = { throwable ->
    VasdkError.Unexpected(
      message = throwable.message ?: throwable::class.java.simpleName,
      cause = throwable,
    )
  },
  block: () -> T,
): VasdkResult<T> = try {
  VasdkResult.Success(block())
} catch (t: Throwable) {
  if (t is VasdkException) VasdkResult.Failure(t.error) else VasdkResult.Failure(errorMapper(t))
}
