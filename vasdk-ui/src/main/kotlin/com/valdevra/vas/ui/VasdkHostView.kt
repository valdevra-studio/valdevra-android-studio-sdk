package com.valdevra.vas.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.OverScroller
import com.valdevra.vas.concurrency.VasdkDispatchers
import com.valdevra.vas.concurrency.VasdkObservable
import com.valdevra.vas.core.VasdkCompositeDisposable
import com.valdevra.vas.core.VasdkDiagnostics
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Native Android View host that mounts, measures, lays out, renders, and dispatches
 * touch, fling, IME soft-keyboard, and accessibility interactions for an independent VasdkNode tree.
 */
class VasdkHostView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : View(context, attrs) {

  private var theme: VasdkTheme = VasdkTheme.fromContext(context)
  private var treeBuilder: ((VasdkTheme) -> VasdkNode)? = null
  private var rootNode: VasdkNode? = null
  private var pressedNode: VasdkNode? = null
  private var activeScrollNode: VasdkScrollable? = null
  private var flingingScrollNode: VasdkScrollable? = null
  private var activeDragNode: VasdkDraggable? = null
  private var activeDragTag: String? = null
  private var focusedNode: VasdkFocusable? = null
  private var focusedTag: String? = null
  private var downX = 0f
  private var downY = 0f
  private var lastTouchX = 0f
  private var lastTouchY = 0f
  private var isDraggingScroll = false
  private var longPressFired = false
  private var lastTapUpTimeMs = 0L
  private var lastTapX = 0f
  private var lastTapY = 0f
  private var bindings = VasdkCompositeDisposable()

  private val overScroller = OverScroller(context)
  private val viewConfig = ViewConfiguration.get(context)
  private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
  private var velocityTracker: VelocityTracker? = null
  private val longPressCallback = Runnable {
    val target = pressedNode
    if (target != null && !isDraggingScroll && target.modifier.onLongClick != null) {
      longPressFired = true
      target.isPressed = false
      target.modifier.onLongClick?.invoke()
      invalidate()
    }
  }

  private val a11yProvider = object : AccessibilityNodeProvider() {
    @Suppress("DEPRECATION")
    override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? {
      if (virtualViewId == HOST_VIEW_ID) {
        val info = AccessibilityNodeInfo.obtain(this@VasdkHostView)
        onInitializeAccessibilityNodeInfo(info)
        val semanticsNodes = collectSemanticsNodes()
        semanticsNodes.indices.forEach { idx ->
          info.addChild(this@VasdkHostView, idx + 1)
        }
        return info
      }
      val semanticsNodes = collectSemanticsNodes()
      val node = semanticsNodes.getOrNull(virtualViewId - 1) ?: return null
      val info = AccessibilityNodeInfo.obtain(this@VasdkHostView, virtualViewId)
      info.packageName = context.packageName
      info.className = node::class.java.name
      val outDesc = mutableListOf<String>()
      node.modifier.contentDescription?.let { outDesc.add(it) }
      if (outDesc.isEmpty()) node.collectSemantics(outDesc)
      info.contentDescription = outDesc.firstOrNull() ?: node.modifier.testTag
      info.isClickable = node.modifier.onClick != null
      info.isFocusable = node is VasdkFocusable || node.modifier.onClick != null
      if (node is VasdkSwitch) {
        info.isCheckable = true
        info.isChecked = node.checked
      } else if (node is VasdkCheckable) {
        info.isCheckable = true
        info.isChecked = node.isCheckedState
      }
      if (node is VasdkTextEditable) {
        info.isEditable = true
        info.text = if (node.isPasswordInput) {
          "\u2022".repeat(node.currentText.length)
        } else {
          node.currentText
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && node is VasdkTextInput && node.value.isEmpty() && node.placeholder.isNotEmpty()) {
          info.hintText = node.placeholder
        }
      }
      val rect = Rect(node.bounds.left, node.bounds.top, node.bounds.right, node.bounds.bottom)
      info.setBoundsInParent(rect)
      if (node.modifier.onClick != null) {
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
      }
      return info
    }

    override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
      if (virtualViewId == HOST_VIEW_ID) {
        return performAccessibilityAction(action, arguments)
      }
      val node = collectSemanticsNodes().getOrNull(virtualViewId - 1) ?: return false
      if (action == AccessibilityNodeInfo.ACTION_CLICK && node.modifier.onClick != null) {
        node.modifier.onClick?.invoke()
        return true
      }
      return false
    }
  }

  init {
    isClickable = true
    isFocusable = true
    isFocusableInTouchMode = true
  }

  fun setTheme(newTheme: VasdkTheme) {
    if (theme != newTheme) {
      theme = newTheme
      rebuildAndInvalidate()
    }
  }

  fun setContent(builder: (VasdkTheme) -> VasdkNode) {
    treeBuilder = builder
    rebuildAndInvalidate()
  }

  fun <T> bindState(observable: VasdkObservable<T>, builder: (T, VasdkTheme) -> VasdkNode) {
    bindings.dispose()
    bindings = VasdkCompositeDisposable()
    val disposable = observable.observe(notifyImmediately = true) { state ->
      VasdkDispatchers.main.dispatch {
        treeBuilder = { currentTheme -> builder(state, currentTheme) }
        rebuildAndInvalidate()
      }
    }
    bindings.add(disposable)
  }

  fun findNodeByTag(tag: String): VasdkNode? = rootNode?.findByTag(tag)

  fun inspectTree(): String = rootNode?.dumpTree() ?: "<empty VasdkHostView>"

  private fun collectTaggedScrollOffsets(node: VasdkNode?, out: MutableMap<String, Int>) {
    if (node == null) return
    val tag = node.modifier.testTag
    if (tag != null && node is VasdkScrollable) {
      out[tag] = node.scrollOffsetPx
    }
    for (child in node.children) {
      collectTaggedScrollOffsets(child, out)
    }
  }

  private fun rebuildAndInvalidate() {
    val previousRoot = rootNode
    val previousDragNode = activeDragNode as? VasdkNode
    val savedScrolls = mutableMapOf<String, Int>()
    collectTaggedScrollOffsets(previousRoot, savedScrolls)

    val built = treeBuilder?.invoke(theme)
    rootNode = built

    if (built != null && savedScrolls.isNotEmpty()) {
      savedScrolls.forEach { (tag, offset) ->
        when (val target = built.findByTag(tag)) {
          is VasdkScrollColumn -> target.restoreScrollOffsetPx(offset)
          is VasdkScrollRow -> target.restoreScrollOffsetPx(offset)
          is VasdkLazyColumn -> target.restoreScrollOffsetPx(offset)
        }
      }
    }

    val savedDragTag = activeDragTag
    if (built != null && savedDragTag != null) {
      val reboundDrag = built.findByTag(savedDragTag) as? VasdkDraggable
      if (reboundDrag != null) {
        (reboundDrag as? VasdkSlider)?.apply {
          setDragging(true)
          if (previousDragNode != null && previousDragNode.bounds.width > 0) {
            copyLayoutFrom(previousDragNode)
          }
        }
        activeDragNode = reboundDrag
      }
    }

    val savedFocusTag = focusedTag
    if (built != null && savedFocusTag != null) {
      val rebound = built.findByTag(savedFocusTag) as? VasdkFocusable
      if (rebound != null) {
        rebound.isFocused = true
        focusedNode = rebound
      }
    }
    requestLayout()
    invalidate()
  }

  private fun findNearestScrollable(root: VasdkNode, x: Float, y: Float): VasdkScrollable? {
    val localX = root.toLocalX(x)
    val localY = root.toLocalY(y)
    if (!root.containsLocalPoint(localX, localY)) return null
    for (i in root.children.indices.reversed()) {
      val nested = findNearestScrollable(root.children[i], localX, localY)
      if (nested != null) return nested
    }
    return root as? VasdkScrollable
  }

  private fun accumulatedOffsetOf(
    root: VasdkNode,
    target: VasdkNode,
    accX: Float = 0f,
    accY: Float = 0f,
  ): Pair<Float, Float>? {
    val nextX = accX + root.offsetXPx()
    val nextY = accY + root.offsetYPx()
    if (root === target) return nextX to nextY
    for (child in root.children) {
      val found = accumulatedOffsetOf(child, target, nextX, nextY)
      if (found != null) return found
    }
    return null
  }

  private fun collectSemanticsNodes(): List<VasdkNode> {
    val result = mutableListOf<VasdkNode>()
    fun walk(node: VasdkNode) {
      if (node.modifier.testTag != null || node.modifier.contentDescription != null || node.modifier.onClick != null || node is VasdkFocusable) {
        result.add(node)
      }
      for (child in node.children) {
        walk(child)
      }
    }
    rootNode?.let { walk(it) }
    return result
  }

  override fun onCheckIsTextEditor(): Boolean = focusedNode is VasdkTextEditable

  override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
    val editable = focusedNode as? VasdkTextEditable ?: return null
    outAttrs.inputType = if (editable.isPasswordInput) {
      InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    } else {
      InputType.TYPE_CLASS_TEXT
    }
    outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
    return object : BaseInputConnection(this, false) {
      override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        val currentEditable = focusedNode as? VasdkTextEditable ?: return false
        if (!text.isNullOrEmpty()) {
          currentEditable.commitText(text)
          invalidate()
        }
        return true
      }

      override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        val currentEditable = focusedNode as? VasdkTextEditable ?: return false
        if (beforeLength > 0) {
          currentEditable.deleteBackward(beforeLength)
          invalidate()
        }
        return true
      }

      override fun performEditorAction(actionCode: Int): Boolean {
        val currentEditable = focusedNode as? VasdkTextEditable ?: return false
        if (actionCode == EditorInfo.IME_ACTION_DONE ||
          actionCode == EditorInfo.IME_ACTION_GO ||
          actionCode == EditorInfo.IME_ACTION_SEND ||
          actionCode == EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
          currentEditable.submit()
          invalidate()
          return true
        }
        return super.performEditorAction(actionCode)
      }

      override fun sendKeyEvent(event: android.view.KeyEvent): Boolean {
        val currentEditable = focusedNode as? VasdkTextEditable
        if (currentEditable != null && currentEditable.onKeyEvent(event)) {
          invalidate()
          return true
        }
        return super.sendKeyEvent(event)
      }
    }
  }

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    val node = rootNode
    if (node == null) {
      setMeasuredDimension(
        resolveSize(0, widthMeasureSpec),
        resolveSize(0, heightMeasureSpec),
      )
      return
    }

    val wMode = MeasureSpec.getMode(widthMeasureSpec)
    val wSize = MeasureSpec.getSize(widthMeasureSpec)
    val hMode = MeasureSpec.getMode(heightMeasureSpec)
    val hSize = MeasureSpec.getSize(heightMeasureSpec)

    val constraints = VasdkConstraints(
      minWidthPx = if (wMode == MeasureSpec.EXACTLY) wSize else 0,
      maxWidthPx = if (wMode == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else wSize,
      minHeightPx = if (hMode == MeasureSpec.EXACTLY) hSize else 0,
      maxHeightPx = if (hMode == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else hSize,
    )

    val density = resources.displayMetrics.density
    val fontScale = resources.configuration.fontScale
    val measured = VasdkDiagnostics.measure("vasdk_ui.measure") {
      node.measure(constraints, density, fontScale)
    }

    setMeasuredDimension(
      resolveSize(measured.widthPx, widthMeasureSpec),
      resolveSize(measured.heightPx, heightMeasureSpec),
    )
  }

  override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
    super.onLayout(changed, left, top, right, bottom)
    val node = rootNode ?: return
    val density = resources.displayMetrics.density
    node.layout(0, 0, right - left, bottom - top, density)
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val node = rootNode ?: return
    val density = resources.displayMetrics.density
    val fontScale = resources.configuration.fontScale
    VasdkDiagnostics.measure("vasdk_ui.draw") {
      node.draw(canvas, theme, density, fontScale)
    }
  }

  override fun computeScroll() {
    if (overScroller.computeScrollOffset()) {
      val scroller = flingingScrollNode
      if (scroller != null) {
        val target = if (scroller.isHorizontal) overScroller.currX else overScroller.currY
        if (target != scroller.scrollOffsetPx) {
          scroller.scrollTo(target)
          scroller.relayoutAfterScroll(resources.displayMetrics.density, resources.configuration.fontScale)
        }
      }
      postInvalidateOnAnimation()
    } else {
      flingingScrollNode = null
    }
  }

  override fun onTouchEvent(event: MotionEvent): Boolean {
    val node = rootNode ?: return super.onTouchEvent(event)
    if (velocityTracker == null) {
      velocityTracker = VelocityTracker.obtain()
    }
    velocityTracker?.addMovement(event)

    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        mainHandler.removeCallbacks(longPressCallback)
        longPressFired = false
        if (!overScroller.isFinished) {
          overScroller.abortAnimation()
        }
        flingingScrollNode = null
        downX = event.x
        downY = event.y
        lastTouchX = event.x
        lastTouchY = event.y
        isDraggingScroll = false
        activeDragNode = null
        activeDragTag = null
        activeScrollNode = findNearestScrollable(node, event.x, event.y)
        val hit = node.hitTest(event.x, event.y)
        pressedNode = hit
        if (hit is VasdkDraggable) {
          activeDragTag = hit.modifier.testTag
          activeDragNode = hit
          val (offX, offY) = accumulatedOffsetOf(node, hit) ?: (0f to 0f)
          hit.onDragStart(event.x - offX, event.y - offY)
          invalidate()
          return true
        }
        if (hit is VasdkFocusable) {
          focusedNode?.isFocused = false
          focusedNode = hit
          focusedTag = hit.modifier.testTag
          hit.isFocused = true
          requestFocus()
          if (hit is VasdkTextEditable) {
            runCatching {
              val imm = context.getSystemService(InputMethodManager::class.java)
              imm?.restartInput(this)
              imm?.showSoftInput(this, 0)
            }
          }
          invalidate()
          return true
        } else if (hit != null) {
          focusedNode?.isFocused = false
          focusedNode = null
          focusedTag = null
          hit.isPressed = true
          if (hit.modifier.onLongClick != null) {
            mainHandler.postDelayed(longPressCallback, ViewConfiguration.getLongPressTimeout().toLong())
          }
          invalidate()
          return true
        }
        return activeScrollNode != null
      }
      MotionEvent.ACTION_MOVE -> {
        val draggable = activeDragNode
        if (draggable != null) {
          val (offX, offY) = (draggable as? VasdkNode)?.let { accumulatedOffsetOf(node, it) } ?: (0f to 0f)
          draggable.onDragMove(event.x - offX, event.y - offY)
          invalidate()
          return true
        }
        val slop = viewConfig.scaledTouchSlop.toFloat()
        val totalDx = event.x - downX
        val totalDy = event.y - downY
        val scroller = activeScrollNode
        val axisSpan = if (scroller?.isHorizontal == true) abs(totalDx) else abs(totalDy)
        if (scroller != null && (isDraggingScroll || axisSpan > slop)) {
          mainHandler.removeCallbacks(longPressCallback)
          isDraggingScroll = true
          pressedNode?.isPressed = false
          pressedNode = null
          val delta = if (scroller.isHorizontal) {
            (lastTouchX - event.x).roundToInt()
          } else {
            (lastTouchY - event.y).roundToInt()
          }
          lastTouchX = event.x
          lastTouchY = event.y
          if (delta != 0 && scroller.scrollBy(delta)) {
            scroller.relayoutAfterScroll(resources.displayMetrics.density, resources.configuration.fontScale)
            invalidate()
          }
          return true
        }
        val active = pressedNode ?: return false
        val touchSlop = 16f * resources.displayMetrics.density
        if (node.hitTest(event.x, event.y) !== active ||
          abs(event.x - downX) > touchSlop ||
          abs(totalDy) > touchSlop
        ) {
          mainHandler.removeCallbacks(longPressCallback)
          active.isPressed = false
          pressedNode = null
          invalidate()
        }
        return true
      }
      MotionEvent.ACTION_UP -> {
        mainHandler.removeCallbacks(longPressCallback)
        val draggable = activeDragNode
        if (draggable != null) {
          draggable.onDragEnd()
          activeDragNode = null
          activeDragTag = null
          pressedNode = null
          recycleVelocityTracker()
          invalidate()
          return true
        }
        val active = pressedNode
        val scroller = activeScrollNode
        val wasDragging = isDraggingScroll
        val wasLongPressed = longPressFired
        pressedNode = null
        activeScrollNode = null
        isDraggingScroll = false
        longPressFired = false

        if (wasDragging && scroller != null && scroller.maxScrollPx > 0) {
          velocityTracker?.computeCurrentVelocity(1000, viewConfig.scaledMaximumFlingVelocity.toFloat())
          if (scroller.isHorizontal) {
            val vx = velocityTracker?.xVelocity ?: 0f
            if (abs(vx) >= viewConfig.scaledMinimumFlingVelocity) {
              flingingScrollNode = scroller
              overScroller.fling(
                scroller.scrollOffsetPx,
                0,
                (-vx).roundToInt(),
                0,
                0,
                scroller.maxScrollPx,
                0,
                0,
              )
              postInvalidateOnAnimation()
            }
          } else {
            val vy = velocityTracker?.yVelocity ?: 0f
            if (abs(vy) >= viewConfig.scaledMinimumFlingVelocity) {
              flingingScrollNode = scroller
              overScroller.fling(
                0,
                scroller.scrollOffsetPx,
                0,
                (-vy).roundToInt(),
                0,
                0,
                0,
                scroller.maxScrollPx,
              )
              postInvalidateOnAnimation()
            }
          }
          recycleVelocityTracker()
          return true
        }

        recycleVelocityTracker()
        if (!wasDragging && !wasLongPressed && active != null) {
          active.isPressed = false
          invalidate()
          if (node.hitTest(event.x, event.y) === active) {
            performClick()
            val dt = event.eventTime - lastTapUpTimeMs
            val doubleTapSlop = viewConfig.scaledDoubleTapSlop.toFloat()
            val withinDoubleTap = lastTapUpTimeMs > 0L &&
              dt in 1..ViewConfiguration.getDoubleTapTimeout().toLong() &&
              abs(event.x - lastTapX) <= doubleTapSlop &&
              abs(event.y - lastTapY) <= doubleTapSlop
            if (withinDoubleTap && active.modifier.onDoubleClick != null) {
              lastTapUpTimeMs = 0L
              active.modifier.onDoubleClick?.invoke()
            } else {
              lastTapUpTimeMs = event.eventTime
              lastTapX = event.x
              lastTapY = event.y
              active.modifier.onClick?.invoke()
            }
          }
          return true
        }
      }
      MotionEvent.ACTION_CANCEL -> {
        mainHandler.removeCallbacks(longPressCallback)
        longPressFired = false
        activeDragNode?.onDragEnd()
        activeDragNode = null
        activeDragTag = null
        pressedNode?.isPressed = false
        pressedNode = null
        activeScrollNode = null
        isDraggingScroll = false
        recycleVelocityTracker()
        invalidate()
      }
    }
    return super.onTouchEvent(event)
  }

  private fun recycleVelocityTracker() {
    velocityTracker?.recycle()
    velocityTracker = null
  }

  override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
    val focused = focusedNode
    if (focused != null && focused.onKeyEvent(event)) {
      invalidate()
      return true
    }
    return super.onKeyDown(keyCode, event)
  }

  override fun performClick(): Boolean {
    return super.performClick()
  }

  override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = a11yProvider

  override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
    super.onInitializeAccessibilityNodeInfo(info)
    val semantics = mutableListOf<String>()
    rootNode?.collectSemantics(semantics)
    if (semantics.isNotEmpty()) {
      info.contentDescription = semantics.joinToString(separator = ", ")
    }
  }

  override fun onDetachedFromWindow() {
    super.onDetachedFromWindow()
    mainHandler.removeCallbacks(longPressCallback)
    overScroller.abortAnimation()
    recycleVelocityTracker()
    bindings.dispose()
  }

  private companion object {
    const val HOST_VIEW_ID = -1
  }
}
