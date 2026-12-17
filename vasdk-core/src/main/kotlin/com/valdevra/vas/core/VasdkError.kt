package com.valdevra.vas.core

/**
 * Structured, sealed error hierarchy owned by VASDK.
 * Avoids unstructured exception swallowing and supports deterministic error propagation.
 */
sealed class VasdkError(
  open val code: String,
  open val message: String,
  open val cause: Throwable? = null,
) {
  data class Validation(
    override val message: String,
    val field: String? = null,
    override val code: String = "VASDK_VALIDATION",
    override val cause: Throwable? = null,
  ) : VasdkError(code, message, cause)

  data class Io(
    override val message: String,
    override val code: String = "VASDK_IO",
    override val cause: Throwable? = null,
  ) : VasdkError(code, message, cause)

  data class Network(
    override val message: String,
    val statusCode: Int? = null,
    val isRetryable: Boolean = false,
    override val code: String = "VASDK_NETWORK",
    override val cause: Throwable? = null,
  ) : VasdkError(code, message, cause)

  data class Security(
    override val message: String,
    override val code: String = "VASDK_SECURITY",
    override val cause: Throwable? = null,
  ) : VasdkError(code, message, cause)

  data class State(
    override val message: String,
    override val code: String = "VASDK_STATE",
    override val cause: Throwable? = null,
  ) : VasdkError(code, message, cause)

  data class Platform(
    override val message: String,
    val missingPermission: String? = null,
    override val code: String = "VASDK_PLATFORM",
    override val cause: Throwable? = null,
  ) : VasdkError(code, message, cause)

  data class Cancelled(
    override val message: String = "Operation was cancelled",
    override val code: String = "VASDK_CANCELLED",
    override val cause: Throwable? = null,
  ) : VasdkError(code, message, cause)

  data class Unexpected(
    override val message: String,
    override val code: String = "VASDK_UNEXPECTED",
    override val cause: Throwable? = null,
  ) : VasdkError(code, message, cause)

  fun toException(): VasdkException = VasdkException(this)
}

class VasdkException(val error: VasdkError) : RuntimeException("[${error.code}] ${error.message}", error.cause)
