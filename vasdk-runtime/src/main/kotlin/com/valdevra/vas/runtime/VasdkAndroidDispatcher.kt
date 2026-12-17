package com.valdevra.vas.runtime

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.valdevra.vas.concurrency.VasdkDispatcher
import com.valdevra.vas.core.VasdkDisposable
import com.valdevra.vas.core.VasdkLogEntry
import com.valdevra.vas.core.VasdkLogLevel
import com.valdevra.vas.core.VasdkLogSink

/**
 * Native Android Main Looper dispatcher owned by VASDK Runtime.
 */
class VasdkAndroidMainDispatcher(
  private val looper: Looper = Looper.getMainLooper(),
) : VasdkDispatcher {

  private val handler = Handler(looper)

  override val name: String = "AndroidMain"

  override fun dispatch(task: Runnable) {
    if (isCurrentThreadDispatchThread()) {
      task.run()
    } else {
      handler.post(task)
    }
  }

  override fun dispatchDelayed(delayMs: Long, task: Runnable): VasdkDisposable {
    if (delayMs <= 0L) {
      dispatch(task)
      return VasdkDisposable { }
    }
    handler.postDelayed(task, delayMs)
    return VasdkDisposable { handler.removeCallbacks(task) }
  }

  override fun isCurrentThreadDispatchThread(): Boolean = Looper.myLooper() === looper
}

/**
 * Routes VASDK structured logs into native Android Logcat.
 */
object VasdkLogcatSink : VasdkLogSink {
  override fun emit(entry: VasdkLogEntry) {
    val msg = if (entry.throwable != null) {
      "${entry.message}\n${Log.getStackTraceString(entry.throwable)}"
    } else {
      entry.message
    }
    when (entry.level) {
      VasdkLogLevel.VERBOSE -> Log.v(entry.tag, msg)
      VasdkLogLevel.DEBUG -> Log.d(entry.tag, msg)
      VasdkLogLevel.INFO -> Log.i(entry.tag, msg)
      VasdkLogLevel.WARN -> Log.w(entry.tag, msg)
      VasdkLogLevel.ERROR -> Log.e(entry.tag, msg)
    }
  }
}
