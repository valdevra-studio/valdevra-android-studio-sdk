package com.valdevra.vas.concurrency

import com.valdevra.vas.core.VasdkDisposable
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Lightweight, typed event stream for one-shot UI effects and domain events.
 */
class VasdkEventBus<E> {
  private val subscribers = CopyOnWriteArrayList<(E) -> Unit>()

  fun emit(event: E) {
    for (subscriber in subscribers) {
      subscriber(event)
    }
  }

  fun subscribe(
    dispatcher: VasdkDispatcher = VasdkImmediateDispatcher,
    listener: (E) -> Unit,
  ): VasdkDisposable {
    val wrapped: (E) -> Unit = { event -> dispatcher.dispatch { listener(event) } }
    subscribers.add(wrapped)
    return VasdkDisposable { subscribers.remove(wrapped) }
  }

  fun subscriberCount(): Int = subscribers.size
}
