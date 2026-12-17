package com.valdevra.vas.testing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.valdevra.vas.concurrency.VasdkMutableState
import com.valdevra.vas.ui.VasdkHostView
import com.valdevra.vas.ui.VasdkModifier
import com.valdevra.vas.ui.vasdkUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkTestingSelfTest {

  @Test
  fun `test dispatcher, clock, benchmark, and ui driver execute deterministically`() {
    val dispatcher = VasdkTestDispatcher()
    var count = 0
    dispatcher.dispatch {
      count++
      dispatcher.dispatch { count++ }
    }
    assertEquals(1, dispatcher.pendingCount())
    assertEquals(2, dispatcher.runUntilIdle())
    assertEquals(2, count)

    var delayedDone = false
    dispatcher.dispatchDelayed(250L) { delayedDone = true }
    assertEquals(false, delayedDone)
    dispatcher.advanceTimeBy(250L)
    assertTrue(delayedDone)

    val clock = VasdkTestClock(1000L)
    assertEquals(1500L, clock.advanceByMs(500L))

    val bench = VasdkBenchmark.measure("noop", warmupIterations = 2, iterations = 5) {
      Math.sqrt(12345.6)
    }
    assertTrue(bench.medianMs >= 0.0)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val taps = VasdkMutableState(0)
    val host = VasdkHostView(context)
    host.bindState(taps) { n, _ ->
      vasdkUi {
        button("Press $n", modifier = VasdkModifier.Empty.semantics("Press", "press_btn")) {
          taps.update { it + 1 }
        }
      }
    }
    val driver = VasdkUiTestDriver(host)
    driver.layoutAndRender()
    driver.tap("press_btn")
    assertEquals(1, taps.value)

    // Verify drag, scroll, and typeText helpers
    val sliderState = VasdkMutableState(0f)
    val textState = VasdkMutableState("")
    var didSubmit = false
    val richHost = VasdkHostView(context)
    richHost.bindState(sliderState) { v, _ ->
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().padding(8f)) {
        slider(v, modifier = VasdkModifier.Empty.fillMaxWidth().semantics("Slider", "drv_slider")) { sliderState.set(it) }
        textInput(
          value = textState.value,
          placeholder = "Search",
          onSubmit = { didSubmit = true },
          modifier = VasdkModifier.Empty.fillMaxWidth().semantics("Search", "drv_input"),
        ) {
          textState.set(it)
        }
        scrollColumn(modifier = VasdkModifier.Empty.fillMaxWidth().height(120f).semantics("Scroll", "drv_scroll")) {
          repeat(15) { i ->
            text("Row $i", modifier = VasdkModifier.Empty.fillMaxWidth().height(36f))
          }
        }
      }
    }
    val richDriver = VasdkUiTestDriver(richHost, widthPx = 400, heightPx = 600)
    richDriver.layoutAndRender()
    richDriver.drag("drv_slider", startFractionX = 0.1f, endFractionX = 0.85f)
    assertTrue("Expected slider >= 0.75 after drag, got ${sliderState.value}", sliderState.value >= 0.75f)

    richDriver.layoutAndRender()
    richDriver.typeText("drv_input", "valdevra", submit = true)
    assertEquals("valdevra", textState.value)
    assertTrue(didSubmit)

    richDriver.layoutAndRender()
    richDriver.scroll("drv_scroll", deltaYPx = 120)
    val scroller = richDriver.requireNode("drv_scroll") as com.valdevra.vas.ui.VasdkScrollable
    assertTrue("Expected scrollOffsetPx > 0, got ${scroller.scrollOffsetPx}", scroller.scrollOffsetPx > 0)

    var dbl = false
    var lng = false
    val gestureHost = VasdkHostView(context)
    gestureHost.setContent {
      vasdkUi {
        button(
          "TapTarget",
          modifier = VasdkModifier.Empty
            .semantics("Target", "g_target")
            .doubleClickable { dbl = true }
            .longClickable { lng = true },
        ) {}
      }
    }
    val gDriver = VasdkUiTestDriver(gestureHost)
    gDriver.layoutAndRender()
    gDriver.doubleTap("g_target")
    assertTrue(dbl)
    gDriver.longTap("g_target") { ms ->
      org.robolectric.shadows.ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
    }
    assertTrue(lng)
  }
}

