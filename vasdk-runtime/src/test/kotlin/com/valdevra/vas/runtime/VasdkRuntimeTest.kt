package com.valdevra.vas.runtime

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.valdevra.vas.core.VasdkConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkRuntimeTest {

  @After
  fun tearDown() {
    VasdkRuntime.shutdownGlobal()
  }

  @Test
  fun `runtime initializes modules in topological dependency order`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val initOrder = mutableListOf<String>()

    val modB = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("b", dependencies = listOf("a"))
      override fun onInitialize(runtime: VasdkRuntime) {
        initOrder.add("b")
      }
    }
    val modA = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("a")
      override fun onInitialize(runtime: VasdkRuntime) {
        initOrder.add("a")
      }
    }

    val result = VasdkRuntime.initialize(context, VasdkConfig(), listOf(modB, modA))
    assertTrue(result.isSuccess)
    assertEquals(listOf("a", "b"), initOrder)
    assertEquals(VasdkRuntimeState.RUNNING, result.getOrThrow().state)
  }

  @Test
  fun `runtime rejects circular module dependencies`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val modA = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("a", dependencies = listOf("b"))
      override fun onInitialize(runtime: VasdkRuntime) {}
    }
    val modB = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("b", dependencies = listOf("a"))
      override fun onInitialize(runtime: VasdkRuntime) {}
    }

    val result = VasdkRuntime.initialize(context, VasdkConfig(), listOf(modA, modB))
    assertTrue(result.isFailure)
  }

  @Test
  fun `lifecycle and state store round-trip`() {
    val owner = object : VasdkLifecycleOwner {
      val reg = VasdkLifecycleRegistry(this)
      override val vasdkLifecycle: VasdkLifecycle get() = reg
    }
    owner.reg.handleEvent(VasdkLifecycleEvent.ON_CREATE)
    owner.reg.handleEvent(VasdkLifecycleEvent.ON_START)
    assertTrue(owner.vasdkLifecycle.currentState.isAtLeast(VasdkLifecycleState.STARTED))

    val store = VasdkStateStore()
    store.putString("route", "home")
    store.putInt("tab", 2)
    store.putDouble("zoom", 1.75)
    store.putFloat("alpha", 0.5f)
    store.putByteArray("blob", byteArrayOf(1, 2, 3))
    store.putStringList("tags", listOf("core", "ui"))
    val restored = VasdkStateStore(store.saveToBundle())
    assertEquals("home", restored.getString("route"))
    assertEquals(2, restored.getInt("tab"))
    assertEquals(1.75, restored.getDouble("zoom"), 0.0001)
    assertEquals(0.5f, restored.getFloat("alpha"), 0.0001f)
    assertEquals(listOf<Byte>(1, 2, 3), restored.getByteArray("blob")?.toList())
    assertEquals(listOf("core", "ui"), restored.getStringList("tags"))
    restored.clear()
    assertEquals(null, restored.getString("route"))
  }

  @Test
  fun `lifecycle registry handles attaching to an already created or destroyed activity`() {
    val controller = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).create()
    val activity = controller.get()
    val lateStartedOwner = VasdkLifecycleRegistry.attachToActivity(activity)
    controller.start().resume()
    assertTrue(lateStartedOwner.vasdkLifecycle.currentState.isAtLeast(VasdkLifecycleState.RESUMED))

    controller.destroy()
    val destroyedOwner = VasdkLifecycleRegistry.attachToActivity(activity)
    assertEquals(VasdkLifecycleState.DESTROYED, destroyedOwner.vasdkLifecycle.currentState)

    val c2 = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).create()
    val owner2 = VasdkLifecycleRegistry.attachToActivity(c2.get())
    (owner2 as com.valdevra.vas.core.VasdkDisposable).dispose()
    c2.start().resume()
    assertEquals(VasdkLifecycleState.INITIALIZED, owner2.vasdkLifecycle.currentState)
    c2.destroy()
  }

  @Test
  fun `runtime rolls back initialized modules if a downstream module fails`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    var aShutDown = false
    val modA = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("a")
      override fun onInitialize(runtime: VasdkRuntime) {}
      override fun onShutdown(runtime: VasdkRuntime) {
        aShutDown = true
      }
    }
    val modB = object : VasdkModule {
      override val descriptor = VasdkModuleDescriptor("b", dependencies = listOf("a"))
      override fun onInitialize(runtime: VasdkRuntime) {
        error("boom in b")
      }
    }

    val result = VasdkRuntime.initialize(context, VasdkConfig(), listOf(modA, modB))
    assertTrue(result.isFailure)
    assertTrue(aShutDown)
  }

  @Test
  fun `capability manager activates lazily rolls back on failure and rejects conflicts`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val runtime = VasdkRuntime.initialize(context, VasdkConfig()).getOrThrow()
    var baseCreated = false
    var baseDisposed = false

    runtime.capabilityManager.register(
      object : com.valdevra.vas.core.VasdkCapabilityContract<String> {
        override val descriptor = com.valdevra.vas.core.VasdkCapabilityDescriptor("cap.base")
        override fun create(): com.valdevra.vas.core.VasdkResult<String> {
          baseCreated = true
          return com.valdevra.vas.core.VasdkResult.Success("base-ready")
        }
        override fun onDispose(instance: String) {
          baseDisposed = true
        }
      },
    )
    // Lazy check: not created upon registration
    assertTrue(!baseCreated)
    assertEquals(com.valdevra.vas.core.VasdkCapabilityState.INACTIVE, runtime.capabilityManager.stateOf("cap.base"))

    runtime.capabilityManager.register(
      object : com.valdevra.vas.core.VasdkCapabilityContract<String> {
        override val descriptor = com.valdevra.vas.core.VasdkCapabilityDescriptor(
          id = "cap.broken",
          requiredDependencies = listOf("cap.base"),
        )
        override fun create(): com.valdevra.vas.core.VasdkResult<String> =
          com.valdevra.vas.core.VasdkResult.Failure(com.valdevra.vas.core.VasdkError.State("boom"))
      },
    )
    // Failure in dependent rolls back newly activated cap.base
    val failed = runtime.capabilityManager.activate("cap.broken")
    assertTrue(failed.isFailure)
    assertTrue(baseCreated)
    assertTrue(baseDisposed)

    val ok = runtime.capabilityManager.getOrActivate<String>("cap.base")
    assertEquals("base-ready", ok.getOrNull())
    assertEquals(com.valdevra.vas.core.VasdkCapabilityState.ACTIVE, runtime.capabilityManager.stateOf("cap.base"))

    runtime.capabilityManager.register(
      object : com.valdevra.vas.core.VasdkCapabilityContract<String> {
        override val descriptor = com.valdevra.vas.core.VasdkCapabilityDescriptor(
          id = "cap.conflict",
          conflictsWith = listOf("cap.base"),
        )
        override fun create() = com.valdevra.vas.core.VasdkResult.Success("nope")
      },
    )
    assertTrue(runtime.capabilityManager.activate("cap.conflict").isFailure)
  }

  @Test
  fun `adaptive optimization engine responds to memory pressure`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val runtime = VasdkRuntime.initialize(context, VasdkConfig()).getOrThrow()
    var observedTrim = 0
    runtime.optimizationEngine.addMemoryTrimListener { observedTrim = it }
    @Suppress("DEPRECATION")
    runtime.optimizationEngine.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    assertEquals(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE, observedTrim)
    val policy = runtime.optimizationEngine.policy.value
    assertEquals(VasdkAdaptiveOptimizationLevel.CRITICAL_MEMORY, policy.level)
    assertEquals(1, policy.maxConcurrentBackgroundTasks)
    assertTrue(!policy.animationsEnabled)
  }

  @Test
  fun `android job scheduler validates spec constraints and manages jobs`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val scheduler = VasdkAndroidJobScheduler(context)
    val invalid = scheduler.schedule(
      VasdkAndroidJobSpec(
        jobId = 100,
        serviceClass = android.app.job.JobService::class.java,
        periodicIntervalMs = 900_000L,
        minimumLatencyMs = 5_000L,
      ),
    )
    assertTrue(invalid.isFailure)

    val valid = scheduler.schedule(
      VasdkAndroidJobSpec(
        jobId = 101,
        serviceClass = android.app.job.JobService::class.java,
        requiresNetwork = true,
        minimumLatencyMs = 1_000L,
      ),
    )
    assertTrue(valid.isSuccess)
    assertTrue(scheduler.pendingJobIds().contains(101))
    scheduler.cancel(101)
    assertTrue(!scheduler.pendingJobIds().contains(101))
  }
}


