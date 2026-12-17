package com.valdevra.vas.architecture

import com.valdevra.vas.concurrency.VasdkDispatcher
import com.valdevra.vas.concurrency.VasdkDispatchers
import com.valdevra.vas.concurrency.VasdkEventBus
import com.valdevra.vas.concurrency.VasdkImmediateDispatcher
import com.valdevra.vas.concurrency.VasdkMutableState
import com.valdevra.vas.concurrency.VasdkObservable
import com.valdevra.vas.concurrency.VasdkTask
import com.valdevra.vas.concurrency.VasdkTaskScheduler
import com.valdevra.vas.concurrency.VasdkTaskToken
import com.valdevra.vas.core.VasdkCompositeDisposable
import com.valdevra.vas.core.VasdkDisposable

/**
 * Unidirectional Data Flow (UDF) state holder with structured cancellation and effect stream.
 */
abstract class VasdkStateHolder<State, Intent, Effect>(initialState: State) : VasdkDisposable {
  private val mutableState = VasdkMutableState(initialState)
  private val effectBus = VasdkEventBus<Effect>()

  protected val disposables = VasdkCompositeDisposable()
  protected val scopeToken = VasdkTaskToken()

  val state: VasdkObservable<State> get() = mutableState
  val effects: VasdkEventBus<Effect> get() = effectBus
  val currentState: State get() = mutableState.value

  abstract fun dispatch(intent: Intent)

  protected fun setState(reducer: (State) -> State) {
    mutableState.update(reducer)
  }

  protected fun emitEffect(effect: Effect) {
    effectBus.emit(effect)
  }

  protected fun <T> launchTask(
    dispatcher: VasdkDispatcher = VasdkDispatchers.io,
    block: (VasdkTaskToken) -> T,
  ): VasdkTask<T> {
    val task = VasdkTaskScheduler.launch(dispatcher, scopeToken.createChild(), block)
    if (!task.isDone) {
      disposables.add(task)
      task.onComplete(VasdkImmediateDispatcher) {
        disposables.remove(task)
      }
    }
    return task
  }

  override fun dispose() {
    scopeToken.cancel()
    disposables.dispose()
    onCleared()
  }

  protected open fun onCleared() {}
}
