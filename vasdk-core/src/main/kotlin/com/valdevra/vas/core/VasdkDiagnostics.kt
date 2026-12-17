package com.valdevra.vas.core

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class VasdkTimerStats(
  val count: Long,
  val lastMs: Double,
  val maxMs: Double,
  val meanMs: Double,
)

data class VasdkMetricSnapshot(
  val timersMs: Map<String, Double>,
  val counters: Map<String, Long>,
  val timerStats: Map<String, VasdkTimerStats> = emptyMap(),
)

/**
 * Low-overhead diagnostic telemetry recorder for startup, layout, and operation profiling.
 */
object VasdkDiagnostics {
  @Volatile
  var enabled: Boolean = true

  private class TimerAccumulator {
    @Synchronized
    fun record(ns: Long) {
      count++
      lastNs = ns
      totalNs += ns
      if (ns > maxNs) maxNs = ns
    }

    @Synchronized
    fun toStats(): VasdkTimerStats {
      val c = count.coerceAtLeast(1L)
      return VasdkTimerStats(
        count = count,
        lastMs = lastNs / 1_000_000.0,
        maxMs = maxNs / 1_000_000.0,
        meanMs = (totalNs.toDouble() / c.toDouble()) / 1_000_000.0,
      )
    }

    @Volatile var lastNs: Long = 0L
    private var count: Long = 0L
    private var totalNs: Long = 0L
    private var maxNs: Long = 0L
  }

  private val counters = ConcurrentHashMap<String, AtomicLong>()
  private val timers = ConcurrentHashMap<String, TimerAccumulator>()

  @JvmStatic
  @JvmOverloads
  fun increment(name: String, delta: Long = 1L) {
    if (!enabled) return
    counters.computeIfAbsent(name) { AtomicLong(0L) }.addAndGet(delta)
  }

  inline fun <T> measure(name: String, block: () -> T): T {
    if (!enabled) return block()
    val start = System.nanoTime()
    try {
      return block()
    } finally {
      recordDurationNs(name, System.nanoTime() - start)
    }
  }

  @JvmStatic
  fun recordDurationNs(name: String, durationNs: Long) {
    if (!enabled) return
    timers.computeIfAbsent(name) { TimerAccumulator() }.record(durationNs)
  }

  @JvmStatic
  fun snapshot(): VasdkMetricSnapshot {
    val stats = timers.mapValues { (_, acc) -> acc.toStats() }
    return VasdkMetricSnapshot(
      timersMs = stats.mapValues { (_, s) -> s.lastMs },
      counters = counters.mapValues { (_, v) -> v.get() },
      timerStats = stats,
    )
  }

  @JvmStatic
  fun reset() {
    counters.clear()
    timers.clear()
  }
}

/**
 * Thread-safe lightweight service registry contract used by VASDK Core & Runtime.
 */
class VasdkServiceRegistry {
  private val services = ConcurrentHashMap<Class<*>, Any>()

  fun <T : Any> register(type: Class<T>, instance: T) {
    services[type] = instance
  }

  @Suppress("UNCHECKED_CAST")
  fun <T : Any> getOrNull(type: Class<T>): T? = services[type] as? T

  fun <T : Any> require(type: Class<T>): T =
    getOrNull(type) ?: throw VasdkException(VasdkError.State("Service not registered: ${type.name}"))

  inline fun <reified T : Any> register(instance: T) = register(T::class.java, instance)
  inline fun <reified T : Any> getOrNull(): T? = getOrNull(T::class.java)
  inline fun <reified T : Any> require(): T = require(T::class.java)

  fun registeredTypes(): List<String> = services.keys.map { it.simpleName }.sorted()

  fun clear() = services.clear()
}
