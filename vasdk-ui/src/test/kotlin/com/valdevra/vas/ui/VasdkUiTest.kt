package com.valdevra.vas.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.valdevra.vas.concurrency.VasdkMutableState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VasdkUiTest {

  @Test
  fun `native host view measures, lays out, draws, and dispatches click`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val counter = VasdkMutableState(0)
    val host = VasdkHostView(context)

    host.bindState(counter) { count, theme ->
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().padding(12f)) {
        text("Count: $count", style = theme.typography.title)
        button("Tap", modifier = VasdkModifier.Empty.semantics("Tap button", "tap_btn")) {
          counter.update { it + 1 }
        }
      }
    }

    val wSpec = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
    val hSpec = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.AT_MOST)
    host.measure(wSpec, hSpec)
    host.layout(0, 0, host.measuredWidth, host.measuredHeight)

    assertTrue(host.measuredWidth == 400)
    assertTrue(host.measuredHeight > 0)

    val bitmap = Bitmap.createBitmap(host.measuredWidth, host.measuredHeight, Bitmap.Config.ARGB_8888)
    host.draw(Canvas(bitmap))

    val treeDump = host.inspectTree()
    assertTrue(treeDump.contains("VasdkButton"))
    assertTrue(treeDump.contains("tag=tap_btn"))

    val btn = host.findNodeByTag("tap_btn")!!
    val btnCenterX = (btn.bounds.left + btn.bounds.right) / 2f
    val btnCenterY = (btn.bounds.top + btn.bounds.bottom) / 2f
    host.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, btnCenterX, btnCenterY, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, btnCenterX, btnCenterY, 0))

    assertEquals(1, counter.value)
  }

  @Test
  fun `pro canvas primitives gradient card, sparkline, and radial gauge render cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val host = VasdkHostView(context)
    host.setTheme(VasdkTheme.Dark)
    host.setContent { theme ->
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().padding(12f)) {
        gradientCard {
          row(VasdkModifier.Empty.fillMaxWidth(), spacingDp = 12f) {
            radialGauge(0.75f, "75%", "LOAD", sizeDp = 80f)
            text("Telemetry", style = theme.typography.title)
          }
          sparkline(listOf(10f, 35f, 20f, 65f, 80f), heightDp = 70f)
        }
      }
    }

    host.measure(
      View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.AT_MOST),
    )
    host.layout(0, 0, host.measuredWidth, host.measuredHeight)
    val bitmap = Bitmap.createBitmap(host.measuredWidth, host.measuredHeight, Bitmap.Config.ARGB_8888)
    host.draw(Canvas(bitmap))

    val dump = host.inspectTree()
    assertTrue(dump.contains("VasdkGradientCard"))
    assertTrue(dump.contains("VasdkRadialGauge"))
    assertTrue(dump.contains("VasdkSparklineChart"))
  }

  @Test
  fun `lazy column virtualizes 1000 items and scroll column handles drag`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val host = VasdkHostView(context)
    var builtCount = 0
    val lazyNode = VasdkLazyColumn(
      itemCount = 1000,
      estimatedItemHeightDp = 40f,
      spacingDp = 4f,
      modifier = VasdkModifier.Empty.fillMaxWidth().height(200f).semantics("Lazy list", "lazy_list"),
    ) { idx ->
      builtCount++
      VasdkText("Item #$idx")
    }

    host.setContent { lazyNode }
    host.measure(
      View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY),
    )
    host.layout(0, 0, host.measuredWidth, host.measuredHeight)
    val bitmap = Bitmap.createBitmap(host.measuredWidth, host.measuredHeight, Bitmap.Config.ARGB_8888)
    host.draw(Canvas(bitmap))

    assertTrue("Expected < 20 rendered items for 1000-item list, got $builtCount", builtCount < 20)
    assertTrue(lazyNode.maxScrollPx > 10_000)

    // Drag upward to scroll down
    host.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 100f, 150f, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 16, MotionEvent.ACTION_MOVE, 100f, 50f, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 32, MotionEvent.ACTION_UP, 100f, 50f, 0))
    assertTrue(lazyNode.scrollOffsetPx > 0)
  }

  @Test
  fun `text input accepts focus and key events and image draws cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val textState = VasdkMutableState("")
    val sampleBmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
    val host = VasdkHostView(context)

    host.bindState(textState) { current, _ ->
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().padding(8f)) {
        image(sampleBmp, scaleMode = VasdkImageScaleMode.CROP, modifier = VasdkModifier.Empty.width(48f).height(48f))
        textInput(
          value = current,
          placeholder = "Type here",
          modifier = VasdkModifier.Empty.fillMaxWidth().semantics("Input", "vasdk_input"),
        ) { next ->
          textState.set(next)
        }
      }
    }

    host.measure(
      View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.AT_MOST),
    )
    host.layout(0, 0, host.measuredWidth, host.measuredHeight)

    val input = host.findNodeByTag("vasdk_input")!!
    val cx = (input.bounds.left + input.bounds.right) / 2f
    val cy = (input.bounds.top + input.bounds.bottom) / 2f
    host.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, cx, cy, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, cx, cy, 0))
    assertTrue((input as VasdkFocusable).isFocused)

    val keyA = android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_A)
    host.onKeyDown(android.view.KeyEvent.KEYCODE_A, keyA)
    assertEquals("a", textState.value)

    assertTrue(host.onCheckIsTextEditor())
    val editorInfo = android.view.inputmethod.EditorInfo()
    val ic = host.onCreateInputConnection(editorInfo)!!
    ic.commitText("bc", 1)
    assertEquals("abc", textState.value)
    ic.deleteSurroundingText(1, 0)
    assertEquals("ab", textState.value)

    val a11yRoot = host.accessibilityNodeProvider.createAccessibilityNodeInfo(-1)
    assertTrue((a11yRoot?.childCount ?: 0) > 0)
  }

  @Test
  fun `column weights, box overlay, switch, slider, and variable-height lazy column work cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val checked = VasdkMutableState(false)
    val sliderVal = VasdkMutableState(0.25f)
    val host = VasdkHostView(context)

    host.bindState(checked) { isOn, _ ->
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().height(320f).padding(8f)) {
        box(
          modifier = VasdkModifier.Empty.fillMaxWidth().height(64f),
          horizontalAlignment = VasdkAlignment.CENTER,
          verticalAlignment = VasdkAlignment.CENTER,
        ) {
          badge("BASE", modifier = VasdkModifier.Empty.semantics("Base", "box_base"))
          button("TOP", modifier = VasdkModifier.Empty.semantics("Top", "box_top")) {}
        }
        row(VasdkModifier.Empty.fillMaxWidth(), spacingDp = 12f) {
          switch(isOn, modifier = VasdkModifier.Empty.semantics("Toggle", "vasdk_switch")) { next ->
            checked.set(next)
          }
          slider(sliderVal.value, modifier = VasdkModifier.Empty.weight(1f).semantics("Level", "vasdk_slider")) { v ->
            sliderVal.set(v)
          }
        }
        column(VasdkModifier.Empty.fillMaxWidth().weight(1f)) {
          spacer(heightDp = 1f)
          text("Upper", modifier = VasdkModifier.Empty.fillMaxWidth().weight(1f).semantics("Upper", "col_w1"))
          text("Lower", modifier = VasdkModifier.Empty.fillMaxWidth().weight(2f).semantics("Lower", "col_w2"))
        }
      }
    }

    val wSpec = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
    val hSpec = View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY)
    host.measure(wSpec, hSpec)
    host.layout(0, 0, 400, 320)
    host.draw(Canvas(Bitmap.createBitmap(400, 320, Bitmap.Config.ARGB_8888)))

    val w1 = host.findNodeByTag("col_w1")!!
    val w2 = host.findNodeByTag("col_w2")!!
    assertTrue("Expected 2x weighted height > 1x weighted height (${w2.bounds.height} vs ${w1.bounds.height})", w2.bounds.height > w1.bounds.height)

    // Switch click
    val sw = host.findNodeByTag("vasdk_switch")!!
    val swX = (sw.bounds.left + sw.bounds.right) / 2f
    val swY = (sw.bounds.top + sw.bounds.bottom) / 2f
    host.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, swX, swY, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, swX, swY, 0))
    assertTrue(checked.value)

    // Re-run layout pass on unattached Robolectric view after state rebuild
    host.measure(wSpec, hSpec)
    host.layout(0, 0, 400, 320)

    // Slider drag to 75%
    val sl = host.findNodeByTag("vasdk_slider")!!
    val slTargetX = sl.bounds.left + sl.bounds.width * 0.75f
    val slY = (sl.bounds.top + sl.bounds.bottom) / 2f
    host.dispatchTouchEvent(MotionEvent.obtain(0, 20, MotionEvent.ACTION_DOWN, slTargetX, slY, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 30, MotionEvent.ACTION_UP, slTargetX, slY, 0))
    assertTrue("Expected slider >= 0.70, got ${sliderVal.value}", sliderVal.value >= 0.70f)

    // Variable-height lazy column
    val varHost = VasdkHostView(context)
    val varLazy = VasdkLazyColumn(
      itemCount = 50,
      estimatedItemHeightDp = 40f,
      modifier = VasdkModifier.Empty.fillMaxWidth().height(180f),
    ) { idx ->
      val h = if (idx % 2 == 0) 30f else 80f
      VasdkText("Row $idx", modifier = VasdkModifier.Empty.fillMaxWidth().height(h))
    }
    varHost.setContent { varLazy }
    varHost.measure(
      View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(180, View.MeasureSpec.EXACTLY),
    )
    varHost.layout(0, 0, 360, 180)
    val heights = varLazy.children.map { it.bounds.height }.distinct()
    assertTrue("Expected mixed item heights in variable lazy list, got $heights", heights.size >= 2)
  }

  @Test
  fun `flex spacer, scroll preservation on state rebuild, password input submit, and enriched accessibility work`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val counter = VasdkMutableState(0)
    val scrollHost = VasdkHostView(context)
    scrollHost.bindState(counter) { c, _ ->
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().height(200f)) {
        scrollColumn(
          modifier = VasdkModifier.Empty.fillMaxWidth().height(150f).semantics("List", "tagged_scroll"),
          spacingDp = 8f,
        ) {
          repeat(25) { idx ->
            text("Item $idx ($c)", modifier = VasdkModifier.Empty.fillMaxWidth().height(32f))
          }
        }
        button("Inc $c", modifier = VasdkModifier.Empty.semantics("Inc", "inc_btn")) {
          counter.update { it + 1 }
        }
      }
    }

    val wSpec = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
    val hSpec = View.MeasureSpec.makeMeasureSpec(220, View.MeasureSpec.EXACTLY)
    scrollHost.measure(wSpec, hSpec)
    scrollHost.layout(0, 0, 400, 220)

    // Scroll down via touch drag
    scrollHost.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 100f, 120f, 0))
    scrollHost.dispatchTouchEvent(MotionEvent.obtain(0, 16, MotionEvent.ACTION_MOVE, 100f, 20f, 0))
    scrollHost.dispatchTouchEvent(MotionEvent.obtain(0, 32, MotionEvent.ACTION_UP, 100f, 20f, 0))
    val scrolledBefore = (scrollHost.findNodeByTag("tagged_scroll") as VasdkScrollable).scrollOffsetPx
    assertTrue("Expected scrollOffsetPx > 0, got $scrolledBefore", scrolledBefore > 0)

    // Trigger bindState rebuild and re-measure
    counter.set(1)
    scrollHost.measure(wSpec, hSpec)
    scrollHost.layout(0, 0, 400, 220)
    val scrolledAfter = (scrollHost.findNodeByTag("tagged_scroll") as VasdkScrollable).scrollOffsetPx
    assertEquals(scrolledBefore, scrolledAfter)

    // Flex spacer, password input, submit, switch a11y, and bound-preserving slider drag
    val pwd = VasdkMutableState("")
    var submitted: String? = null
    val sliderVal = VasdkMutableState(0.2f)
    val formHost = VasdkHostView(context)
    formHost.bindState(pwd) { currentPwd, _ ->
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().padding(8f)) {
        row(VasdkModifier.Empty.fillMaxWidth()) {
          text("Left", modifier = VasdkModifier.Empty.semantics("Left", "row_left"))
          spacer(modifier = VasdkModifier.Empty.weight(1f))
          text("Right", modifier = VasdkModifier.Empty.semantics("Right", "row_right"))
        }
        switch(true, modifier = VasdkModifier.Empty.semantics("Auto", "form_switch")) {}
        slider(sliderVal.value, modifier = VasdkModifier.Empty.fillMaxWidth().semantics("Vol", "form_slider")) {
          sliderVal.set(it)
        }
        textInput(
          value = currentPwd,
          placeholder = "Secret",
          isPassword = true,
          onSubmit = { submitted = it },
          modifier = VasdkModifier.Empty.fillMaxWidth().semantics("Password", "pwd_input"),
        ) {
          pwd.set(it)
        }
      }
    }

    formHost.measure(wSpec, View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.AT_MOST))
    formHost.layout(0, 0, 400, formHost.measuredHeight)

    val rightNode = formHost.findNodeByTag("row_right")!!
    val leftNode = formHost.findNodeByTag("row_left")!!
    assertTrue("Flex spacer should push Right near far edge", rightNode.bounds.left > leftNode.bounds.right + 100)

    // Focus password input, enter chars, verify masked a11y & submit via IME action
    val pwdNode = formHost.findNodeByTag("pwd_input")!!
    val px = (pwdNode.bounds.left + pwdNode.bounds.right) / 2f
    val py = (pwdNode.bounds.top + pwdNode.bounds.bottom) / 2f
    formHost.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, px, py, 0))
    formHost.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, px, py, 0))
    val edInfo = android.view.inputmethod.EditorInfo()
    val ic = formHost.onCreateInputConnection(edInfo)!!
    assertTrue((edInfo.inputType and android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0)
    ic.commitText("pass", 1)
    assertEquals("pass", pwd.value)

    formHost.measure(wSpec, View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.AT_MOST))
    formHost.layout(0, 0, 400, formHost.measuredHeight)
    val semanticsOut = mutableListOf<String>()
    formHost.findNodeByTag("pwd_input")!!.let { n ->
      val maskedOnly = VasdkTextInput("pass", "Secret", {}, isPassword = true)
      maskedOnly.collectSemantics(semanticsOut)
    }
    assertEquals("\u2022\u2022\u2022\u2022", semanticsOut.first())

    ic.performEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
    assertEquals("pass", submitted)

    // Check enriched AccessibilityNodeInfo for switch and text input
    val provider = formHost.accessibilityNodeProvider
    val hostA11y = provider.createAccessibilityNodeInfo(-1)!!
    val childInfos = (1..hostA11y.childCount).mapNotNull { id -> provider.createAccessibilityNodeInfo(id) }
    val switchInfo = childInfos.first { it.isCheckable }
    assertTrue(switchInfo.isChecked)
    val editableInfo = childInfos.first { it.isEditable }
    assertEquals("\u2022\u2022\u2022\u2022", editableInfo.text.toString())
  }

  @Test
  fun `checkbox, radio, chip, segmented control, tabs, flow row, grid, dialog, snackbar, gestures, and animation specs work`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    var checked = false
    var radioIdx = 0
    var chipSelected = false
    var segIdx = 0
    var tabIdx = 0
    var expanded = false
    var dialogConfirmed = false
    var snackbarActioned = false
    var longClicked = false
    var doubleClicked = false

    val host = VasdkHostView(context)
    host.setContent {
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().padding(8f)) {
        row {
          checkbox(checked, "Agree", VasdkModifier.Empty.semantics("Agree", "chk_agree")) { checked = it }
          radioButton(radioIdx == 0, "Opt A", VasdkModifier.Empty.semantics("Opt A", "rad_a")) { radioIdx = 0 }
          chip("Filter", chipSelected, VasdkModifier.Empty.semantics("Filter", "chip_1")) { chipSelected = !chipSelected }
        }
        segmentedControl(listOf("Day", "Week"), segIdx, VasdkModifier.Empty.fillMaxWidth().semantics("Seg", "seg_ctrl")) { segIdx = it }
        tabs(listOf("Overview", "Logs"), tabIdx, VasdkModifier.Empty.fillMaxWidth().semantics("Tabs", "tab_bar")) { tabIdx = it }
        flowRow(modifier = VasdkModifier.Empty.fillMaxWidth()) {
          repeat(6) { i ->
            badge("Tag-$i", modifier = VasdkModifier.Empty.width(90f).semantics("Tag $i", "flow_$i"))
          }
        }
        grid(columns = 2, modifier = VasdkModifier.Empty.fillMaxWidth()) {
          repeat(4) { i ->
            text("Cell $i", modifier = VasdkModifier.Empty.semantics("Cell $i", "grid_$i"))
          }
        }
        expandablePanel(
          title = "Advanced",
          expanded = expanded,
          onToggle = { expanded = !expanded },
          modifier = VasdkModifier.Empty.fillMaxWidth().semantics("Panel", "exp_panel"),
        ) {
          text("Hidden Detail", modifier = VasdkModifier.Empty.semantics("Detail", "exp_detail"))
        }
        snackbar("Saved item", actionLabel = "UNDO", onAction = { snackbarActioned = true })
        button(
          "Gesture Target",
          modifier = VasdkModifier.Empty
            .alpha(0.9f)
            .scale(1.05f)
            .rotation(2f)
            .translation(1f, 1f)
            .semantics("Gesture", "gesture_btn")
            .longClickable { longClicked = true }
            .doubleClickable { doubleClicked = true },
        ) {}
      }
    }

    host.measure(
      View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.AT_MOST),
    )
    host.layout(0, 0, 360, host.measuredHeight)
    val bmp = Bitmap.createBitmap(360, host.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    host.draw(Canvas(bmp))

    // FlowRow should wrap item 4 onto a lower line than item 0
    assertTrue(host.findNodeByTag("flow_4")!!.bounds.top > host.findNodeByTag("flow_0")!!.bounds.top)
    // Grid column 0 and column 1 sit side by side
    assertTrue(host.findNodeByTag("grid_1")!!.bounds.left > host.findNodeByTag("grid_0")!!.bounds.left)
    assertEquals(host.findNodeByTag("grid_0")!!.bounds.top, host.findNodeByTag("grid_1")!!.bounds.top)

    fun clickTag(tag: String) {
      val n = host.findNodeByTag(tag)!!
      val cx = (n.bounds.left + n.bounds.right) / 2f
      val cy = (n.bounds.top + n.bounds.bottom) / 2f
      host.dispatchTouchEvent(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, cx, cy, 0))
      host.dispatchTouchEvent(MotionEvent.obtain(0L, 10L, MotionEvent.ACTION_UP, cx, cy, 0))
    }

    clickTag("chk_agree")
    assertTrue(checked)
    clickTag("chip_1")
    assertTrue(chipSelected)
    clickTag("seg_ctrl_1")
    assertEquals(1, segIdx)
    clickTag("tab_bar_1")
    assertEquals(1, tabIdx)
    clickTag("exp_panel_header")
    assertTrue(expanded)
    clickTag("vasdk_snackbar_action")
    assertTrue(snackbarActioned)

    // Gesture target: double-tap then long-tap
    val gNode = host.findNodeByTag("gesture_btn")!!
    val gx = (gNode.bounds.left + gNode.bounds.right) / 2f
    val gy = (gNode.bounds.top + gNode.bounds.bottom) / 2f
    host.dispatchTouchEvent(MotionEvent.obtain(100L, 100L, MotionEvent.ACTION_DOWN, gx, gy, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(100L, 110L, MotionEvent.ACTION_UP, gx, gy, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(180L, 180L, MotionEvent.ACTION_DOWN, gx, gy, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(180L, 190L, MotionEvent.ACTION_UP, gx, gy, 0))
    assertTrue(doubleClicked)

    host.dispatchTouchEvent(MotionEvent.obtain(500L, 500L, MotionEvent.ACTION_DOWN, gx, gy, 0))
    org.robolectric.shadows.ShadowLooper.idleMainLooper(
      android.view.ViewConfiguration.getLongPressTimeout().toLong() + 100L,
      java.util.concurrent.TimeUnit.MILLISECONDS,
    )
    host.dispatchTouchEvent(MotionEvent.obtain(500L, 1200L, MotionEvent.ACTION_UP, gx, gy, 0))
    assertTrue(longClicked)

    // Dialog overlay
    val dialogHost = VasdkHostView(context)
    dialogHost.setContent {
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().height(400f)) {
        dialog(title = "Confirm", message = "Proceed?", onConfirm = { dialogConfirmed = true })
      }
    }
    dialogHost.measure(
      View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
    )
    dialogHost.layout(0, 0, 360, 400)
    dialogHost.draw(Canvas(Bitmap.createBitmap(360, 400, Bitmap.Config.ARGB_8888)))
    val okBtn = dialogHost.findNodeByTag("vasdk_dialog_confirm")!!
    val okX = (okBtn.bounds.left + okBtn.bounds.right) / 2f
    val okY = (okBtn.bounds.top + okBtn.bounds.bottom) / 2f
    dialogHost.dispatchTouchEvent(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, okX, okY, 0))
    dialogHost.dispatchTouchEvent(MotionEvent.obtain(0L, 10L, MotionEvent.ACTION_UP, okX, okY, 0))
    assertTrue(dialogConfirmed)

    // Input maxLength + animation spec curves + reduced motion
    var limited = ""
    val capped = VasdkTextInput("", onValueChange = { limited = it }, maxLength = 4)
    capped.commitText("valdevra")
    assertEquals("vald", limited)

    val spring = VasdkAnimationSpec.SpringSpec()
    assertEquals(0f, spring.evaluate(0f), 0.001f)
    assertEquals(1f, spring.evaluate(1f), 0.001f)
    val decay = VasdkAnimationSpec.DecaySpec()
    assertTrue(decay.evaluate(0.5f) in 0.5f..1f)
    val animTarget = VasdkMutableState(0f)
    VasdkAnimationEngine.animateFloat(0f, 100f, spring, animTarget, reducedMotion = true)
    assertEquals(100f, animTarget.value, 0.001f)
  }

  @Test
  fun `phase 2 modifiers, composition locals, memo store, scrollRow, and new UI components work cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val accentLocal = VasdkCompositionLocal { "default" }
    val memoStore = VasdkMemoStore()
    var memoBuilds = 0
    val firstMemo = memoStore.remember("card", 1, "a") {
      memoBuilds++
      VasdkText("Memo 1")
    }
    val secondMemo = memoStore.remember("card", 1, "a") {
      memoBuilds++
      VasdkText("Memo 1 again")
    }
    assertEquals(firstMemo, secondMemo)
    assertEquals(1, memoBuilds)
    memoStore.remember("card", 2, "a") {
      memoBuilds++
      VasdkText("Memo 2")
    }
    assertEquals(2, memoBuilds)

    val providedValue = VasdkLocalProvider.provide(accentLocal provides "emerald") {
      accentLocal.current
    }
    assertEquals("emerald", providedValue)
    assertEquals("default", accentLocal.current)

    var offsetClicked = false
    var iconClicked = false
    var fabClicked = false
    var currentRating = 2
    var navIndex = 0
    var sheetDismissed = false
    val counter = VasdkMutableState(0)

    val host = VasdkHostView(context)
    host.bindState(counter) { tick, theme ->
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().padding(8f)) {
        annotatedText(
          spans = listOf(
            VasdkTextSpan("VASDK ", bold = true, color = theme.colors.primary),
            VasdkTextSpan("SDK", italic = true, underline = true),
          ),
          modifier = VasdkModifier.Empty.semantics("Rich", "rich_txt"),
        )
        row(spacingDp = 8f) {
          iconButton("★", modifier = VasdkModifier.Empty.clipCircle().semantics("Star", "icon_btn")) {
            iconClicked = true
          }
          fab(glyph = "+", label = "Create", modifier = VasdkModifier.Empty.semantics("FAB", "fab_btn")) {
            fabClicked = true
          }
        }
        ratingBar(currentRating, maxStars = 5, modifier = VasdkModifier.Empty.semantics("Rate", "rating_bar")) {
          currentRating = it
        }
        box(
          modifier = VasdkModifier.Empty
            .width(120f)
            .aspectRatio(2f)
            .background(theme.colors.surfaceVariant)
            .shadow(4f)
            .clipRounded(10f)
            .semantics("Aspect", "aspect_box"),
        ) {
          button(
            "Shifted $tick",
            modifier = VasdkModifier.Empty
              .offset(xDp = 40f, yDp = 0f)
              .semantics("Shifted", "shifted_btn"),
          ) {
            offsetClicked = true
          }
        }
        scrollRow(
          modifier = VasdkModifier.Empty.fillMaxWidth().height(56f).semantics("Horizontal", "h_scroll"),
          spacingDp = 8f,
        ) {
          repeat(12) { idx ->
            badge("Item-$idx", modifier = VasdkModifier.Empty.width(80f))
          }
        }
        navigationBar(
          items = listOf(VasdkNavItem("Home", "H"), VasdkNavItem("Stats", "S"), VasdkNavItem("Tools", "T")),
          selectedIndex = navIndex,
          modifier = VasdkModifier.Empty.fillMaxWidth().semantics("Nav", "nav_bar"),
        ) { navIndex = it }
      }
    }

    val wSpec = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
    val hSpec = View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.AT_MOST)
    host.measure(wSpec, hSpec)
    host.layout(0, 0, 400, host.measuredHeight)
    host.draw(Canvas(Bitmap.createBitmap(400, host.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)))

    val aspectBox = host.findNodeByTag("aspect_box")!!
    assertEquals(aspectBox.bounds.width, aspectBox.bounds.height * 2)

    val iconBtn = host.findNodeByTag("icon_btn")!!
    host.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, (iconBtn.bounds.left + iconBtn.bounds.right) / 2f, (iconBtn.bounds.top + iconBtn.bounds.bottom) / 2f, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, (iconBtn.bounds.left + iconBtn.bounds.right) / 2f, (iconBtn.bounds.top + iconBtn.bounds.bottom) / 2f, 0))
    assertTrue(iconClicked)

    val fabBtn = host.findNodeByTag("fab_btn")!!
    host.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, (fabBtn.bounds.left + fabBtn.bounds.right) / 2f, (fabBtn.bounds.top + fabBtn.bounds.bottom) / 2f, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, (fabBtn.bounds.left + fabBtn.bounds.right) / 2f, (fabBtn.bounds.top + fabBtn.bounds.bottom) / 2f, 0))
    assertTrue(fabClicked)

    val ratingNode = host.findNodeByTag("rating_bar")!!
    val star4X = ratingNode.bounds.left + ratingNode.bounds.width * 0.72f
    val starY = (ratingNode.bounds.top + ratingNode.bounds.bottom) / 2f
    host.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, star4X, starY, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, star4X, starY, 0))
    assertEquals(4, currentRating)

    val navItem2 = host.findNodeByTag("nav_bar_2")!!
    host.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, (navItem2.bounds.left + navItem2.bounds.right) / 2f, (navItem2.bounds.top + navItem2.bounds.bottom) / 2f, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, (navItem2.bounds.left + navItem2.bounds.right) / 2f, (navItem2.bounds.top + navItem2.bounds.bottom) / 2f, 0))
    assertEquals(2, navIndex)

    // Shifted hitTest: tap at unshifted center vs offset center (+40dp)
    val shiftedBtn = host.findNodeByTag("shifted_btn")!!
    val shiftPx = 40f * context.resources.displayMetrics.density
    val sx = (shiftedBtn.bounds.left + shiftedBtn.bounds.right) / 2f + shiftPx
    val sy = (shiftedBtn.bounds.top + shiftedBtn.bounds.bottom) / 2f
    host.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, sx, sy, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, sx, sy, 0))
    assertTrue("Expected shifted offset button click at translated position", offsetClicked)

    // Horizontal scrollRow drag + bindState offset preservation
    val hScroll = host.findNodeByTag("h_scroll") as VasdkScrollRow
    assertTrue(hScroll.maxScrollPx > 0)
    val hx = (hScroll.bounds.left + hScroll.bounds.right) / 2f
    val hy = (hScroll.bounds.top + hScroll.bounds.bottom) / 2f
    host.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, hx, hy, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 16, MotionEvent.ACTION_MOVE, hx - 120f, hy, 0))
    host.dispatchTouchEvent(MotionEvent.obtain(0, 32, MotionEvent.ACTION_UP, hx - 120f, hy, 0))
    val hOffsetBefore = hScroll.scrollOffsetPx
    assertTrue(hOffsetBefore > 0)

    counter.set(1)
    host.measure(wSpec, hSpec)
    host.layout(0, 0, 400, host.measuredHeight)
    assertEquals(hOffsetBefore, (host.findNodeByTag("h_scroll") as VasdkScrollRow).scrollOffsetPx)

    // Bottom sheet scrim dismiss
    val sheetHost = VasdkHostView(context)
    sheetHost.setContent {
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().height(400f)) {
        bottomSheet(title = "Options", onDismiss = { sheetDismissed = true }) {
          text("Sheet content")
        }
      }
    }
    sheetHost.measure(wSpec, View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY))
    sheetHost.layout(0, 0, 400, 400)
    sheetHost.draw(Canvas(Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)))
    sheetHost.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 20f, 20f, 0))
    sheetHost.dispatchTouchEvent(MotionEvent.obtain(0, 10, MotionEvent.ACTION_UP, 20f, 20f, 0))
    assertTrue(sheetDismissed)
  }

  @Test
  fun `dialog and bottom sheet block interior scrim dismiss while offset slider and scroll column stay interactive`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val wSpec = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
    val hSpec = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)

    // Dialog: tapping card body does NOT dismiss; tapping outer scrim DOES dismiss
    var dialogDismissed = false
    val dialogHost = VasdkHostView(context)
    dialogHost.setContent {
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().height(400f)) {
        dialog(
          title = "Notice",
          message = "Tap card vs scrim",
          onConfirm = {},
          onDismiss = { dialogDismissed = true },
        )
      }
    }
    dialogHost.measure(wSpec, hSpec)
    dialogHost.layout(0, 0, 400, 400)
    // Center of screen is inside the dialog card
    dialogHost.dispatchTouchEvent(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 200f, 200f, 0))
    dialogHost.dispatchTouchEvent(MotionEvent.obtain(0L, 10L, MotionEvent.ACTION_UP, 200f, 200f, 0))
    assertTrue("Tapping inside dialog card should not dismiss", !dialogDismissed)
    // Top-left corner is outside card on scrim
    dialogHost.dispatchTouchEvent(MotionEvent.obtain(20L, 20L, MotionEvent.ACTION_DOWN, 12f, 12f, 0))
    dialogHost.dispatchTouchEvent(MotionEvent.obtain(20L, 30L, MotionEvent.ACTION_UP, 12f, 12f, 0))
    assertTrue("Tapping dialog scrim should dismiss", dialogDismissed)

    // BottomSheet: tapping drag-handle / body strip near bottom does NOT dismiss; tapping top scrim DOES dismiss
    var sheetDismissed = false
    val sheetHost = VasdkHostView(context)
    sheetHost.setContent {
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().height(400f)) {
        bottomSheet(title = "Sheet", onDismiss = { sheetDismissed = true }) {
          text("Line 1")
          text("Line 2")
        }
      }
    }
    sheetHost.measure(wSpec, hSpec)
    sheetHost.layout(0, 0, 400, 400)
    // Bottom center is inside sheet body / handle area
    sheetHost.dispatchTouchEvent(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 200f, 360f, 0))
    sheetHost.dispatchTouchEvent(MotionEvent.obtain(0L, 10L, MotionEvent.ACTION_UP, 200f, 360f, 0))
    assertTrue("Tapping inside bottom sheet should not dismiss", !sheetDismissed)
    // Top scrim area dismisses
    sheetHost.dispatchTouchEvent(MotionEvent.obtain(20L, 20L, MotionEvent.ACTION_DOWN, 20f, 20f, 0))
    sheetHost.dispatchTouchEvent(MotionEvent.obtain(20L, 30L, MotionEvent.ACTION_UP, 20f, 20f, 0))
    assertTrue("Tapping bottom sheet scrim should dismiss", sheetDismissed)

    // Offset VasdkSlider + offset VasdkScrollColumn + DSL textInput maxLength + VasdkAnimator reducedMotion
    var sliderVal = 0.1f
    var typed = ""
    val offsetHost = VasdkHostView(context)
    offsetHost.setContent {
      vasdkUi(VasdkModifier.Empty.fillMaxWidth().height(500f).padding(8f)) {
        slider(
          value = sliderVal,
          modifier = VasdkModifier.Empty.width(200f).offset(xDp = 40f, yDp = 20f).semantics("Slider", "off_slider"),
        ) { sliderVal = it }
        textInput(
          value = typed,
          maxLength = 3,
          modifier = VasdkModifier.Empty.fillMaxWidth().semantics("Capped", "dsl_capped"),
        ) { typed = it }
        scrollColumn(
          modifier = VasdkModifier.Empty.width(200f).height(120f).offset(xDp = 30f, yDp = 16f).semantics("OffScroll", "off_scroll"),
          spacingDp = 8f,
        ) {
          repeat(15) { idx ->
            text("Row $idx", modifier = VasdkModifier.Empty.fillMaxWidth().height(28f))
          }
        }
      }
    }
    offsetHost.measure(wSpec, View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY))
    offsetHost.layout(0, 0, 400, 500)

    val density = context.resources.displayMetrics.density
    val offSlider = offsetHost.findNodeByTag("off_slider")!!
    val slStartX = offSlider.bounds.left + 40f * density + offSlider.bounds.width * 0.1f
    val slEndX = offSlider.bounds.left + 40f * density + offSlider.bounds.width * 0.85f
    val slY = (offSlider.bounds.top + offSlider.bounds.bottom) / 2f + 20f * density
    offsetHost.dispatchTouchEvent(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, slStartX, slY, 0))
    offsetHost.dispatchTouchEvent(MotionEvent.obtain(0L, 12L, MotionEvent.ACTION_MOVE, slEndX, slY, 0))
    offsetHost.dispatchTouchEvent(MotionEvent.obtain(0L, 24L, MotionEvent.ACTION_UP, slEndX, slY, 0))
    assertTrue("Expected offset slider drag >= 0.75, got $sliderVal", sliderVal >= 0.75f)

    val offScroll = offsetHost.findNodeByTag("off_scroll")!!
    val scX = (offScroll.bounds.left + offScroll.bounds.right) / 2f + 30f * density
    val scY = (offScroll.bounds.top + offScroll.bounds.bottom) / 2f + 16f * density
    offsetHost.dispatchTouchEvent(MotionEvent.obtain(40L, 40L, MotionEvent.ACTION_DOWN, scX, scY, 0))
    offsetHost.dispatchTouchEvent(MotionEvent.obtain(40L, 56L, MotionEvent.ACTION_MOVE, scX, scY - 80f, 0))
    offsetHost.dispatchTouchEvent(MotionEvent.obtain(40L, 72L, MotionEvent.ACTION_UP, scX, scY - 80f, 0))
    assertTrue((offScroll as VasdkScrollable).scrollOffsetPx > 0)

    val cappedDsl = offsetHost.findNodeByTag("dsl_capped") as VasdkTextInput
    cappedDsl.commitText("abcdef")
    assertEquals("abc", typed)

    val animState = VasdkMutableState(0f)
    VasdkAnimator.animateFloat(from = 0f, to = 50f, target = animState, reducedMotion = true)
    assertEquals(50f, animState.value, 0.001f)
  }
}

