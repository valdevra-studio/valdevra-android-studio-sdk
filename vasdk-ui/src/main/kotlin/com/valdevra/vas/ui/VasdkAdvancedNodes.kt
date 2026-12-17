package com.valdevra.vas.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.KeyEvent
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Capability marker for scrollable native VASDK UI nodes.
 */
interface VasdkScrollable {
  val isHorizontal: Boolean get() = false
  val scrollOffsetPx: Int
  val maxScrollPx: Int
  fun scrollBy(deltaPx: Int): Boolean
  fun scrollTo(offsetPx: Int)
  fun relayoutAfterScroll(density: Float, fontScale: Float)
}

/**
 * Capability marker for focusable/keyboard-interactive native VASDK UI nodes.
 */
interface VasdkFocusable {
  var isFocused: Boolean
  fun onKeyEvent(event: KeyEvent): Boolean
}

/**
 * Capability marker for text-editable nodes accepting Android InputConnection commits & deletions.
 */
interface VasdkTextEditable : VasdkFocusable {
  val currentText: String
  val isPasswordInput: Boolean get() = false
  fun commitText(text: CharSequence)
  fun deleteBackward(count: Int = 1)
  fun submit() {}
}

/**
 * Capability marker for pointer-draggable interactive controls (e.g., sliders).
 */
interface VasdkDraggable {
  fun onDragStart(x: Float, y: Float): Boolean
  fun onDragMove(x: Float, y: Float): Boolean
  fun onDragEnd()
}

enum class VasdkImageScaleMode { FIT, CROP, CENTER }

/**
 * Native Bitmap rendering node supporting FIT, CROP, and CENTER scaling plus rounded clipping.
 */
class VasdkImage(
  val bitmap: Bitmap?,
  val scaleMode: VasdkImageScaleMode = VasdkImageScaleMode.CROP,
  val cornerRadiusDp: Float = 12f,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(modifier) {
  private val clipPath = Path()
  private val drawRect = RectF()
  private val srcRect = Rect()
  private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val bmpW = bitmap?.width ?: 96f.dpToPx(density)
    val bmpH = bitmap?.height ?: 96f.dpToPx(density)
    val w = if (constraints.maxWidthPx != Int.MAX_VALUE) min(bmpW, constraints.maxWidthPx) else bmpW
    val h = if (constraints.maxHeightPx != Int.MAX_VALUE) min(bmpH, constraints.maxHeightPx) else bmpH
    return VasdkSize(w.coerceAtLeast(1), h.coerceAtLeast(1))
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val bmp = bitmap ?: return
    val padL = modifier.padding.leftDp.dpToPxFloat(density)
    val padT = modifier.padding.topDp.dpToPxFloat(density)
    val padR = modifier.padding.rightDp.dpToPxFloat(density)
    val padB = modifier.padding.bottomDp.dpToPxFloat(density)

    drawRect.set(bounds.left + padL, bounds.top + padT, bounds.right - padR, bounds.bottom - padB)
    if (drawRect.width() <= 0f || drawRect.height() <= 0f) return

    val radius = (modifier.cornerRadiusDp ?: cornerRadiusDp).dpToPxFloat(density)
    canvas.save()
    if (radius > 0f) {
      clipPath.reset()
      clipPath.addRoundRect(drawRect, radius, radius, Path.Direction.CW)
      canvas.clipPath(clipPath)
    } else {
      canvas.clipRect(drawRect)
    }

    when (scaleMode) {
      VasdkImageScaleMode.FIT -> {
        val scale = min(drawRect.width() / bmp.width, drawRect.height() / bmp.height)
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        val dx = drawRect.left + (drawRect.width() - dw) / 2f
        val dy = drawRect.top + (drawRect.height() - dh) / 2f
        srcRect.set(0, 0, bmp.width, bmp.height)
        canvas.drawBitmap(bmp, srcRect, RectF(dx, dy, dx + dw, dy + dh), bitmapPaint)
      }
      VasdkImageScaleMode.CROP -> {
        val scale = max(drawRect.width() / bmp.width, drawRect.height() / bmp.height)
        val cropW = (drawRect.width() / scale).roundToInt().coerceIn(1, bmp.width)
        val cropH = (drawRect.height() / scale).roundToInt().coerceIn(1, bmp.height)
        val sx = ((bmp.width - cropW) / 2).coerceAtLeast(0)
        val sy = ((bmp.height - cropH) / 2).coerceAtLeast(0)
        srcRect.set(sx, sy, sx + cropW, sy + cropH)
        canvas.drawBitmap(bmp, srcRect, drawRect, bitmapPaint)
      }
      VasdkImageScaleMode.CENTER -> {
        val dx = drawRect.left + (drawRect.width() - bmp.width) / 2f
        val dy = drawRect.top + (drawRect.height() - bmp.height) / 2f
        canvas.drawBitmap(bmp, dx, dy, bitmapPaint)
      }
    }
    canvas.restore()
  }
}

/**
 * Vertically scrollable container with bounds clipping, touch-drag & fling scrolling, and scrollbar indicator.
 */
class VasdkScrollColumn(
  modifier: VasdkModifier = VasdkModifier.Empty,
  val spacingDp: Float = 8f,
  val initialScrollPx: Int = 0,
  val onScrollChanged: ((Int) -> Unit)? = null,
  override val children: List<VasdkNode> = emptyList(),
) : VasdkNode(modifier), VasdkScrollable {

  override var scrollOffsetPx: Int = initialScrollPx.coerceAtLeast(0)
    private set
  override var maxScrollPx: Int = 0
    private set

  private var contentHeightPx: Int = 0
  private var viewportHeightPx: Int = 0
  private val thumbRect = RectF()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val spacingPx = spacingDp.dpToPx(density)
    var totalH = 0
    var maxW = constraints.minWidthPx
    val childConstraints = VasdkConstraints(
      minWidthPx = 0,
      maxWidthPx = constraints.maxWidthPx,
      minHeightPx = 0,
      maxHeightPx = Int.MAX_VALUE,
    )
    children.forEachIndexed { idx, child ->
      val s = child.measure(childConstraints, density, fontScale)
      maxW = max(maxW, s.widthPx)
      totalH += s.heightPx
      if (idx < children.lastIndex) totalH += spacingPx
    }
    contentHeightPx = totalH
    val height = if (constraints.maxHeightPx == Int.MAX_VALUE) totalH else min(totalH, constraints.maxHeightPx)
    return VasdkSize(maxW, height)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    layoutChildrenAtScroll(left, top, bottom, density)
  }

  override fun relayoutAfterScroll(density: Float, fontScale: Float) {
    layoutChildrenAtScroll(bounds.left, bounds.top, bounds.bottom, density)
  }

  private fun layoutChildrenAtScroll(left: Int, top: Int, bottom: Int, density: Float) {
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val padB = modifier.padding.bottomDp.dpToPx(density)
    viewportHeightPx = (bottom - top - padT - padB).coerceAtLeast(0)
    maxScrollPx = (contentHeightPx - viewportHeightPx).coerceAtLeast(0)
    scrollOffsetPx = scrollOffsetPx.coerceIn(0, maxScrollPx)

    val spacingPx = spacingDp.dpToPx(density)
    var cursorY = top + padT - scrollOffsetPx
    children.forEachIndexed { idx, child ->
      val cw = child.measuredSize.widthPx
      val ch = child.measuredSize.heightPx
      child.layout(left + padL, cursorY, left + padL + cw, cursorY + ch, density)
      cursorY += ch
      if (idx < children.lastIndex) cursorY += spacingPx
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    canvas.save()
    canvas.clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom)
    for (child in children) {
      if (child.bounds.bottom >= bounds.top && child.bounds.top <= bounds.bottom) {
        child.draw(canvas, theme, density, fontScale)
      }
    }
    if (maxScrollPx > 0 && contentHeightPx > 0 && viewportHeightPx > 0) {
      val ratio = viewportHeightPx.toFloat() / contentHeightPx.toFloat()
      val thumbH = max(24f.dpToPxFloat(density), viewportHeightPx * ratio)
      val progress = scrollOffsetPx.toFloat() / maxScrollPx.toFloat()
      val thumbTop = bounds.top + progress * (bounds.height - thumbH)
      val barW = 3f.dpToPxFloat(density)
      thumbRect.set(bounds.right - barW - 2f.dpToPxFloat(density), thumbTop, bounds.right - 2f.dpToPxFloat(density), thumbTop + thumbH)
      fillPaint.shader = null
      fillPaint.color = VasdkTheme.withAlpha(theme.colors.primary, 0.55f)
      canvas.drawRoundRect(thumbRect, barW / 2f, barW / 2f, fillPaint)
    }
    canvas.restore()
  }

  override fun hitTest(x: Float, y: Float): VasdkNode? {
    val localX = toLocalX(x)
    val localY = toLocalY(y)
    if (!containsLocalPoint(localX, localY)) return null
    for (i in children.indices.reversed()) {
      val hit = children[i].hitTest(localX, localY)
      if (hit != null) return hit
    }
    return this
  }

  override fun scrollBy(deltaPx: Int): Boolean {
    if (maxScrollPx <= 0) return false
    val prev = scrollOffsetPx
    scrollTo(prev + deltaPx)
    return scrollOffsetPx != prev
  }

  override fun scrollTo(offsetPx: Int) {
    val clamped = offsetPx.coerceIn(0, maxScrollPx)
    if (clamped != scrollOffsetPx) {
      scrollOffsetPx = clamped
      onScrollChanged?.invoke(clamped)
    }
  }

  internal fun restoreScrollOffsetPx(offsetPx: Int) {
    scrollOffsetPx = offsetPx.coerceAtLeast(0)
  }
}

/**
 * Horizontally scrollable container with bounds clipping, touch-drag & fling scrolling, and horizontal scrollbar indicator.
 */
class VasdkScrollRow(
  modifier: VasdkModifier = VasdkModifier.Empty,
  val spacingDp: Float = 8f,
  val initialScrollPx: Int = 0,
  val onScrollChanged: ((Int) -> Unit)? = null,
  override val children: List<VasdkNode> = emptyList(),
) : VasdkNode(modifier), VasdkScrollable {

  override val isHorizontal: Boolean get() = true
  override var scrollOffsetPx: Int = initialScrollPx.coerceAtLeast(0)
    private set
  override var maxScrollPx: Int = 0
    private set

  private var contentWidthPx: Int = 0
  private var viewportWidthPx: Int = 0
  private val thumbRect = RectF()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val spacingPx = spacingDp.dpToPx(density)
    var totalW = 0
    var maxH = constraints.minHeightPx
    val childConstraints = VasdkConstraints(
      minWidthPx = 0,
      maxWidthPx = Int.MAX_VALUE,
      minHeightPx = 0,
      maxHeightPx = constraints.maxHeightPx,
    )
    children.forEachIndexed { idx, child ->
      val s = child.measure(childConstraints, density, fontScale)
      maxH = max(maxH, s.heightPx)
      totalW += s.widthPx
      if (idx < children.lastIndex) totalW += spacingPx
    }
    contentWidthPx = totalW
    val width = if (constraints.maxWidthPx == Int.MAX_VALUE) totalW else min(totalW, constraints.maxWidthPx)
    return VasdkSize(width, maxH)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    layoutChildrenAtScroll(left, top, right, density)
  }

  override fun relayoutAfterScroll(density: Float, fontScale: Float) {
    layoutChildrenAtScroll(bounds.left, bounds.top, bounds.right, density)
  }

  private fun layoutChildrenAtScroll(left: Int, top: Int, right: Int, density: Float) {
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val padR = modifier.padding.rightDp.dpToPx(density)
    viewportWidthPx = (right - left - padL - padR).coerceAtLeast(0)
    maxScrollPx = (contentWidthPx - viewportWidthPx).coerceAtLeast(0)
    scrollOffsetPx = scrollOffsetPx.coerceIn(0, maxScrollPx)

    val spacingPx = spacingDp.dpToPx(density)
    var cursorX = left + padL - scrollOffsetPx
    children.forEachIndexed { idx, child ->
      val cw = child.measuredSize.widthPx
      val ch = child.measuredSize.heightPx
      child.layout(cursorX, top + padT, cursorX + cw, top + padT + ch, density)
      cursorX += cw
      if (idx < children.lastIndex) cursorX += spacingPx
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    canvas.save()
    canvas.clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom)
    for (child in children) {
      if (child.bounds.right >= bounds.left && child.bounds.left <= bounds.right) {
        child.draw(canvas, theme, density, fontScale)
      }
    }
    if (maxScrollPx > 0 && contentWidthPx > 0 && viewportWidthPx > 0) {
      val ratio = viewportWidthPx.toFloat() / contentWidthPx.toFloat()
      val thumbW = max(24f.dpToPxFloat(density), viewportWidthPx * ratio)
      val progress = scrollOffsetPx.toFloat() / maxScrollPx.toFloat()
      val thumbLeft = bounds.left + progress * (bounds.width - thumbW)
      val barH = 3f.dpToPxFloat(density)
      thumbRect.set(thumbLeft, bounds.bottom - barH - 2f.dpToPxFloat(density), thumbLeft + thumbW, bounds.bottom - 2f.dpToPxFloat(density))
      fillPaint.shader = null
      fillPaint.color = VasdkTheme.withAlpha(theme.colors.primary, 0.55f)
      canvas.drawRoundRect(thumbRect, barH / 2f, barH / 2f, fillPaint)
    }
    canvas.restore()
  }

  override fun hitTest(x: Float, y: Float): VasdkNode? {
    val localX = toLocalX(x)
    val localY = toLocalY(y)
    if (!containsLocalPoint(localX, localY)) return null
    for (i in children.indices.reversed()) {
      val hit = children[i].hitTest(localX, localY)
      if (hit != null) return hit
    }
    return this
  }

  override fun scrollBy(deltaPx: Int): Boolean {
    if (maxScrollPx <= 0) return false
    val prev = scrollOffsetPx
    scrollTo(prev + deltaPx)
    return scrollOffsetPx != prev
  }

  override fun scrollTo(offsetPx: Int) {
    val clamped = offsetPx.coerceIn(0, maxScrollPx)
    if (clamped != scrollOffsetPx) {
      scrollOffsetPx = clamped
      onScrollChanged?.invoke(clamped)
    }
  }

  internal fun restoreScrollOffsetPx(offsetPx: Int) {
    scrollOffsetPx = offsetPx.coerceAtLeast(0)
  }
}

/**
 * Virtualized lazy vertical list with per-index measured-height caching for variable-height items
 * and fast scroll-time incremental materialization without full-tree re-measure.
 */
class VasdkLazyColumn(
  val itemCount: Int,
  val estimatedItemHeightDp: Float = 56f,
  val spacingDp: Float = 8f,
  val initialScrollPx: Int = 0,
  val onScrollChanged: ((Int) -> Unit)? = null,
  modifier: VasdkModifier = VasdkModifier.Empty,
  val itemBuilder: (index: Int) -> VasdkNode,
) : VasdkNode(modifier), VasdkScrollable {

  override var scrollOffsetPx: Int = initialScrollPx.coerceAtLeast(0)
    private set
  override var maxScrollPx: Int = 0
    private set

  private val visibleNodes = mutableListOf<VasdkNode>()
  private val lastMeasuredOffsets = mutableListOf<Int>()
  private val measuredHeightsPx = HashMap<Int, Int>()
  private var lastChildMaxWidthPx: Int = Int.MAX_VALUE
  private var totalHeightPx = 0
  private var viewportHeightPx = 0
  private var firstVisibleIndex = 0
  private var lastVisibleIndex = -1
  private val thumbRect = RectF()

  override val children: List<VasdkNode> get() = visibleNodes

  private fun recomputeTotalHeight(estItemPx: Int, spacingPx: Int): Int {
    if (itemCount <= 0) return 0
    var total = itemCount * estItemPx + (itemCount - 1).coerceAtLeast(0) * spacingPx
    for ((idx, measuredH) in measuredHeightsPx) {
      if (idx in 0 until itemCount) {
        total += (measuredH - estItemPx)
      }
    }
    return total.coerceAtLeast(0)
  }

  private fun materializeWindow(
    maxWidthPx: Int,
    viewportH: Int,
    density: Float,
    fontScale: Float,
  ): Int {
    visibleNodes.clear()
    lastMeasuredOffsets.clear()
    if (itemCount <= 0) {
      totalHeightPx = 0
      maxScrollPx = 0
      firstVisibleIndex = 0
      lastVisibleIndex = -1
      return 0
    }

    val estItemPx = estimatedItemHeightDp.dpToPx(density).coerceAtLeast(1)
    val spacingPx = spacingDp.dpToPx(density)
    totalHeightPx = recomputeTotalHeight(estItemPx, spacingPx)
    maxScrollPx = (totalHeightPx - viewportH).coerceAtLeast(0)
    scrollOffsetPx = scrollOffsetPx.coerceIn(0, maxScrollPx)

    // Locate firstVisibleIndex using cached item heights where available
    var yCursor = 0
    var startIdx = 0
    if (measuredHeightsPx.isEmpty()) {
      val stride = estItemPx + spacingPx
      startIdx = (scrollOffsetPx / stride).coerceIn(0, itemCount - 1)
      yCursor = startIdx * stride
    } else {
      var idx = 0
      while (idx < itemCount) {
        val h = measuredHeightsPx[idx] ?: estItemPx
        if (yCursor + h + spacingPx > scrollOffsetPx || idx == itemCount - 1) {
          startIdx = idx
          break
        }
        yCursor += h + spacingPx
        idx++
      }
    }
    firstVisibleIndex = startIdx

    val itemConstraints = VasdkConstraints(
      minWidthPx = 0,
      maxWidthPx = maxWidthPx,
      minHeightPx = 0,
      maxHeightPx = Int.MAX_VALUE,
    )

    var maxW = 0
    val visibleEnd = scrollOffsetPx + viewportH
    var idx = firstVisibleIndex
    var currentY = yCursor
    while (idx < itemCount) {
      val node = itemBuilder(idx)
      val measured = node.measure(itemConstraints, density, fontScale)
      measuredHeightsPx[idx] = measured.heightPx
      visibleNodes.add(node)
      lastMeasuredOffsets.add(currentY)
      maxW = max(maxW, measured.widthPx)
      currentY += measured.heightPx + spacingPx
      lastVisibleIndex = idx
      if (currentY > visibleEnd && visibleNodes.size >= 2) {
        break
      }
      idx++
    }
    // Recompute totalHeightPx after caching any newly measured variable heights
    totalHeightPx = recomputeTotalHeight(estItemPx, spacingPx)
    maxScrollPx = (totalHeightPx - viewportH).coerceAtLeast(0)
    scrollOffsetPx = scrollOffsetPx.coerceIn(0, maxScrollPx)
    return maxW
  }

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    lastChildMaxWidthPx = constraints.maxWidthPx
    val estItemPx = estimatedItemHeightDp.dpToPx(density).coerceAtLeast(1)
    val spacingPx = spacingDp.dpToPx(density)
    val viewportH = if (constraints.maxHeightPx == Int.MAX_VALUE) {
      min(itemCount * (estItemPx + spacingPx), 480f.dpToPx(density))
    } else {
      constraints.maxHeightPx
    }
    viewportHeightPx = viewportH
    val maxW = max(constraints.minWidthPx, materializeWindow(lastChildMaxWidthPx, viewportH, density, fontScale))
    return VasdkSize(maxW, viewportH)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    layoutVisibleNodes(left, top, bottom, density)
  }

  override fun relayoutAfterScroll(density: Float, fontScale: Float) {
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padR = modifier.padding.rightDp.dpToPx(density)
    val contentW = (bounds.width - padL - padR).coerceAtLeast(1)
    materializeWindow(contentW, viewportHeightPx.coerceAtLeast(bounds.height), density, fontScale)
    layoutVisibleNodes(bounds.left, bounds.top, bounds.bottom, density)
  }

  private fun layoutVisibleNodes(left: Int, top: Int, bottom: Int, density: Float) {
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val padB = modifier.padding.bottomDp.dpToPx(density)
    viewportHeightPx = (bottom - top - padT - padB).coerceAtLeast(0)
    maxScrollPx = (totalHeightPx - viewportHeightPx).coerceAtLeast(0)
    scrollOffsetPx = scrollOffsetPx.coerceIn(0, maxScrollPx)

    visibleNodes.forEachIndexed { idx, child ->
      val itemTop = top + padT + (lastMeasuredOffsets.getOrElse(idx) { 0 } - scrollOffsetPx)
      child.layout(
        left + padL,
        itemTop,
        left + padL + child.measuredSize.widthPx,
        itemTop + child.measuredSize.heightPx,
        density,
      )
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    canvas.save()
    canvas.clipRect(bounds.left, bounds.top, bounds.right, bounds.bottom)
    for (child in visibleNodes) {
      child.draw(canvas, theme, density, fontScale)
    }
    if (maxScrollPx > 0 && totalHeightPx > 0 && viewportHeightPx > 0) {
      val ratio = viewportHeightPx.toFloat() / totalHeightPx.toFloat()
      val thumbH = max(24f.dpToPxFloat(density), viewportHeightPx * ratio)
      val progress = scrollOffsetPx.toFloat() / maxScrollPx.toFloat()
      val thumbTop = bounds.top + progress * (bounds.height - thumbH)
      val barW = 3f.dpToPxFloat(density)
      thumbRect.set(bounds.right - barW - 2f.dpToPxFloat(density), thumbTop, bounds.right - 2f.dpToPxFloat(density), thumbTop + thumbH)
      fillPaint.shader = null
      fillPaint.color = VasdkTheme.withAlpha(theme.colors.secondary, 0.6f)
      canvas.drawRoundRect(thumbRect, barW / 2f, barW / 2f, fillPaint)
    }
    canvas.restore()
  }

  override fun hitTest(x: Float, y: Float): VasdkNode? {
    val localX = toLocalX(x)
    val localY = toLocalY(y)
    if (!containsLocalPoint(localX, localY)) return null
    for (i in visibleNodes.indices.reversed()) {
      val hit = visibleNodes[i].hitTest(localX, localY)
      if (hit != null) return hit
    }
    return this
  }

  fun renderedItemCount(): Int = visibleNodes.size

  fun visibleRange(): IntRange = if (lastVisibleIndex < firstVisibleIndex) IntRange.EMPTY else firstVisibleIndex..lastVisibleIndex

  override fun scrollBy(deltaPx: Int): Boolean {
    if (maxScrollPx <= 0) return false
    val prev = scrollOffsetPx
    scrollTo(prev + deltaPx)
    return scrollOffsetPx != prev
  }

  override fun scrollTo(offsetPx: Int) {
    val clamped = offsetPx.coerceIn(0, maxScrollPx)
    if (clamped != scrollOffsetPx) {
      scrollOffsetPx = clamped
      onScrollChanged?.invoke(clamped)
    }
  }

  internal fun restoreScrollOffsetPx(offsetPx: Int) {
    scrollOffsetPx = offsetPx.coerceAtLeast(0)
  }
}

/**
 * Native toggle switch node adhering to 48dp minimum touch target and clear Canvas thumb/track rendering.
 */
class VasdkSwitch(
  val checked: Boolean,
  val onCheckedChange: (Boolean) -> Unit,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(if (modifier.onClick == null) modifier.clickable { onCheckedChange(!checked) } else modifier) {

  private val trackRect = RectF()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize =
    VasdkSize(52f.dpToPx(density), 48f.dpToPx(density))

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val trackW = 48f.dpToPxFloat(density)
    val trackH = 28f.dpToPxFloat(density)
    val cx = (bounds.left + bounds.right) / 2f
    val cy = (bounds.top + bounds.bottom) / 2f
    trackRect.set(cx - trackW / 2f, cy - trackH / 2f, cx + trackW / 2f, cy + trackH / 2f)
    val radius = trackH / 2f

    fillPaint.shader = null
    fillPaint.color = if (checked) theme.colors.primary else theme.colors.surfaceVariant
    canvas.drawRoundRect(trackRect, radius, radius, fillPaint)

    strokePaint.shader = null
    strokePaint.color = if (checked) theme.colors.primary else theme.colors.border
    strokePaint.strokeWidth = 1.25f.dpToPxFloat(density)
    canvas.drawRoundRect(trackRect, radius, radius, strokePaint)

    val thumbRadius = (trackH - 6f.dpToPxFloat(density)) / 2f
    val thumbX = if (checked) trackRect.right - trackH / 2f else trackRect.left + trackH / 2f
    fillPaint.color = if (checked) theme.colors.onPrimary else theme.colors.onSurfaceMuted
    canvas.drawCircle(thumbX, cy, thumbRadius, fillPaint)
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: if (checked) "Switch ON" else "Switch OFF")
  }
}

/**
 * Native touch-draggable slider node supporting tap-to-seek and continuous drag updates.
 */
class VasdkSlider(
  val value: Float,
  val valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
  val onValueChange: (Float) -> Unit,
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
) : VasdkNode(modifier), VasdkDraggable {

  private val trackRect = RectF()
  private val activeRect = RectF()
  private var isDragging = false

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val w = if (constraints.maxWidthPx != Int.MAX_VALUE) constraints.maxWidthPx else 200f.dpToPx(density)
    return VasdkSize(w, 48f.dpToPx(density))
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val padL = modifier.padding.leftDp.dpToPxFloat(density) + 12f.dpToPxFloat(density)
    val padR = modifier.padding.rightDp.dpToPxFloat(density) + 12f.dpToPxFloat(density)
    val left = bounds.left + padL
    val right = (bounds.right - padR).coerceAtLeast(left + 1f)
    val cy = (bounds.top + bounds.bottom) / 2f
    val trackH = 6f.dpToPxFloat(density)
    val radius = trackH / 2f

    trackRect.set(left, cy - trackH / 2f, right, cy + trackH / 2f)
    fillPaint.shader = null
    fillPaint.color = theme.colors.surfaceVariant
    canvas.drawRoundRect(trackRect, radius, radius, fillPaint)

    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val thumbX = left + (right - left) * fraction

    if (thumbX > left) {
      activeRect.set(left, trackRect.top, thumbX, trackRect.bottom)
      fillPaint.color = theme.colors.primary
      canvas.drawRoundRect(activeRect, radius, radius, fillPaint)
    }

    val thumbR = if (isDragging || isPressed) 11f.dpToPxFloat(density) else 9f.dpToPxFloat(density)
    if (isDragging || isPressed) {
      fillPaint.color = VasdkTheme.withAlpha(theme.colors.primary, 0.24f)
      canvas.drawCircle(thumbX, cy, thumbR + 6f.dpToPxFloat(density), fillPaint)
    }
    fillPaint.color = theme.colors.primary
    canvas.drawCircle(thumbX, cy, thumbR, fillPaint)
  }

  override fun hitTest(x: Float, y: Float): VasdkNode? {
    val localX = toLocalX(x)
    val localY = toLocalY(y)
    return if (containsLocalPoint(localX, localY)) this else null
  }

  override fun onDragStart(x: Float, y: Float): Boolean {
    isDragging = true
    updateValueAtX(x)
    return true
  }

  override fun onDragMove(x: Float, y: Float): Boolean {
    if (!isDragging) return false
    updateValueAtX(x)
    return true
  }

  override fun onDragEnd() {
    isDragging = false
  }

  internal fun setDragging(dragging: Boolean) {
    isDragging = dragging
  }

  internal fun copyLayoutFrom(previous: VasdkNode) {
    bounds = previous.bounds
    measuredSize = previous.measuredSize
  }

  private fun updateValueAtX(x: Float) {
    val spanPx = bounds.width.toFloat().coerceAtLeast(1f)
    val frac = ((x - bounds.left) / spanPx).coerceIn(0f, 1f)
    val mapped = valueRange.start + frac * (valueRange.endInclusive - valueRange.start)
    onValueChange(mapped)
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: "Slider ${(value * 100).roundToInt()}%")
  }
}

/**
 * Focusable native text input node rendered directly via Canvas & StaticLayout with hardware & IME input support.
 */
class VasdkTextInput(
  val value: String,
  val placeholder: String = "",
  val onValueChange: (String) -> Unit,
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
  val isPassword: Boolean = false,
  val onSubmit: ((String) -> Unit)? = null,
  val maxLength: Int? = null,
) : VasdkNode(modifier), VasdkTextEditable {

  override var isFocused: Boolean = false
  override val currentText: String get() = value
  override val isPasswordInput: Boolean get() = isPassword
  private val boxRect = RectF()
  private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
  private var textLayout: StaticLayout? = null

  private fun visibleText(): String = when {
    value.isEmpty() -> placeholder
    isPassword -> "\u2022".repeat(value.length)
    else -> value
  }

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    textPaint.textSize = 14f * density * fontScale
    val w = if (constraints.maxWidthPx != Int.MAX_VALUE) constraints.maxWidthPx else 220f.dpToPx(density)
    val innerW = (w - 24f.dpToPx(density)).coerceAtLeast(1)
    val displayText = visibleText()
    textLayout = StaticLayout.Builder.obtain(displayText, 0, displayText.length, textPaint, innerW)
      .setAlignment(Layout.Alignment.ALIGN_NORMAL)
      .setIncludePad(false)
      .build()
    val h = max(48f.dpToPx(density), (textLayout?.height ?: 0) + 20f.dpToPx(density))
    return VasdkSize(w, h)
  }

  override fun drawContainerDecoration(canvas: Canvas, theme: VasdkTheme, density: Float) {
    val radius = (modifier.cornerRadiusDp ?: 12f).dpToPxFloat(density)
    boxRect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
    fillPaint.shader = null
    fillPaint.color = modifier.backgroundColor ?: theme.colors.surfaceVariant
    canvas.drawRoundRect(boxRect, radius, radius, fillPaint)
    strokePaint.color = if (isFocused) theme.colors.primary else theme.colors.border
    strokePaint.strokeWidth = (if (isFocused) 1.75f else 1f).dpToPxFloat(density)
    canvas.drawRoundRect(boxRect, radius, radius, strokePaint)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val built = textLayout ?: return
    val padH = 12f.dpToPxFloat(density)
    val yOffset = bounds.top + (bounds.height - built.height) / 2f
    textPaint.color = if (value.isEmpty()) theme.colors.onSurfaceMuted else theme.colors.onSurface
    canvas.save()
    canvas.translate(bounds.left + padH, yOffset)
    built.draw(canvas)
    if (isFocused) {
      val lastLine = (built.lineCount - 1).coerceAtLeast(0)
      val caretX = if (value.isEmpty()) 0f else built.getLineRight(lastLine)
      val caretTop = built.getLineTop(lastLine).toFloat()
      val caretBottom = built.getLineBottom(lastLine).toFloat().coerceAtLeast(caretTop + 14f.dpToPxFloat(density))
      strokePaint.color = theme.colors.primary
      strokePaint.strokeWidth = 2f.dpToPxFloat(density)
      canvas.drawLine(caretX + 1f, caretTop, caretX + 1f, caretBottom, strokePaint)
    }
    canvas.restore()
  }

  override fun hitTest(x: Float, y: Float): VasdkNode? {
    val localX = toLocalX(x)
    val localY = toLocalY(y)
    return if (containsLocalPoint(localX, localY)) this else null
  }

  override fun commitText(text: CharSequence) {
    if (text.isNotEmpty()) {
      val combined = value + text.toString()
      val filtered = maxLength?.let { if (combined.length > it) combined.take(it) else combined } ?: combined
      if (filtered != value) {
        onValueChange(filtered)
      }
    }
  }

  override fun deleteBackward(count: Int) {
    if (count > 0 && value.isNotEmpty()) {
      onValueChange(value.dropLast(count.coerceAtMost(value.length)))
    }
  }

  fun copyToClipboard(context: android.content.Context): Boolean {
    if (isPassword) return false
    val cm = context.getSystemService(android.content.ClipboardManager::class.java) ?: return false
    cm.setPrimaryClip(android.content.ClipData.newPlainText("vasdk_input", value))
    return true
  }

  fun pasteFromClipboard(context: android.content.Context): Boolean {
    val cm = context.getSystemService(android.content.ClipboardManager::class.java) ?: return false
    val clip = cm.primaryClip ?: return false
    if (clip.itemCount == 0) return false
    val text = clip.getItemAt(0).coerceToText(context)?.toString() ?: return false
    commitText(text)
    return true
  }

  override fun submit() {
    onSubmit?.invoke(value)
  }

  override fun onKeyEvent(event: KeyEvent): Boolean {
    if (event.action != KeyEvent.ACTION_DOWN) return false
    if (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
      submit()
      return true
    }
    if (event.keyCode == KeyEvent.KEYCODE_DEL) {
      deleteBackward(1)
      return true
    }
    val ch = event.unicodeChar
    if (ch != 0 && !Character.isISOControl(ch)) {
      commitText(ch.toChar().toString())
      return true
    }
    return false
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: visibleText())
  }
}
