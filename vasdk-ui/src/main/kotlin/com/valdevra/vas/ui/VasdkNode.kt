package com.valdevra.vas.ui

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Independent UI tree node with native measure, layout, canvas draw, hit-testing, and accessibility semantics.
 */
abstract class VasdkNode(open val modifier: VasdkModifier = VasdkModifier.Empty) {
  var bounds: VasdkRect = VasdkRect(0, 0, 0, 0)
    protected set
  var measuredSize: VasdkSize = VasdkSize(0, 0)
    protected set
  var isPressed: Boolean = false
    internal set

  open val children: List<VasdkNode> = emptyList()

  protected val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
  protected val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
  private val rectF = RectF()
  private val clipPath = android.graphics.Path()
  private var layoutOffsetXPx: Float = 0f
  private var layoutOffsetYPx: Float = 0f

  abstract fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize

  fun measure(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val fixedW = modifier.widthDp?.dpToPx(density)
    val fixedH = modifier.heightDp?.dpToPx(density)

    val padH = modifier.padding.horizontalPx(density)
    val padV = modifier.padding.verticalPx(density)

    val innerMaxW = when {
      fixedW != null -> (fixedW - padH).coerceAtLeast(0)
      constraints.maxWidthPx == Int.MAX_VALUE -> Int.MAX_VALUE
      else -> (constraints.maxWidthPx - padH).coerceAtLeast(0)
    }
    val innerMaxH = when {
      fixedH != null -> (fixedH - padV).coerceAtLeast(0)
      constraints.maxHeightPx == Int.MAX_VALUE -> Int.MAX_VALUE
      else -> (constraints.maxHeightPx - padV).coerceAtLeast(0)
    }
    val innerMinW = if (modifier.fillMaxWidth && innerMaxW != Int.MAX_VALUE) innerMaxW else 0
    val innerMinH = if (modifier.fillMaxHeight && innerMaxH != Int.MAX_VALUE) innerMaxH else 0

    val contentSize = measureContent(
      VasdkConstraints(
        minWidthPx = innerMinW,
        maxWidthPx = innerMaxW,
        minHeightPx = innerMinH,
        maxHeightPx = innerMaxH,
      ),
      density,
      fontScale,
    )

    var rawW = fixedW ?: if (modifier.fillMaxWidth && constraints.maxWidthPx != Int.MAX_VALUE) {
      constraints.maxWidthPx
    } else {
      contentSize.widthPx + padH
    }
    var rawH = fixedH ?: if (modifier.fillMaxHeight && constraints.maxHeightPx != Int.MAX_VALUE) {
      constraints.maxHeightPx
    } else {
      contentSize.heightPx + padV
    }

    val ar = modifier.aspectRatio
    if (ar != null && ar > 0f) {
      if (fixedH == null && (fixedW != null || modifier.fillMaxWidth || rawW > 0)) {
        rawH = (rawW / ar).roundToInt()
      } else if (fixedW == null && fixedH != null) {
        rawW = (rawH * ar).roundToInt()
      }
    }

    val finalSize = VasdkSize(constraints.constrainWidth(rawW), constraints.constrainHeight(rawH))
    measuredSize = finalSize
    return finalSize
  }

  open fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    bounds = VasdkRect(left, top, right, bottom)
    layoutOffsetXPx = modifier.offsetXDp.dpToPxFloat(density)
    layoutOffsetYPx = modifier.offsetYDp.dpToPxFloat(density)
  }

  open fun draw(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val hasAlpha = modifier.alpha < 0.999f
    val hasOffset = layoutOffsetXPx != 0f || layoutOffsetYPx != 0f
    val hasClip = modifier.clipShape != null
    val hasTransform = modifier.scaleX != 1f || modifier.scaleY != 1f ||
      modifier.rotationDeg != 0f || modifier.translationXDp != 0f || modifier.translationYDp != 0f
    if (!hasAlpha && !hasTransform && !hasOffset && !hasClip) {
      drawContainerDecoration(canvas, theme, density)
      drawContent(canvas, theme, density, fontScale)
      return
    }

    val saveCount = if (hasAlpha) {
      val alphaInt = (modifier.alpha.coerceIn(0f, 1f) * 255f).roundToInt()
      @Suppress("DEPRECATION")
      canvas.saveLayerAlpha(
        bounds.left.toFloat() + layoutOffsetXPx - 8f,
        bounds.top.toFloat() + layoutOffsetYPx - 8f,
        bounds.right.toFloat() + layoutOffsetXPx + 8f,
        bounds.bottom.toFloat() + layoutOffsetYPx + 8f,
        alphaInt,
      )
    } else {
      canvas.save()
    }
    try {
      if (hasOffset) {
        canvas.translate(layoutOffsetXPx, layoutOffsetYPx)
      }
      if (hasTransform) {
        val tx = modifier.translationXDp.dpToPxFloat(density)
        val ty = modifier.translationYDp.dpToPxFloat(density)
        if (tx != 0f || ty != 0f) canvas.translate(tx, ty)
        val cx = (bounds.left + bounds.right) / 2f
        val cy = (bounds.top + bounds.bottom) / 2f
        if (modifier.rotationDeg != 0f) canvas.rotate(modifier.rotationDeg, cx, cy)
        if (modifier.scaleX != 1f || modifier.scaleY != 1f) canvas.scale(modifier.scaleX, modifier.scaleY, cx, cy)
      }
      when (val clip = modifier.clipShape) {
        VasdkClipShape.Circle -> {
          val cx = (bounds.left + bounds.right) / 2f
          val cy = (bounds.top + bounds.bottom) / 2f
          val radius = minOf(bounds.width, bounds.height) / 2f
          clipPath.reset()
          clipPath.addCircle(cx, cy, radius, android.graphics.Path.Direction.CW)
          canvas.clipPath(clipPath)
        }
        is VasdkClipShape.Rounded -> {
          val r = clip.radiusDp.dpToPxFloat(density)
          rectF.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
          clipPath.reset()
          clipPath.addRoundRect(rectF, r, r, android.graphics.Path.Direction.CW)
          canvas.clipPath(clipPath)
        }
        null -> Unit
      }
      drawContainerDecoration(canvas, theme, density)
      drawContent(canvas, theme, density, fontScale)
    } finally {
      canvas.restoreToCount(saveCount)
    }
  }

  protected open fun drawContainerDecoration(canvas: Canvas, theme: VasdkTheme, density: Float) {
    val bg = modifier.backgroundColor
    val border = modifier.borderColor
    val elev = modifier.shadowElevationDp
    if (bg == null && border == null && !isPressed && elev <= 0f) return

    val radius = (modifier.cornerRadiusDp ?: 0f).dpToPxFloat(density)
    rectF.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
    if (elev > 0f && bg != null) {
      val shadowR = elev.dpToPxFloat(density)
      fillPaint.shader = null
      fillPaint.color = bg
      fillPaint.setShadowLayer(shadowR, 0f, shadowR * 0.4f, VasdkTheme.withAlpha(android.graphics.Color.BLACK, 0.28f))
      if (radius > 0f) canvas.drawRoundRect(rectF, radius, radius, fillPaint) else canvas.drawRect(rectF, fillPaint)
      fillPaint.clearShadowLayer()
    } else if (bg != null) {
      fillPaint.shader = null
      fillPaint.color = bg
      if (radius > 0f) canvas.drawRoundRect(rectF, radius, radius, fillPaint) else canvas.drawRect(rectF, fillPaint)
    }
    if (isPressed && (modifier.onClick != null || modifier.onLongClick != null || modifier.onDoubleClick != null)) {
      fillPaint.shader = null
      fillPaint.color = VasdkTheme.withAlpha(theme.colors.onSurface, 0.10f)
      if (radius > 0f) canvas.drawRoundRect(rectF, radius, radius, fillPaint) else canvas.drawRect(rectF, fillPaint)
    }
    if (border != null) {
      strokePaint.color = border
      strokePaint.strokeWidth = modifier.borderWidthDp.dpToPxFloat(density)
      if (radius > 0f) canvas.drawRoundRect(rectF, radius, radius, strokePaint) else canvas.drawRect(rectF, strokePaint)
    }
  }

  protected open fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {}

  internal fun toLocalX(parentX: Float): Float = parentX - layoutOffsetXPx
  internal fun toLocalY(parentY: Float): Float = parentY - layoutOffsetYPx
  internal fun containsLocalPoint(localX: Float, localY: Float): Boolean = bounds.contains(localX, localY)
  internal fun offsetXPx(): Float = layoutOffsetXPx
  internal fun offsetYPx(): Float = layoutOffsetYPx

  open fun hitTest(x: Float, y: Float): VasdkNode? {
    val localX = toLocalX(x)
    val localY = toLocalY(y)
    if (!containsLocalPoint(localX, localY)) return null
    for (i in children.indices.reversed()) {
      val hit = children[i].hitTest(localX, localY)
      if (hit != null) return hit
    }
    return if (modifier.onClick != null || modifier.onLongClick != null || modifier.onDoubleClick != null) this else null
  }

  open fun collectSemantics(out: MutableList<String>) {
    modifier.contentDescription?.let { out.add(it) }
    for (child in children) {
      child.collectSemantics(out)
    }
  }

  open fun findByTag(tag: String): VasdkNode? {
    if (modifier.testTag == tag) return this
    for (child in children) {
      val match = child.findByTag(tag)
      if (match != null) return match
    }
    return null
  }

  open fun dumpTree(indent: Int = 0, out: StringBuilder = StringBuilder()): String {
    val pad = "  ".repeat(indent)
    val tagInfo = modifier.testTag?.let { " tag=$it" } ?: ""
    out.append(pad)
      .append(this::class.java.simpleName)
      .append(" [")
      .append(bounds.left).append(',').append(bounds.top).append("..")
      .append(bounds.right).append(',').append(bounds.bottom).append(']')
      .append(tagInfo)
      .append('\n')
    for (child in children) {
      child.dumpTree(indent + 1, out)
    }
    return out.toString()
  }
}

class VasdkColumn(
  modifier: VasdkModifier = VasdkModifier.Empty,
  val spacingDp: Float = 0f,
  val horizontalAlignment: VasdkAlignment = VasdkAlignment.START,
  override val children: List<VasdkNode> = emptyList(),
) : VasdkNode(modifier) {

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val spacingPx = spacingDp.dpToPx(density)
    val totalSpacing = if (children.size > 1) spacingPx * (children.size - 1) else 0
    val totalWeight = children.sumOf { it.modifier.weight.toDouble() }.toFloat()

    var fixedHeight = 0
    var maxWidth = constraints.minWidthPx

    for (child in children) {
      if (child.modifier.weight <= 0f) {
        val remaining = if (constraints.maxHeightPx == Int.MAX_VALUE) {
          Int.MAX_VALUE
        } else {
          (constraints.maxHeightPx - fixedHeight - totalSpacing).coerceAtLeast(0)
        }
        val size = child.measure(
          VasdkConstraints(0, constraints.maxWidthPx, 0, remaining),
          density,
          fontScale,
        )
        fixedHeight += size.heightPx
        maxWidth = max(maxWidth, size.widthPx)
      }
    }

    var weightedHeight = 0
    if (totalWeight > 0f) {
      val boundedMax = constraints.maxHeightPx != Int.MAX_VALUE
      val availableForWeight = if (boundedMax) {
        (constraints.maxHeightPx - fixedHeight - totalSpacing).coerceAtLeast(0)
      } else {
        0
      }
      for (child in children) {
        if (child.modifier.weight > 0f) {
          val childConstraints = if (boundedMax) {
            val share = (availableForWeight * (child.modifier.weight / totalWeight)).roundToInt()
            VasdkConstraints(0, constraints.maxWidthPx, share, share)
          } else {
            VasdkConstraints(0, constraints.maxWidthPx, 0, Int.MAX_VALUE)
          }
          val size = child.measure(childConstraints, density, fontScale)
          weightedHeight += size.heightPx
          maxWidth = max(maxWidth, size.widthPx)
        }
      }
    }

    return VasdkSize(maxWidth, fixedHeight + weightedHeight + totalSpacing)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val padR = modifier.padding.rightDp.dpToPx(density)
    val contentWidth = (right - left - padL - padR).coerceAtLeast(0)
    val spacingPx = spacingDp.dpToPx(density)

    var cursorY = top + padT
    children.forEachIndexed { index, child ->
      val cw = child.measuredSize.widthPx
      val ch = child.measuredSize.heightPx
      val childLeft = when (horizontalAlignment) {
        VasdkAlignment.START -> left + padL
        VasdkAlignment.CENTER -> left + padL + ((contentWidth - cw) / 2)
        VasdkAlignment.END -> left + padL + (contentWidth - cw)
      }
      child.layout(childLeft, cursorY, childLeft + cw, cursorY + ch, density)
      cursorY += ch
      if (index < children.lastIndex) cursorY += spacingPx
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    for (child in children) {
      child.draw(canvas, theme, density, fontScale)
    }
  }
}

/**
 * Z-ordered overlay container that stacks children on top of each other with independent horizontal/vertical alignment.
 */
class VasdkBox(
  modifier: VasdkModifier = VasdkModifier.Empty,
  val horizontalAlignment: VasdkAlignment = VasdkAlignment.START,
  val verticalAlignment: VasdkAlignment = VasdkAlignment.START,
  override val children: List<VasdkNode> = emptyList(),
) : VasdkNode(modifier) {

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    var maxW = constraints.minWidthPx
    var maxH = constraints.minHeightPx
    val childConstraints = VasdkConstraints(
      minWidthPx = 0,
      maxWidthPx = constraints.maxWidthPx,
      minHeightPx = 0,
      maxHeightPx = constraints.maxHeightPx,
    )
    for (child in children) {
      val size = child.measure(childConstraints, density, fontScale)
      maxW = max(maxW, size.widthPx)
      maxH = max(maxH, size.heightPx)
    }
    return VasdkSize(maxW, maxH)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val padR = modifier.padding.rightDp.dpToPx(density)
    val padB = modifier.padding.bottomDp.dpToPx(density)
    val contentW = (right - left - padL - padR).coerceAtLeast(0)
    val contentH = (bottom - top - padT - padB).coerceAtLeast(0)

    for (child in children) {
      val cw = child.measuredSize.widthPx
      val ch = child.measuredSize.heightPx
      val childLeft = when (horizontalAlignment) {
        VasdkAlignment.START -> left + padL
        VasdkAlignment.CENTER -> left + padL + ((contentW - cw) / 2)
        VasdkAlignment.END -> left + padL + (contentW - cw)
      }
      val childTop = when (verticalAlignment) {
        VasdkAlignment.START -> top + padT
        VasdkAlignment.CENTER -> top + padT + ((contentH - ch) / 2)
        VasdkAlignment.END -> top + padT + (contentH - ch)
      }
      child.layout(childLeft, childTop, childLeft + cw, childTop + ch, density)
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    for (child in children) {
      child.draw(canvas, theme, density, fontScale)
    }
  }
}

class VasdkRow(
  modifier: VasdkModifier = VasdkModifier.Empty,
  val spacingDp: Float = 0f,
  val verticalAlignment: VasdkAlignment = VasdkAlignment.CENTER,
  override val children: List<VasdkNode> = emptyList(),
) : VasdkNode(modifier) {

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val spacingPx = spacingDp.dpToPx(density)
    val totalSpacing = if (children.size > 1) spacingPx * (children.size - 1) else 0
    val totalWeight = children.sumOf { it.modifier.weight.toDouble() }.toFloat()

    var fixedWidth = 0
    var maxHeight = 0

    for (child in children) {
      if (child.modifier.weight <= 0f) {
        val remaining = if (constraints.maxWidthPx == Int.MAX_VALUE) {
          Int.MAX_VALUE
        } else {
          (constraints.maxWidthPx - fixedWidth - totalSpacing).coerceAtLeast(0)
        }
        val size = child.measure(
          VasdkConstraints(0, remaining, 0, constraints.maxHeightPx),
          density,
          fontScale,
        )
        fixedWidth += size.widthPx
        maxHeight = max(maxHeight, size.heightPx)
      }
    }

    var weightedWidth = 0
    if (totalWeight > 0f) {
      val availableForWeight = if (constraints.maxWidthPx == Int.MAX_VALUE) {
        0
      } else {
        (constraints.maxWidthPx - fixedWidth - totalSpacing).coerceAtLeast(0)
      }
      for (child in children) {
        if (child.modifier.weight > 0f) {
          val share = (availableForWeight * (child.modifier.weight / totalWeight)).roundToInt()
          val size = child.measure(
            VasdkConstraints(share, share, 0, constraints.maxHeightPx),
            density,
            fontScale,
          )
          weightedWidth += size.widthPx
          maxHeight = max(maxHeight, size.heightPx)
        }
      }
    }

    return VasdkSize(fixedWidth + weightedWidth + totalSpacing, maxHeight)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val padB = modifier.padding.bottomDp.dpToPx(density)
    val contentHeight = (bottom - top - padT - padB).coerceAtLeast(0)
    val spacingPx = spacingDp.dpToPx(density)

    var cursorX = left + padL
    children.forEachIndexed { index, child ->
      val cw = child.measuredSize.widthPx
      val ch = child.measuredSize.heightPx
      val childTop = when (verticalAlignment) {
        VasdkAlignment.START -> top + padT
        VasdkAlignment.CENTER -> top + padT + ((contentHeight - ch) / 2)
        VasdkAlignment.END -> top + padT + (contentHeight - ch)
      }
      child.layout(cursorX, childTop, cursorX + cw, childTop + ch, density)
      cursorX += cw
      if (index < children.lastIndex) cursorX += spacingPx
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    for (child in children) {
      child.draw(canvas, theme, density, fontScale)
    }
  }
}

class VasdkCard(
  modifier: VasdkModifier = VasdkModifier.Empty,
  val cornerRadiusDp: Float = 16f,
  val child: VasdkNode,
) : VasdkNode(modifier) {
  override val children: List<VasdkNode> = listOf(child)
  private val cardRect = RectF()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize =
    child.measure(constraints, density, fontScale)

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val padR = modifier.padding.rightDp.dpToPx(density)
    val padB = modifier.padding.bottomDp.dpToPx(density)
    child.layout(left + padL, top + padT, right - padR, bottom - padB, density)
  }

  override fun drawContainerDecoration(canvas: Canvas, theme: VasdkTheme, density: Float) {
    val radius = (modifier.cornerRadiusDp ?: cornerRadiusDp).dpToPxFloat(density)
    cardRect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
    fillPaint.shader = null
    fillPaint.color = modifier.backgroundColor ?: theme.colors.surface
    canvas.drawRoundRect(cardRect, radius, radius, fillPaint)
    strokePaint.color = modifier.borderColor ?: theme.colors.border
    strokePaint.strokeWidth = modifier.borderWidthDp.dpToPxFloat(density)
    canvas.drawRoundRect(cardRect, radius, radius, strokePaint)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    child.draw(canvas, theme, density, fontScale)
  }
}

class VasdkText(
  val text: String,
  val style: VasdkTextStyle = VasdkTextStyle(14f),
  val color: Int? = null,
  val muted: Boolean = false,
  val alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(modifier) {

  private var staticLayout: StaticLayout? = null
  private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
  private var runtimeDrawColor: Int? = null

  internal fun drawWithRuntimeColor(
    canvas: Canvas,
    runtimeColor: Int,
    theme: VasdkTheme,
    density: Float,
    fontScale: Float,
  ) {
    runtimeDrawColor = runtimeColor
    try {
      draw(canvas, theme, density, fontScale)
    } finally {
      runtimeDrawColor = null
    }
  }

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    textPaint.textSize = style.sizeSp * density * fontScale
    textPaint.typeface = style.resolveTypeface()

    val desiredWidth = textPaint.measureText(text).roundToInt().coerceAtLeast(1)
    val availableWidth = if (constraints.maxWidthPx == Int.MAX_VALUE) {
      desiredWidth
    } else {
      minOf(desiredWidth, constraints.maxWidthPx).coerceAtLeast(1)
    }

    val layoutWidth = if (modifier.fillMaxWidth && constraints.maxWidthPx != Int.MAX_VALUE) {
      constraints.maxWidthPx.coerceAtLeast(1)
    } else {
      availableWidth
    }

    val built = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, layoutWidth)
      .setAlignment(alignment)
      .setLineSpacing(0f, style.lineHeightMultiplier)
      .setIncludePad(false)
      .build()
    staticLayout = built
    return VasdkSize(layoutWidth, built.height)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val built = staticLayout ?: return
    textPaint.color = runtimeDrawColor ?: color ?: if (muted) theme.colors.onSurfaceMuted else theme.colors.onSurface
    val padL = modifier.padding.leftDp.dpToPxFloat(density)
    val padT = modifier.padding.topDp.dpToPxFloat(density)
    canvas.save()
    canvas.translate(bounds.left + padL, bounds.top + padT)
    built.draw(canvas)
    canvas.restore()
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: text)
  }
}

class VasdkButton(
  val label: String,
  val primary: Boolean = true,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(modifier) {

  private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
  private val pillRect = RectF()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    textPaint.textSize = 14f * density * fontScale
    textPaint.typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
    val textW = textPaint.measureText(label).roundToInt()
    val minTouchPx = 48f.dpToPx(density) // Material accessibility minimum 48dp touch target
    val horizPad = 20f.dpToPx(density) * 2
    val w = max(textW + horizPad, minTouchPx)
    val h = max(48f.dpToPx(density), (textPaint.fontMetrics.descent - textPaint.fontMetrics.ascent).roundToInt() + 20f.dpToPx(density))
    return VasdkSize(w, h)
  }

  override fun drawContainerDecoration(canvas: Canvas, theme: VasdkTheme, density: Float) {
    val radius = (modifier.cornerRadiusDp ?: 14f).dpToPxFloat(density)
    pillRect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
    if (primary) {
      fillPaint.shader = LinearGradient(
        pillRect.left,
        pillRect.top,
        pillRect.right,
        pillRect.bottom,
        theme.colors.primary,
        VasdkTheme.withAlpha(theme.colors.primary, 0.82f),
        Shader.TileMode.CLAMP,
      )
      canvas.drawRoundRect(pillRect, radius, radius, fillPaint)
      fillPaint.shader = null
      strokePaint.color = VasdkTheme.withAlpha(theme.colors.onPrimary, 0.18f)
      strokePaint.strokeWidth = 1f.dpToPxFloat(density)
      canvas.drawRoundRect(pillRect, radius, radius, strokePaint)
    } else {
      fillPaint.shader = null
      fillPaint.color = theme.colors.surfaceVariant
      canvas.drawRoundRect(pillRect, radius, radius, fillPaint)
      strokePaint.color = theme.colors.border
      strokePaint.strokeWidth = 1f.dpToPxFloat(density)
      canvas.drawRoundRect(pillRect, radius, radius, strokePaint)
    }
    if (isPressed) {
      fillPaint.shader = null
      fillPaint.color = VasdkTheme.withAlpha(if (primary) theme.colors.onPrimary else theme.colors.onSurface, 0.16f)
      canvas.drawRoundRect(pillRect, radius, radius, fillPaint)
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    textPaint.textSize = 14f * density * fontScale
    textPaint.color = if (primary) theme.colors.onPrimary else theme.colors.onSurface
    textPaint.textAlign = Paint.Align.CENTER
    val centerX = (bounds.left + bounds.right) / 2f
    val baselineY = (bounds.top + bounds.bottom) / 2f - ((textPaint.descent() + textPaint.ascent()) / 2f)
    canvas.drawText(label, centerX, baselineY, textPaint)
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: label)
  }
}

class VasdkBadge(
  val text: String,
  val accentColor: Int? = null,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(modifier) {
  private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
  private val pillRect = RectF()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    textPaint.textSize = 11f * density * fontScale
    textPaint.typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
    val w = textPaint.measureText(text).roundToInt() + 20f.dpToPx(density)
    val h = 24f.dpToPx(density)
    return VasdkSize(w, h)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val accent = accentColor ?: theme.colors.secondary
    pillRect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
    val radius = bounds.height / 2f
    fillPaint.shader = null
    fillPaint.color = VasdkTheme.withAlpha(accent, if (theme.isDark) 0.22f else 0.14f)
    canvas.drawRoundRect(pillRect, radius, radius, fillPaint)
    strokePaint.color = VasdkTheme.withAlpha(accent, 0.35f)
    strokePaint.strokeWidth = 0.75f.dpToPxFloat(density)
    canvas.drawRoundRect(pillRect, radius, radius, strokePaint)
    textPaint.textSize = 11f * density * fontScale
    textPaint.color = accent
    textPaint.textAlign = Paint.Align.CENTER
    val cx = (bounds.left + bounds.right) / 2f
    val cy = (bounds.top + bounds.bottom) / 2f - ((textPaint.descent() + textPaint.ascent()) / 2f)
    canvas.drawText(text, cx, cy, textPaint)
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: text)
  }
}

class VasdkProgressBar(
  val progress: Float,
  val heightDp: Float = 10f,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(modifier) {
  private val trackRect = RectF()
  private val fillRect = RectF()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val w = if (constraints.maxWidthPx != Int.MAX_VALUE) constraints.maxWidthPx else 180f.dpToPx(density)
    return VasdkSize(w, heightDp.dpToPx(density))
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val padL = modifier.padding.leftDp.dpToPxFloat(density)
    val padT = modifier.padding.topDp.dpToPxFloat(density)
    val padR = modifier.padding.rightDp.dpToPxFloat(density)
    val padB = modifier.padding.bottomDp.dpToPxFloat(density)

    trackRect.set(bounds.left + padL, bounds.top + padT, bounds.right - padR, bounds.bottom - padB)
    val radius = trackRect.height() / 2f
    fillPaint.shader = null
    fillPaint.color = theme.colors.surfaceVariant
    canvas.drawRoundRect(trackRect, radius, radius, fillPaint)

    val clamped = progress.coerceIn(0f, 1f)
    if (clamped > 0f && trackRect.width() > 0f) {
      val fillRight = trackRect.left + trackRect.width() * clamped
      fillRect.set(trackRect.left, trackRect.top, fillRight, trackRect.bottom)
      fillPaint.shader = LinearGradient(
        fillRect.left, fillRect.top, fillRect.right, fillRect.bottom,
        theme.colors.primary, theme.colors.secondary, Shader.TileMode.CLAMP,
      )
      canvas.drawRoundRect(fillRect, radius, radius, fillPaint)
      fillPaint.shader = null
    }
  }
}

class VasdkGradientCard(
  modifier: VasdkModifier = VasdkModifier.Empty,
  val cornerRadiusDp: Float = 18f,
  val startColor: Int? = null,
  val endColor: Int? = null,
  val child: VasdkNode,
) : VasdkNode(modifier) {
  override val children: List<VasdkNode> = listOf(child)
  private val cardRect = RectF()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize =
    child.measure(constraints, density, fontScale)

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val padR = modifier.padding.rightDp.dpToPx(density)
    val padB = modifier.padding.bottomDp.dpToPx(density)
    child.layout(left + padL, top + padT, right - padR, bottom - padB, density)
  }

  override fun drawContainerDecoration(canvas: Canvas, theme: VasdkTheme, density: Float) {
    val radius = (modifier.cornerRadiusDp ?: cornerRadiusDp).dpToPxFloat(density)
    cardRect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
    val c1 = startColor ?: theme.colors.surfaceVariant
    val c2 = endColor ?: theme.colors.surface
    fillPaint.shader = LinearGradient(
      cardRect.left, cardRect.top, cardRect.right, cardRect.bottom,
      c1, c2, Shader.TileMode.CLAMP,
    )
    canvas.drawRoundRect(cardRect, radius, radius, fillPaint)
    fillPaint.shader = null
    strokePaint.color = modifier.borderColor ?: VasdkTheme.withAlpha(theme.colors.primary, 0.35f)
    strokePaint.strokeWidth = modifier.borderWidthDp.dpToPxFloat(density)
    canvas.drawRoundRect(cardRect, radius, radius, strokePaint)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    child.draw(canvas, theme, density, fontScale)
  }
}

/**
 * Native Canvas Bezier sparkline chart with translucent area gradient and glowing terminal node.
 */
class VasdkSparklineChart(
  val points: List<Float>,
  val heightDp: Float = 74f,
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
) : VasdkNode(modifier) {
  private val linePath = android.graphics.Path()
  private val areaPath = android.graphics.Path()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val w = if (constraints.maxWidthPx != Int.MAX_VALUE) constraints.maxWidthPx else 220f.dpToPx(density)
    return VasdkSize(w, heightDp.dpToPx(density))
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    if (points.size < 2) return
    val pad = 8f.dpToPxFloat(density)
    val left = bounds.left + pad
    val top = bounds.top + pad
    val right = bounds.right - pad
    val bottom = bounds.bottom - pad
    val w = (right - left).coerceAtLeast(1f)
    val h = (bottom - top).coerceAtLeast(1f)

    // Subtle horizontal guide lines
    strokePaint.color = VasdkTheme.withAlpha(theme.colors.border, 0.35f)
    strokePaint.strokeWidth = 0.8f.dpToPxFloat(density)
    canvas.drawLine(left, top + h * 0.5f, right, top + h * 0.5f, strokePaint)
    canvas.drawLine(left, bottom, right, bottom, strokePaint)

    val minVal = points.minOrNull() ?: 0f
    val maxVal = points.maxOrNull() ?: 1f
    val span = (maxVal - minVal).takeIf { it > 0.0001f } ?: 1f

    val coords = points.mapIndexed { idx, v ->
      val x = left + (idx.toFloat() / (points.lastIndex)) * w
      val norm = (v - minVal) / span
      val y = bottom - norm * (h * 0.85f) - (h * 0.08f)
      x to y
    }

    linePath.reset()
    areaPath.reset()
    linePath.moveTo(coords.first().first, coords.first().second)
    areaPath.moveTo(coords.first().first, bottom)
    areaPath.lineTo(coords.first().first, coords.first().second)

    for (i in 0 until coords.lastIndex) {
      val (x0, y0) = coords[i]
      val (x1, y1) = coords[i + 1]
      val cx = (x0 + x1) / 2f
      linePath.cubicTo(cx, y0, cx, y1, x1, y1)
      areaPath.cubicTo(cx, y0, cx, y1, x1, y1)
    }
    areaPath.lineTo(coords.last().first, bottom)
    areaPath.close()

    fillPaint.shader = LinearGradient(
      left, top, left, bottom,
      VasdkTheme.withAlpha(theme.colors.primary, 0.30f),
      VasdkTheme.withAlpha(theme.colors.primary, 0.02f),
      Shader.TileMode.CLAMP,
    )
    canvas.drawPath(areaPath, fillPaint)
    fillPaint.shader = null

    strokePaint.shader = LinearGradient(
      left, top, right, top,
      theme.colors.primary, theme.colors.secondary, Shader.TileMode.CLAMP,
    )
    strokePaint.strokeWidth = 2.5f.dpToPxFloat(density)
    strokePaint.strokeCap = Paint.Cap.ROUND
    canvas.drawPath(linePath, strokePaint)
    strokePaint.shader = null

    val (endX, endY) = coords.last()
    fillPaint.color = VasdkTheme.withAlpha(theme.colors.secondary, 0.25f)
    canvas.drawCircle(endX, endY, 7f.dpToPxFloat(density), fillPaint)
    fillPaint.color = theme.colors.secondary
    canvas.drawCircle(endX, endY, 3.5f.dpToPxFloat(density), fillPaint)
  }
}

/**
 * Native Canvas radial arc gauge for live performance and state visualization.
 */
class VasdkRadialGauge(
  val progress: Float,
  val centerText: String,
  val subtitle: String = "",
  val sizeDp: Float = 84f,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(modifier) {
  private val arcRect = RectF()
  private val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
  private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val px = sizeDp.dpToPx(density)
    return VasdkSize(px, px)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val strokeW = 7f.dpToPxFloat(density)
    val inset = strokeW / 2f + 2f.dpToPxFloat(density)
    arcRect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)

    strokePaint.shader = null
    strokePaint.color = theme.colors.surfaceVariant
    strokePaint.strokeWidth = strokeW
    strokePaint.strokeCap = Paint.Cap.ROUND
    canvas.drawArc(arcRect, 135f, 270f, false, strokePaint)

    val clamped = progress.coerceIn(0f, 1f)
    if (clamped > 0f) {
      strokePaint.shader = LinearGradient(
        arcRect.left, arcRect.top, arcRect.right, arcRect.bottom,
        theme.colors.primary, theme.colors.secondary, Shader.TileMode.CLAMP,
      )
      canvas.drawArc(arcRect, 135f, 270f * clamped, false, strokePaint)
      strokePaint.shader = null
    }

    val cx = (bounds.left + bounds.right) / 2f
    val cy = (bounds.top + bounds.bottom) / 2f
    valuePaint.textSize = 16f * density * fontScale
    valuePaint.typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
    valuePaint.color = theme.colors.onSurface
    valuePaint.textAlign = Paint.Align.CENTER
    val valBaseline = cy - ((valuePaint.descent() + valuePaint.ascent()) / 2f) - if (subtitle.isNotBlank()) 4f.dpToPxFloat(density) else 0f
    canvas.drawText(centerText, cx, valBaseline, valuePaint)

    if (subtitle.isNotBlank()) {
      subPaint.textSize = 10f * density * fontScale
      subPaint.color = theme.colors.onSurfaceMuted
      subPaint.textAlign = Paint.Align.CENTER
      canvas.drawText(subtitle, cx, valBaseline + 13f.dpToPxFloat(density), subPaint)
    }
  }
}

class VasdkSpacer(
  val widthDp: Float = 0f,
  val heightDp: Float = 0f,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(modifier) {
  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize =
    VasdkSize(widthDp.dpToPx(density), heightDp.dpToPx(density))
}

class VasdkDivider(
  val thicknessDp: Float = 1f,
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
) : VasdkNode(modifier) {
  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val w = if (constraints.maxWidthPx != Int.MAX_VALUE) constraints.maxWidthPx else 100f.dpToPx(density)
    return VasdkSize(w, thicknessDp.dpToPx(density).coerceAtLeast(1))
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    fillPaint.shader = null
    fillPaint.color = theme.colors.border
    canvas.drawRect(
      bounds.left.toFloat(),
      bounds.top.toFloat(),
      bounds.right.toFloat(),
      bounds.bottom.toFloat(),
      fillPaint,
    )
  }
}
