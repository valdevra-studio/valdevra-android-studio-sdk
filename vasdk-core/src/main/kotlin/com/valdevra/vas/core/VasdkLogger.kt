package com.valdevra.vas.core

import java.util.concurrent.CopyOnWriteArrayList

enum class VasdkLogLevel(val priority: Int, val label: String) {
  VERBOSE(0, "V"),
  DEBUG(1, "D"),
  INFO(2, "I"),
  WARN(3, "W"),
  ERROR(4, "E"),
}

data class VasdkLogEntry(
  val timestampMs: Long,
  val level: VasdkLogLevel,
  val tag: String,
  val message: String,
  val threadName: String = Thread.currentThread().name,
  val throwable: Throwable? = null,
)

fun interface VasdkLogSink {
  fun emit(entry: VasdkLogEntry)
}

/**
 * Bounded lock-protected ring buffer sink for runtime log inspection with zero unbounded memory growth.
 */
class VasdkRingBufferLogSink(private val capacity: Int = 200) : VasdkLogSink {
  init {
    require(capacity > 0) { "Capacity must be positive" }
  }

  private val buffer = ArrayDeque<VasdkLogEntry>(capacity)
  private val lock = Any()

  override fun emit(entry: VasdkLogEntry) {
    synchronized(lock) {
      if (buffer.size >= capacity) {
        buffer.removeFirst()
      }
      buffer.addLast(entry)
    }
  }

  fun snapshot(): List<VasdkLogEntry> = synchronized(lock) { buffer.toList() }

  fun clear() = synchronized(lock) { buffer.clear() }
}

/**
 * Lightweight structured logging facade decoupled from Android Logcat so it operates in both JVM and Android.
 */
object VasdkLogger {
  @Volatile
  var minimumLevel: VasdkLogLevel = VasdkLogLevel.DEBUG

  private val sinks = CopyOnWriteArrayList<VasdkLogSink>()
  val ringBuffer = VasdkRingBufferLogSink(250)

  init {
    sinks.add(ringBuffer)
  }

  fun addSink(sink: VasdkLogSink) {
    if (!sinks.contains(sink)) {
      sinks.add(sink)
    }
  }

  fun removeSink(sink: VasdkLogSink) {
    if (sink !== ringBuffer) {
      sinks.remove(sink)
    }
  }

  fun log(level: VasdkLogLevel, tag: String, message: String, throwable: Throwable? = null) {
    if (level.priority < minimumLevel.priority) return
    val entry = VasdkLogEntry(
      timestampMs = System.currentTimeMillis(),
      level = level,
      tag = tag,
      message = message,
      throwable = throwable,
    )
    for (sink in sinks) {
      runCatching { sink.emit(entry) }
    }
  }

  fun v(tag: String, message: String) = log(VasdkLogLevel.VERBOSE, tag, message)
  fun d(tag: String, message: String) = log(VasdkLogLevel.DEBUG, tag, message)
  fun i(tag: String, message: String) = log(VasdkLogLevel.INFO, tag, message)
  fun w(tag: String, message: String, throwable: Throwable? = null) = log(VasdkLogLevel.WARN, tag, message, throwable)
  fun e(tag: String, message: String, throwable: Throwable? = null) = log(VasdkLogLevel.ERROR, tag, message, throwable)
}
