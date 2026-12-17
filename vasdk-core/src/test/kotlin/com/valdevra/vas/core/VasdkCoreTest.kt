package com.valdevra.vas.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class VasdkCoreTest {

  @Test
  fun `semantic version parsing and compatibility`() {
    val v120 = VasdkVersion.parse("1.2.0")
    val v110 = VasdkVersion.parse("1.1.0")
    val v200 = VasdkVersion.parse("2.0.0-alpha.1")

    assertTrue(v120 > v110)
    assertTrue(v120.isCompatibleWith(v110))
    assertFalse(v200.isCompatibleWith(v120))
    assertFalse(v200.isStable)
    assertEquals("1.2.0", v120.toString())
  }

  @Test
  fun `vasdk result transformations and recovery`() {
    val ok = VasdkResult.success(21).map { it * 2 }
    assertEquals(42, ok.getOrThrow())

    val recovered = runCatchingVasdk { error("boom") }.recover { 99 }
    assertEquals(99, recovered.getOrNull())
  }

  @Test
  fun `composite disposable disposes in reverse order once`() {
    val order = mutableListOf<Int>()
    val composite = VasdkCompositeDisposable()
    composite.add { order.add(1) }
    composite.add { order.add(2) }
    composite.dispose()
    composite.dispose()

    assertTrue(composite.isDisposed)
    assertEquals(listOf(2, 1), order)
  }

  @Test
  fun `ring buffer logger retains latest entries`() {
    val sink = VasdkRingBufferLogSink(capacity = 3)
    for (i in 1..5) {
      sink.emit(VasdkLogEntry(i.toLong(), VasdkLogLevel.INFO, "Test", "msg-$i"))
    }
    assertEquals(listOf("msg-3", "msg-4", "msg-5"), sink.snapshot().map { it.message })
  }

  @Test
  fun `service registry stores and resolves services`() {
    val registry = VasdkServiceRegistry()
    val counter = AtomicInteger(7)
    registry.register(counter)
    assertEquals(7, registry.require<AtomicInteger>().get())
  }

  @Test
  fun `pre-1_0 semver minor mismatch is incompatible and pre-release orders numerically`() {
    val v010 = VasdkVersion.parse("0.1.0")
    val v012 = VasdkVersion.parse("0.1.2")
    val v020 = VasdkVersion.parse("0.2.0")
    assertTrue(v012.isCompatibleWith(v010))
    assertFalse(v020.isCompatibleWith(v010))

    val alpha2 = VasdkVersion.parse("1.0.0-alpha.2")
    val alpha10 = VasdkVersion.parse("1.0.0-alpha.10")
    assertTrue(alpha10 > alpha2)
  }

  @Test
  fun `logger isolates throwing sinks and diagnostics aggregates timer stats`() {
    val badSink = VasdkLogSink { error("sink failure") }
    VasdkLogger.addSink(badSink)
    try {
      VasdkLogger.i("VasdkCoreTest", "safe emission")
    } finally {
      VasdkLogger.removeSink(badSink)
    }

    VasdkDiagnostics.reset()
    VasdkDiagnostics.measure("core.op") { 1 + 1 }
    VasdkDiagnostics.measure("core.op") { 2 + 2 }
    val snap = VasdkDiagnostics.snapshot()
    assertEquals(2L, snap.timerStats["core.op"]?.count)
  }

  @Test
  fun `capability graph resolver resolves dependencies enforces conflicts and checks min api`() {
    val descriptors = mapOf(
      "base" to VasdkCapabilityDescriptor("base"),
      "cache" to VasdkCapabilityDescriptor("cache", requiredDependencies = listOf("base")),
      "altCache" to VasdkCapabilityDescriptor("altCache", conflictsWith = listOf("cache")),
      "highApi" to VasdkCapabilityDescriptor("highApi", minApiLevel = 35),
    )

    val order = VasdkCapabilityGraphResolver.resolveActivationOrder(listOf("cache"), descriptors, apiLevel = 30).getOrThrow()
    assertEquals(listOf("base", "cache"), order)

    val conflict = VasdkCapabilityGraphResolver.resolveActivationOrder(listOf("cache", "altCache"), descriptors, apiLevel = 30)
    assertTrue(conflict.isFailure)

    val unsupported = VasdkCapabilityGraphResolver.resolveActivationOrder(listOf("highApi"), descriptors, apiLevel = 28)
    assertTrue(unsupported.isFailure)
  }
}

