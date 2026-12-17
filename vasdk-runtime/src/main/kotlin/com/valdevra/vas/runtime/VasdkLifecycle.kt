package com.valdevra.vas.runtime

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.valdevra.vas.core.VasdkDisposable
import java.util.concurrent.CopyOnWriteArrayList

enum class VasdkLifecycleState(val rank: Int) {
  INITIALIZED(0),
  CREATED(1),
  STARTED(2),
  RESUMED(3),
  DESTROYED(-1);

  fun isAtLeast(target: VasdkLifecycleState): Boolean = this != DESTROYED && rank >= target.rank
}

enum class VasdkLifecycleEvent {
  ON_CREATE,
  ON_START,
  ON_RESUME,
  ON_PAUSE,
  ON_STOP,
  ON_DESTROY,
}

fun interface VasdkLifecycleObserver {
  fun onEvent(owner: VasdkLifecycleOwner, event: VasdkLifecycleEvent)
}

interface VasdkLifecycle {
  val currentState: VasdkLifecycleState
  fun addObserver(observer: VasdkLifecycleObserver): VasdkDisposable
  fun removeObserver(observer: VasdkLifecycleObserver)
}

interface VasdkLifecycleOwner {
  val vasdkLifecycle: VasdkLifecycle
}

/**
 * Independent, lightweight lifecycle state machine with deterministic observer notification.
 */
class VasdkLifecycleRegistry(
  private val owner: VasdkLifecycleOwner,
) : VasdkLifecycle {

  @Volatile
  override var currentState: VasdkLifecycleState = VasdkLifecycleState.INITIALIZED
    private set

  private val observers = CopyOnWriteArrayList<VasdkLifecycleObserver>()

  override fun addObserver(observer: VasdkLifecycleObserver): VasdkDisposable {
    observers.add(observer)
    return VasdkDisposable { observers.remove(observer) }
  }

  override fun removeObserver(observer: VasdkLifecycleObserver) {
    observers.remove(observer)
  }

  fun handleEvent(event: VasdkLifecycleEvent) {
    val nextState = when (event) {
      VasdkLifecycleEvent.ON_CREATE -> VasdkLifecycleState.CREATED
      VasdkLifecycleEvent.ON_START -> VasdkLifecycleState.STARTED
      VasdkLifecycleEvent.ON_RESUME -> VasdkLifecycleState.RESUMED
      VasdkLifecycleEvent.ON_PAUSE -> VasdkLifecycleState.STARTED
      VasdkLifecycleEvent.ON_STOP -> VasdkLifecycleState.CREATED
      VasdkLifecycleEvent.ON_DESTROY -> VasdkLifecycleState.DESTROYED
    }
    if (currentState == VasdkLifecycleState.DESTROYED) return
    currentState = nextState
    for (observer in observers) {
      observer.onEvent(owner, event)
    }
    if (nextState == VasdkLifecycleState.DESTROYED) {
      observers.clear()
    }
  }

  companion object {
    /**
     * Bridges a standard Android Activity into a VASDK-owned VasdkLifecycleOwner without requiring AndroidX.
     */
    @JvmStatic
    fun attachToActivity(activity: Activity): VasdkLifecycleOwner {
      val app = activity.application
      lateinit var callbacks: Application.ActivityLifecycleCallbacks
      val registryHolder = object : VasdkLifecycleOwner, VasdkDisposable {
        val registry = VasdkLifecycleRegistry(this)
        override val vasdkLifecycle: VasdkLifecycle get() = registry
        @Volatile var detached = false

        override fun dispose() {
          if (!detached) {
            detached = true
            app?.unregisterActivityLifecycleCallbacks(callbacks)
          }
        }
      }
      if (activity.isDestroyed) {
        registryHolder.registry.handleEvent(VasdkLifecycleEvent.ON_DESTROY)
        return registryHolder
      }
      callbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(a: Activity, savedInstanceState: Bundle?) {
          if (a === activity && !registryHolder.detached) {
            registryHolder.registry.handleEvent(VasdkLifecycleEvent.ON_CREATE)
          }
        }
        override fun onActivityStarted(a: Activity) {
          if (a === activity && !registryHolder.detached) {
            if (registryHolder.registry.currentState == VasdkLifecycleState.INITIALIZED) {
              registryHolder.registry.handleEvent(VasdkLifecycleEvent.ON_CREATE)
            }
            registryHolder.registry.handleEvent(VasdkLifecycleEvent.ON_START)
          }
        }
        override fun onActivityResumed(a: Activity) {
          if (a === activity && !registryHolder.detached) {
            if (registryHolder.registry.currentState == VasdkLifecycleState.INITIALIZED) {
              registryHolder.registry.handleEvent(VasdkLifecycleEvent.ON_CREATE)
            }
            if (!registryHolder.registry.currentState.isAtLeast(VasdkLifecycleState.STARTED)) {
              registryHolder.registry.handleEvent(VasdkLifecycleEvent.ON_START)
            }
            registryHolder.registry.handleEvent(VasdkLifecycleEvent.ON_RESUME)
          }
        }
        override fun onActivityPaused(a: Activity) {
          if (a === activity && !registryHolder.detached) {
            registryHolder.registry.handleEvent(VasdkLifecycleEvent.ON_PAUSE)
          }
        }
        override fun onActivityStopped(a: Activity) {
          if (a === activity && !registryHolder.detached) {
            registryHolder.registry.handleEvent(VasdkLifecycleEvent.ON_STOP)
          }
        }
        override fun onActivitySaveInstanceState(a: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(a: Activity) {
          if (a === activity) {
            if (!registryHolder.detached) {
              registryHolder.registry.handleEvent(VasdkLifecycleEvent.ON_DESTROY)
            }
            registryHolder.dispose()
          }
        }
      }
      app?.registerActivityLifecycleCallbacks(callbacks)
      return registryHolder
    }
  }
}
