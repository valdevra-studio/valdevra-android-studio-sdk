package com.valdevra.vas.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Marker interface for accessibility checkable nodes (`VasdkCheckbox`, `VasdkRadioButton`).
 */
interface VasdkCheckable {
  val isCheckedState: Boolean
}

/**
 * Accessible native checkbox with 48dp minimum touch target, vector checkmark, and optional label.
 */
class VasdkCheckbox(
  val checked: Boolean,
  val label: String = "",
  val onCheckedChange: (Boolean) -> Unit,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(if (modifier.onClick == null) modifier.clickable { onCheckedChange(!checked) } else modifier), VasdkCheckable {

  override val isCheckedState: Boolean get() = checked
  private val boxRect = RectF()
  private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val boxEnvelope = 48f.dpToPx(density)
    if (label.isEmpty()) return VasdkSize(boxEnvelope, boxEnvelope)
    textPaint.textSize = 14f * density * fontScale
    val labelW = textPaint.measureText(label).roundToInt() + 12f.dpToPx(density)
    return VasdkSize(boxEnvelope + labelW, boxEnvelope)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val boxSize = 20f.dpToPxFloat(density)
    val boxLeft = bounds.left + 12f.dpToPxFloat(density)
    val cy = (bounds.top + bounds.bottom) / 2f
    boxRect.set(boxLeft, cy - boxSize / 2f, boxLeft + boxSize, cy + boxSize / 2f)
    val radius = 5f.dpToPxFloat(density)

    if (checked) {
      fillPaint.shader = null
      fillPaint.color = theme.colors.primary
      canvas.drawRoundRect(boxRect, radius, radius, fillPaint)

      strokePaint.shader = null
      strokePaint.color = theme.colors.onPrimary
      strokePaint.strokeWidth = 2.2f.dpToPxFloat(density)
      strokePaint.strokeCap = Paint.Cap.ROUND
      strokePaint.strokeJoin = Paint.Join.ROUND
      val x1 = boxRect.left + boxSize * 0.22f
      val y1 = boxRect.top + boxSize * 0.52f
      val x2 = boxRect.left + boxSize * 0.43f
      val y2 = boxRect.top + boxSize * 0.72f
      val x3 = boxRect.left + boxSize * 0.78f
      val y3 = boxRect.top + boxSize * 0.30f
      canvas.drawLine(x1, y1, x2, y2, strokePaint)
      canvas.drawLine(x2, y2, x3, y3, strokePaint)
    } else {
      strokePaint.shader = null
      strokePaint.color = theme.colors.border
      strokePaint.strokeWidth = 1.75f.dpToPxFloat(density)
      canvas.drawRoundRect(boxRect, radius, radius, strokePaint)
    }

    if (label.isNotEmpty()) {
      textPaint.textSize = 14f * density * fontScale
      textPaint.color = theme.colors.onSurface
      val textX = boxRect.right + 12f.dpToPxFloat(density)
      val baselineY = cy - ((textPaint.descent() + textPaint.ascent()) / 2f)
      canvas.drawText(label, textX, baselineY, textPaint)
    }
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: "${label.ifEmpty { "Checkbox" }} ${if (checked) "checked" else "unchecked"}")
  }
}

/**
 * Accessible native radio button with 48dp touch target and inner selection dot.
 */
class VasdkRadioButton(
  val selected: Boolean,
  val label: String = "",
  val onSelect: () -> Unit,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(if (modifier.onClick == null) modifier.clickable(onSelect) else modifier), VasdkCheckable {

  override val isCheckedState: Boolean get() = selected
  private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val minEnvelope = 48f.dpToPx(density)
    if (label.isEmpty()) return VasdkSize(minEnvelope, minEnvelope)
    textPaint.textSize = 14f * density * fontScale
    val labelW = textPaint.measureText(label).roundToInt() + 12f.dpToPx(density)
    return VasdkSize(minEnvelope + labelW, minEnvelope)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val outerR = 10f.dpToPxFloat(density)
    val cx = bounds.left + 22f.dpToPxFloat(density)
    val cy = (bounds.top + bounds.bottom) / 2f
    strokePaint.shader = null
    strokePaint.color = if (selected) theme.colors.primary else theme.colors.border
    strokePaint.strokeWidth = 2f.dpToPxFloat(density)
    canvas.drawCircle(cx, cy, outerR, strokePaint)

    if (selected) {
      fillPaint.shader = null
      fillPaint.color = theme.colors.primary
      canvas.drawCircle(cx, cy, 5f.dpToPxFloat(density), fillPaint)
    }

    if (label.isNotEmpty()) {
      textPaint.textSize = 14f * density * fontScale
      textPaint.color = theme.colors.onSurface
      val baselineY = cy - ((textPaint.descent() + textPaint.ascent()) / 2f)
      canvas.drawText(label, cx + outerR + 12f.dpToPxFloat(density), baselineY, textPaint)
    }
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: "${label.ifEmpty { "Option" }} ${if (selected) "selected" else "unselected"}")
  }
}

/**
 * Interactive filter/assist pill chip with 48dp accessible height envelope.
 */
class VasdkChip(
  val label: String,
  val selected: Boolean = false,
  val onClick: () -> Unit,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(if (modifier.onClick == null) modifier.clickable(onClick) else modifier) {

  private val pillRect = RectF()
  private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    textPaint.textSize = 13f * density * fontScale
    textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, if (selected) Typeface.BOLD else Typeface.NORMAL)
    val w = max(48f.dpToPx(density), textPaint.measureText(label).roundToInt() + 28f.dpToPx(density))
    return VasdkSize(w, 48f.dpToPx(density))
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val pillH = 34f.dpToPxFloat(density)
    val cy = (bounds.top + bounds.bottom) / 2f
    pillRect.set(bounds.left.toFloat(), cy - pillH / 2f, bounds.right.toFloat(), cy + pillH / 2f)
    val r = pillH / 2f

    fillPaint.shader = null
    fillPaint.color = if (selected) VasdkTheme.withAlpha(theme.colors.primary, 0.18f) else theme.colors.surfaceVariant
    canvas.drawRoundRect(pillRect, r, r, fillPaint)

    strokePaint.shader = null
    strokePaint.color = if (selected) theme.colors.primary else theme.colors.border
    strokePaint.strokeWidth = 1.2f.dpToPxFloat(density)
    canvas.drawRoundRect(pillRect, r, r, strokePaint)

    textPaint.textSize = 13f * density * fontScale
    textPaint.typeface = Typeface.create(Typeface.SANS_SERIF, if (selected) Typeface.BOLD else Typeface.NORMAL)
    textPaint.color = if (selected) theme.colors.primary else theme.colors.onSurface
    textPaint.textAlign = Paint.Align.CENTER
    val baselineY = cy - ((textPaint.descent() + textPaint.ascent()) / 2f)
    canvas.drawText(label, (bounds.left + bounds.right) / 2f, baselineY, textPaint)
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: label)
  }
}

/**
 * Horizontal segmented selector with equally sized clickable option segments.
 */
class VasdkSegmentedControl(
  val options: List<String>,
  val selectedIndex: Int,
  val onSelect: (Int) -> Unit,
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
) : VasdkNode(modifier) {

  private val segmentNodes: List<VasdkText> = options.mapIndexed { idx, label ->
    val active = idx == selectedIndex
    VasdkText(
      text = label,
      style = VasdkTextStyle(13f, bold = active),
      alignment = android.text.Layout.Alignment.ALIGN_CENTER,
      modifier = VasdkModifier.Empty
        .fillMaxWidth()
        .weight(1f)
        .padding(horizontalDp = 8f, verticalDp = 12f)
        .semantics(description = "$label segment", tag = modifier.testTag?.let { "${it}_$idx" })
        .clickable { onSelect(idx) },
    )
  }

  override val children: List<VasdkNode> get() = segmentNodes
  private val bgRect = RectF()
  private val activeRect = RectF()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val totalW = if (constraints.maxWidthPx != Int.MAX_VALUE) constraints.maxWidthPx else 260f.dpToPx(density)
    val segW = if (options.isNotEmpty()) totalW / options.size else totalW
    val segConstraints = VasdkConstraints(segW, segW, 48f.dpToPx(density), Int.MAX_VALUE)
    var maxH = 48f.dpToPx(density)
    for (seg in segmentNodes) {
      val s = seg.measure(segConstraints, density, fontScale)
      maxH = max(maxH, s.heightPx)
    }
    return VasdkSize(totalW, maxH)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    if (segmentNodes.isEmpty()) return
    val segW = (right - left) / segmentNodes.size
    segmentNodes.forEachIndexed { idx, node ->
      val l = left + idx * segW
      val r = if (idx == segmentNodes.lastIndex) right else l + segW
      node.layout(l, top, r, bottom, density)
    }
  }

  override fun drawContainerDecoration(canvas: Canvas, theme: VasdkTheme, density: Float) {
    val r = (modifier.cornerRadiusDp ?: 12f).dpToPxFloat(density)
    bgRect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
    fillPaint.shader = null
    fillPaint.color = theme.colors.surfaceVariant
    canvas.drawRoundRect(bgRect, r, r, fillPaint)
    strokePaint.color = theme.colors.border
    strokePaint.strokeWidth = 1f.dpToPxFloat(density)
    canvas.drawRoundRect(bgRect, r, r, strokePaint)

    val active = segmentNodes.getOrNull(selectedIndex)
    if (active != null) {
      val inset = 3f.dpToPxFloat(density)
      activeRect.set(
        active.bounds.left + inset,
        active.bounds.top + inset,
        active.bounds.right - inset,
        active.bounds.bottom - inset,
      )
      fillPaint.color = theme.colors.primary
      canvas.drawRoundRect(activeRect, (r - inset).coerceAtLeast(4f), (r - inset).coerceAtLeast(4f), fillPaint)
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    segmentNodes.forEachIndexed { idx, textNode ->
      val active = idx == selectedIndex
      val color = if (active) theme.colors.onPrimary else theme.colors.onSurface
      textNode.drawWithRuntimeColor(canvas, color, theme, density, fontScale)
    }
  }
}

/**
 * Horizontal tab strip with active bottom indicator line.
 */
class VasdkTabs(
  val tabs: List<String>,
  val selectedIndex: Int,
  val onSelect: (Int) -> Unit,
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
) : VasdkNode(modifier) {

  private val tabNodes: List<VasdkText> = tabs.mapIndexed { idx, label ->
    VasdkText(
      text = label,
      style = VasdkTextStyle(13f, bold = idx == selectedIndex),
      alignment = android.text.Layout.Alignment.ALIGN_CENTER,
      modifier = VasdkModifier.Empty
        .fillMaxWidth()
        .padding(horizontalDp = 8f, verticalDp = 12f)
        .semantics(description = "$label tab", tag = modifier.testTag?.let { "${it}_$idx" })
        .clickable { onSelect(idx) },
    )
  }

  override val children: List<VasdkNode> get() = tabNodes

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val totalW = if (constraints.maxWidthPx != Int.MAX_VALUE) constraints.maxWidthPx else 260f.dpToPx(density)
    val tabW = if (tabNodes.isNotEmpty()) totalW / tabNodes.size else totalW
    var maxH = 48f.dpToPx(density)
    for (tab in tabNodes) {
      val s = tab.measure(VasdkConstraints(tabW, tabW, 48f.dpToPx(density), Int.MAX_VALUE), density, fontScale)
      maxH = max(maxH, s.heightPx)
    }
    return VasdkSize(totalW, maxH)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    if (tabNodes.isEmpty()) return
    val tabW = (right - left) / tabNodes.size
    tabNodes.forEachIndexed { idx, node ->
      val l = left + idx * tabW
      val r = if (idx == tabNodes.lastIndex) right else l + tabW
      node.layout(l, top, r, bottom, density)
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    strokePaint.shader = null
    strokePaint.color = theme.colors.border
    strokePaint.strokeWidth = 1f.dpToPxFloat(density)
    canvas.drawLine(bounds.left.toFloat(), bounds.bottom.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), strokePaint)

    tabNodes.forEachIndexed { idx, textNode ->
      val active = idx == selectedIndex
      val color = if (active) theme.colors.primary else theme.colors.onSurfaceMuted
      textNode.drawWithRuntimeColor(canvas, color, theme, density, fontScale)

      if (active) {
        fillPaint.shader = null
        fillPaint.color = theme.colors.primary
        val barH = 3f.dpToPxFloat(density)
        canvas.drawRect(textNode.bounds.left + 8f, textNode.bounds.bottom - barH, textNode.bounds.right - 8f, textNode.bounds.bottom.toFloat(), fillPaint)
      }
    }
  }
}

/**
 * Multi-line wrapping horizontal flow container.
 */
class VasdkFlowRow(
  val horizontalSpacingDp: Float = 8f,
  val verticalSpacingDp: Float = 8f,
  override val children: List<VasdkNode> = emptyList(),
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(modifier) {

  private data class PlacedRow(val items: List<VasdkNode>, val rowHeightPx: Int)
  private val placedRows = mutableListOf<PlacedRow>()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    placedRows.clear()
    val maxW = constraints.maxWidthPx
    val hSpace = horizontalSpacingDp.dpToPx(density)
    val vSpace = verticalSpacingDp.dpToPx(density)

    var currentRow = mutableListOf<VasdkNode>()
    var currentRowW = 0
    var currentRowH = 0
    var widestRow = constraints.minWidthPx
    var totalH = 0

    for (child in children) {
      val s = child.measure(VasdkConstraints(0, maxW, 0, constraints.maxHeightPx), density, fontScale)
      val needed = if (currentRow.isEmpty()) s.widthPx else hSpace + s.widthPx
      if (currentRow.isNotEmpty() && maxW != Int.MAX_VALUE && currentRowW + needed > maxW) {
        placedRows.add(PlacedRow(currentRow.toList(), currentRowH))
        widestRow = max(widestRow, currentRowW)
        totalH += currentRowH + vSpace
        currentRow = mutableListOf(child)
        currentRowW = s.widthPx
        currentRowH = s.heightPx
      } else {
        currentRow.add(child)
        currentRowW += needed
        currentRowH = max(currentRowH, s.heightPx)
      }
    }
    if (currentRow.isNotEmpty()) {
      placedRows.add(PlacedRow(currentRow.toList(), currentRowH))
      widestRow = max(widestRow, currentRowW)
      totalH += currentRowH
    }
    return VasdkSize(widestRow, totalH)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val hSpace = horizontalSpacingDp.dpToPx(density)
    val vSpace = verticalSpacingDp.dpToPx(density)

    var cursorY = top + padT
    for (row in placedRows) {
      var cursorX = left + padL
      for (child in row.items) {
        val cw = child.measuredSize.widthPx
        val ch = child.measuredSize.heightPx
        val childTop = cursorY + (row.rowHeightPx - ch) / 2
        child.layout(cursorX, childTop, cursorX + cw, childTop + ch, density)
        cursorX += cw + hSpace
      }
      cursorY += row.rowHeightPx + vSpace
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    for (child in children) {
      child.draw(canvas, theme, density, fontScale)
    }
  }
}

/**
 * Uniform column-count grid container.
 */
class VasdkGrid(
  val columns: Int = 2,
  val horizontalSpacingDp: Float = 8f,
  val verticalSpacingDp: Float = 8f,
  override val children: List<VasdkNode> = emptyList(),
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
) : VasdkNode(modifier) {

  private val cols = columns.coerceAtLeast(1)
  private val rowHeights = mutableListOf<Int>()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    rowHeights.clear()
    val hSpace = horizontalSpacingDp.dpToPx(density)
    val vSpace = verticalSpacingDp.dpToPx(density)
    val availW = if (constraints.maxWidthPx != Int.MAX_VALUE) constraints.maxWidthPx else 320f.dpToPx(density)
    val cellW = ((availW - hSpace * (cols - 1)).coerceAtLeast(cols)) / cols
    val cellConstraints = VasdkConstraints(cellW, cellW, 0, constraints.maxHeightPx)

    var totalH = 0
    var rowMaxH = 0
    children.forEachIndexed { idx, child ->
      val s = child.measure(cellConstraints, density, fontScale)
      rowMaxH = max(rowMaxH, s.heightPx)
      if ((idx + 1) % cols == 0 || idx == children.lastIndex) {
        rowHeights.add(rowMaxH)
        totalH += rowMaxH
        if (idx < children.lastIndex) totalH += vSpace
        rowMaxH = 0
      }
    }
    return VasdkSize(availW, totalH)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val padR = modifier.padding.rightDp.dpToPx(density)
    val hSpace = horizontalSpacingDp.dpToPx(density)
    val vSpace = verticalSpacingDp.dpToPx(density)
    val contentW = (right - left - padL - padR).coerceAtLeast(0)
    val cellW = ((contentW - hSpace * (cols - 1)).coerceAtLeast(cols)) / cols

    var cursorY = top + padT
    rowHeights.forEachIndexed { rowIdx, rowH ->
      for (colIdx in 0 until cols) {
        val childIdx = rowIdx * cols + colIdx
        if (childIdx >= children.size) break
        val child = children[childIdx]
        val l = left + padL + colIdx * (cellW + hSpace)
        child.layout(l, cursorY, l + cellW, cursorY + min(child.measuredSize.heightPx, rowH), density)
      }
      cursorY += rowH + vSpace
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    for (child in children) {
      child.draw(canvas, theme, density, fontScale)
    }
  }
}

/**
 * Collapsible disclosure section with clickable header and chevron indicator.
 */
class VasdkExpandablePanel(
  val title: String,
  val expanded: Boolean,
  val onToggle: () -> Unit,
  val content: VasdkNode,
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
) : VasdkNode(modifier) {

  private val headerNode = VasdkRow(
    modifier = VasdkModifier.Empty
      .fillMaxWidth()
      .padding(horizontalDp = 12f, verticalDp = 12f)
      .semantics(description = "$title ${if (expanded) "expanded" else "collapsed"}", tag = modifier.testTag?.let { "${it}_header" })
      .clickable(onToggle),
    children = listOf(
      VasdkText(title, VasdkTextStyle(15f, bold = true), modifier = VasdkModifier.Empty.weight(1f)),
      VasdkText(if (expanded) "\u25B2" else "\u25BC", VasdkTextStyle(12f, bold = true), muted = true),
    ),
  )

  override val children: List<VasdkNode>
    get() = if (expanded) listOf(headerNode, content) else listOf(headerNode)

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val hs = headerNode.measure(constraints, density, fontScale)
    if (!expanded) return hs
    val cs = content.measure(constraints, density, fontScale)
    return VasdkSize(max(hs.widthPx, cs.widthPx), hs.heightPx + cs.heightPx)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val padR = modifier.padding.rightDp.dpToPx(density)
    val hBottom = top + padT + headerNode.measuredSize.heightPx
    headerNode.layout(left + padL, top + padT, right - padR, hBottom, density)
    if (expanded) {
      content.layout(left + padL, hBottom, right - padR, hBottom + content.measuredSize.heightPx, density)
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    headerNode.draw(canvas, theme, density, fontScale)
    if (expanded) {
      content.draw(canvas, theme, density, fontScale)
    }
  }
}

/**
 * Elevated modal dialog overlay with dimmed scrim, message, and confirm/dismiss buttons.
 */
class VasdkDialog(
  val title: String,
  val message: String,
  val confirmLabel: String = "OK",
  val dismissLabel: String? = "Cancel",
  val onConfirm: () -> Unit,
  val onDismiss: (() -> Unit)? = null,
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth().fillMaxHeight(),
) : VasdkNode(if (onDismiss != null && modifier.onClick == null) modifier.clickable(onDismiss) else modifier) {

  private val card = VasdkCard(
    modifier = VasdkModifier.Empty.padding(18f).width(300f).clickable {},
    cornerRadiusDp = 18f,
    child = VasdkColumn(
      spacingDp = 12f,
      children = listOf(
        VasdkText(title, VasdkTextStyle(18f, bold = true)),
        VasdkText(message, VasdkTextStyle(14f), muted = true),
        VasdkRow(
          spacingDp = 10f,
          modifier = VasdkModifier.Empty.fillMaxWidth(),
          children = buildList {
            add(VasdkSpacer(modifier = VasdkModifier.Empty.weight(1f)))
            if (dismissLabel != null && onDismiss != null) {
              add(
                VasdkButton(
                  label = dismissLabel,
                  primary = false,
                  modifier = VasdkModifier.Empty
                    .semantics("Dismiss dialog", "vasdk_dialog_dismiss")
                    .clickable(onDismiss),
                ),
              )
            }
            add(
              VasdkButton(
                label = confirmLabel,
                primary = true,
                modifier = VasdkModifier.Empty
                  .semantics("Confirm dialog", "vasdk_dialog_confirm")
                  .clickable(onConfirm),
              ),
            )
          },
        ),
      ),
    ),
  )

  override val children: List<VasdkNode> = listOf(card)

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val marginPx = 24f.dpToPx(density)
    val cardMaxW = if (constraints.maxWidthPx == Int.MAX_VALUE) Int.MAX_VALUE else (constraints.maxWidthPx - marginPx).coerceAtLeast(1)
    val cardMaxH = if (constraints.maxHeightPx == Int.MAX_VALUE) Int.MAX_VALUE else (constraints.maxHeightPx - marginPx).coerceAtLeast(1)
    card.measure(VasdkConstraints(0, cardMaxW, 0, cardMaxH), density, fontScale)
    val w = if (constraints.maxWidthPx != Int.MAX_VALUE) constraints.maxWidthPx else card.measuredSize.widthPx
    val h = if (constraints.maxHeightPx != Int.MAX_VALUE) constraints.maxHeightPx else card.measuredSize.heightPx
    return VasdkSize(w, h)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    val cw = card.measuredSize.widthPx
    val ch = card.measuredSize.heightPx
    val l = left + ((right - left - cw) / 2).coerceAtLeast(0)
    val t = top + ((bottom - top - ch) / 2).coerceAtLeast(0)
    card.layout(l, t, l + cw, t + ch, density)
  }

  override fun drawContainerDecoration(canvas: Canvas, theme: VasdkTheme, density: Float) {
    fillPaint.shader = null
    fillPaint.color = VasdkTheme.withAlpha(android.graphics.Color.BLACK, 0.45f)
    canvas.drawRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), fillPaint)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    card.draw(canvas, theme, density, fontScale)
  }
}

/**
 * Floating snackbar banner with optional action pill.
 */
class VasdkSnackbar(
  val message: String,
  val actionLabel: String? = null,
  val onAction: (() -> Unit)? = null,
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth().padding(horizontalDp = 14f, verticalDp = 10f),
) : VasdkNode(modifier) {

  private val row = VasdkRow(
    spacingDp = 12f,
    modifier = VasdkModifier.Empty.fillMaxWidth(),
    children = buildList {
      add(VasdkText(message, VasdkTextStyle(13f), modifier = VasdkModifier.Empty.weight(1f)))
      if (actionLabel != null && onAction != null) {
        add(
          VasdkButton(
            label = actionLabel,
            primary = true,
            modifier = VasdkModifier.Empty
              .semantics(actionLabel, "vasdk_snackbar_action")
              .clickable(onAction),
          ),
        )
      }
    },
  )

  override val children: List<VasdkNode> = listOf(row)
  private val bgRect = RectF()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val s = row.measure(constraints, density, fontScale)
    return VasdkSize(s.widthPx, max(48f.dpToPx(density), s.heightPx))
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    val padL = modifier.padding.leftDp.dpToPx(density)
    val padT = modifier.padding.topDp.dpToPx(density)
    val padR = modifier.padding.rightDp.dpToPx(density)
    val padB = modifier.padding.bottomDp.dpToPx(density)
    row.layout(left + padL, top + padT, right - padR, bottom - padB, density)
  }

  override fun drawContainerDecoration(canvas: Canvas, theme: VasdkTheme, density: Float) {
    val r = (modifier.cornerRadiusDp ?: 12f).dpToPxFloat(density)
    bgRect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
    fillPaint.shader = null
    fillPaint.color = modifier.backgroundColor ?: theme.colors.surfaceVariant
    canvas.drawRoundRect(bgRect, r, r, fillPaint)
    strokePaint.color = theme.colors.primary
    strokePaint.strokeWidth = 1f.dpToPxFloat(density)
    canvas.drawRoundRect(bgRect, r, r, strokePaint)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    row.draw(canvas, theme, density, fontScale)
  }
}

/**
 * Rich text span definition for [VasdkAnnotatedText].
 */
data class VasdkTextSpan(
  val text: String,
  val bold: Boolean = false,
  val italic: Boolean = false,
  val underline: Boolean = false,
  val color: Int? = null,
)

/**
 * Rich multi-styled inline text node backed by SpannableStringBuilder & StaticLayout.
 */
class VasdkAnnotatedText(
  val spans: List<VasdkTextSpan>,
  val baseSizeSp: Float = 14f,
  val alignment: android.text.Layout.Alignment = android.text.Layout.Alignment.ALIGN_NORMAL,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(modifier) {

  private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
  private var builtLayout: android.text.StaticLayout? = null
  private val plainText: String = spans.joinToString(separator = "") { it.text }

  private fun buildSpanned(): android.text.SpannableStringBuilder {
    val sb = android.text.SpannableStringBuilder()
    for (span in spans) {
      val start = sb.length
      sb.append(span.text)
      val end = sb.length
      if (span.bold && span.italic) {
        sb.setSpan(android.text.style.StyleSpan(Typeface.BOLD_ITALIC), start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      } else if (span.bold) {
        sb.setSpan(android.text.style.StyleSpan(Typeface.BOLD), start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      } else if (span.italic) {
        sb.setSpan(android.text.style.StyleSpan(Typeface.ITALIC), start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      }
      if (span.underline) {
        sb.setSpan(android.text.style.UnderlineSpan(), start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      }
      if (span.color != null) {
        sb.setSpan(android.text.style.ForegroundColorSpan(span.color), start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      }
    }
    return sb
  }

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    textPaint.textSize = baseSizeSp * density * fontScale
    val spanned = buildSpanned()
    val maxAvailW = if (constraints.maxWidthPx == Int.MAX_VALUE) {
      textPaint.measureText(plainText).roundToInt().coerceAtLeast(1)
    } else {
      constraints.maxWidthPx.coerceAtLeast(1)
    }
    val layout = android.text.StaticLayout.Builder.obtain(spanned, 0, spanned.length, textPaint, maxAvailW)
      .setAlignment(alignment)
      .setIncludePad(false)
      .build()
    builtLayout = layout
    var maxLineW = 0f
    for (i in 0 until layout.lineCount) {
      maxLineW = max(maxLineW, layout.getLineWidth(i))
    }
    val w = if (constraints.minWidthPx == constraints.maxWidthPx && constraints.maxWidthPx != Int.MAX_VALUE) {
      constraints.maxWidthPx
    } else {
      min(maxLineW.roundToInt(), maxAvailW)
    }
    return VasdkSize(w, layout.height)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val layout = builtLayout ?: return
    textPaint.color = theme.colors.onSurface
    val padL = modifier.padding.leftDp.dpToPxFloat(density)
    val padT = modifier.padding.topDp.dpToPxFloat(density)
    canvas.save()
    canvas.translate(bounds.left + padL, bounds.top + padT)
    layout.draw(canvas)
    canvas.restore()
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: plainText)
  }
}

/**
 * Circular icon action button enforcing minimum 48dp accessible touch target.
 */
class VasdkIconButton(
  val glyph: String,
  val tintColor: Int? = null,
  val onClick: () -> Unit,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(if (modifier.onClick == null) modifier.clickable(onClick) else modifier) {

  private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    textAlign = Paint.Align.CENTER
    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
  }

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val s = 48f.dpToPx(density)
    return VasdkSize(s, s)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val cx = (bounds.left + bounds.right) / 2f
    val cy = (bounds.top + bounds.bottom) / 2f
    val r = min(bounds.width, bounds.height) * 0.42f
    fillPaint.shader = null
    fillPaint.color = modifier.backgroundColor ?: theme.colors.surfaceVariant
    canvas.drawCircle(cx, cy, r, fillPaint)

    textPaint.textSize = 18f * density * fontScale
    textPaint.color = tintColor ?: theme.colors.onSurface
    val baseline = cy - ((textPaint.descent() + textPaint.ascent()) / 2f)
    canvas.drawText(glyph, cx, baseline, textPaint)
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: glyph)
  }
}

/**
 * Elevated floating action button supporting compact circular and extended pill styles.
 */
class VasdkFloatingActionButton(
  val glyph: String = "+",
  val label: String? = null,
  val onClick: () -> Unit,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(if (modifier.onClick == null) modifier.clickable(onClick) else modifier) {

  private val bgRect = RectF()
  private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
  }

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val h = 56f.dpToPx(density)
    if (label.isNullOrBlank()) return VasdkSize(h, h)
    textPaint.textSize = 14f * density * fontScale
    val w = h + textPaint.measureText(label).roundToInt() + 18f.dpToPx(density)
    return VasdkSize(w, h)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val r = 18f.dpToPxFloat(density)
    bgRect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
    fillPaint.shader = null
    fillPaint.color = modifier.backgroundColor ?: theme.colors.primary
    fillPaint.setShadowLayer(6f.dpToPxFloat(density), 0f, 3f.dpToPxFloat(density), VasdkTheme.withAlpha(android.graphics.Color.BLACK, 0.30f))
    canvas.drawRoundRect(bgRect, r, r, fillPaint)
    fillPaint.clearShadowLayer()

    textPaint.color = theme.colors.onPrimary
    val cy = (bounds.top + bounds.bottom) / 2f
    if (label.isNullOrBlank()) {
      textPaint.textSize = 22f * density * fontScale
      textPaint.textAlign = Paint.Align.CENTER
      val baseline = cy - ((textPaint.descent() + textPaint.ascent()) / 2f)
      canvas.drawText(glyph, (bounds.left + bounds.right) / 2f, baseline, textPaint)
    } else {
      textPaint.textSize = 15f * density * fontScale
      textPaint.textAlign = Paint.Align.LEFT
      val startX = bounds.left + 16f.dpToPxFloat(density)
      val baseline = cy - ((textPaint.descent() + textPaint.ascent()) / 2f)
      canvas.drawText("$glyph  $label", startX, baseline, textPaint)
    }
  }

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: (label ?: glyph))
  }
}

/**
 * Interactive native Canvas star rating selector with 48dp accessible row height.
 */
class VasdkRatingBar(
  val rating: Int,
  val maxStars: Int = 5,
  val onRatingChange: ((Int) -> Unit)? = null,
  modifier: VasdkModifier = VasdkModifier.Empty,
) : VasdkNode(modifier), VasdkDraggable {

  private val stars = maxStars.coerceAtLeast(1)
  private val starPath = android.graphics.Path()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val starStep = 36f.dpToPx(density)
    return VasdkSize(stars * starStep, 48f.dpToPx(density))
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    val step = bounds.width.toFloat() / stars.toFloat()
    val cy = (bounds.top + bounds.bottom) / 2f
    val outerR = min(step * 0.38f, bounds.height * 0.32f)
    val innerR = outerR * 0.44f
    for (i in 0 until stars) {
      val cx = bounds.left + step * (i + 0.5f)
      buildStarPath(cx, cy, outerR, innerR)
      val filled = (i + 1) <= rating
      fillPaint.shader = null
      fillPaint.color = if (filled) theme.colors.warning else theme.colors.surfaceVariant
      canvas.drawPath(starPath, fillPaint)
      strokePaint.shader = null
      strokePaint.color = if (filled) theme.colors.warning else theme.colors.border
      strokePaint.strokeWidth = 1.2f.dpToPxFloat(density)
      canvas.drawPath(starPath, strokePaint)
    }
  }

  private fun buildStarPath(cx: Float, cy: Float, outerR: Float, innerR: Float) {
    starPath.reset()
    val totalPoints = 10
    for (p in 0 until totalPoints) {
      val angle = Math.toRadians((p * 36 - 90).toDouble())
      val r = if (p % 2 == 0) outerR else innerR
      val px = cx + (kotlin.math.cos(angle) * r).toFloat()
      val py = cy + (kotlin.math.sin(angle) * r).toFloat()
      if (p == 0) starPath.moveTo(px, py) else starPath.lineTo(px, py)
    }
    starPath.close()
  }

  private fun updateRatingAt(x: Float) {
    val cb = onRatingChange ?: return
    val step = (bounds.width.toFloat() / stars.toFloat()).coerceAtLeast(1f)
    val selected = (((x - bounds.left) / step).toInt() + 1).coerceIn(1, stars)
    cb(selected)
  }

  override fun hitTest(x: Float, y: Float): VasdkNode? {
    val localX = toLocalX(x)
    val localY = toLocalY(y)
    return if (containsLocalPoint(localX, localY)) this else null
  }

  override fun onDragStart(x: Float, y: Float): Boolean {
    if (onRatingChange == null) return false
    updateRatingAt(x)
    return true
  }

  override fun onDragMove(x: Float, y: Float): Boolean {
    if (onRatingChange == null) return false
    updateRatingAt(x)
    return true
  }

  override fun onDragEnd() {}

  override fun collectSemantics(out: MutableList<String>) {
    out.add(modifier.contentDescription ?: "Rating $rating of $stars")
  }
}

/**
 * Bottom-docked modal sheet container with scrim backdrop, drag handle, and arbitrary content node.
 */
class VasdkBottomSheet(
  val title: String? = null,
  val onDismiss: () -> Unit,
  val content: VasdkNode,
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth().fillMaxHeight(),
) : VasdkNode(if (modifier.onClick == null) modifier.clickable(onDismiss) else modifier) {

  private val sheetBody = VasdkColumn(
    spacingDp = 12f,
    modifier = VasdkModifier.Empty.fillMaxWidth().padding(18f).clickable {},
    children = buildList {
      if (!title.isNullOrBlank()) {
        add(VasdkText(title, VasdkTextStyle(17f, bold = true)))
      }
      add(content)
    },
  )

  override val children: List<VasdkNode> = listOf(sheetBody)
  private val sheetRect = RectF()
  private val handleRect = RectF()
  private var sheetSurfaceTopPx: Float = 0f

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    sheetBody.measure(VasdkConstraints(constraints.minWidthPx, constraints.maxWidthPx, 0, constraints.maxHeightPx), density, fontScale)
    val w = if (constraints.maxWidthPx != Int.MAX_VALUE) constraints.maxWidthPx else sheetBody.measuredSize.widthPx
    val h = if (constraints.maxHeightPx != Int.MAX_VALUE) constraints.maxHeightPx else sheetBody.measuredSize.heightPx + 28f.dpToPx(density)
    return VasdkSize(w, h)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    val bodyH = sheetBody.measuredSize.heightPx
    val sheetTop = (bottom - bodyH - 18f.dpToPx(density)).coerceAtLeast(top)
    sheetSurfaceTopPx = sheetTop.toFloat()
    sheetBody.layout(left, sheetTop + 18f.dpToPx(density), right, bottom, density)
  }

  override fun hitTest(x: Float, y: Float): VasdkNode? {
    val localX = toLocalX(x)
    val localY = toLocalY(y)
    if (!containsLocalPoint(localX, localY)) return null
    val childHit = sheetBody.hitTest(localX, localY)
    if (childHit != null) return childHit
    if (localY >= sheetSurfaceTopPx) return sheetBody
    return if (modifier.onClick != null || modifier.onLongClick != null || modifier.onDoubleClick != null) this else null
  }

  override fun drawContainerDecoration(canvas: Canvas, theme: VasdkTheme, density: Float) {
    fillPaint.shader = null
    fillPaint.color = VasdkTheme.withAlpha(android.graphics.Color.BLACK, 0.42f)
    canvas.drawRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), fillPaint)

    val sheetTop = (sheetBody.bounds.top - 18f.dpToPxFloat(density)).coerceAtLeast(bounds.top.toFloat())
    val r = 22f.dpToPxFloat(density)
    sheetRect.set(bounds.left.toFloat(), sheetTop, bounds.right.toFloat(), bounds.bottom.toFloat())
    fillPaint.color = theme.colors.surface
    canvas.drawRoundRect(sheetRect, r, r, fillPaint)

    val handleW = 36f.dpToPxFloat(density)
    val handleH = 4f.dpToPxFloat(density)
    val cx = (bounds.left + bounds.right) / 2f
    handleRect.set(cx - handleW / 2f, sheetTop + 8f.dpToPxFloat(density), cx + handleW / 2f, sheetTop + 8f.dpToPxFloat(density) + handleH)
    fillPaint.color = theme.colors.border
    canvas.drawRoundRect(handleRect, handleH / 2f, handleH / 2f, fillPaint)
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    sheetBody.draw(canvas, theme, density, fontScale)
  }
}

data class VasdkNavItem(val label: String, val glyph: String = "•")

/**
 * Bottom navigation bar with active pill highlight and 48dp+ accessible items.
 */
class VasdkNavigationBar(
  val items: List<VasdkNavItem>,
  val selectedIndex: Int,
  val onSelect: (Int) -> Unit,
  modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
) : VasdkNode(modifier) {

  private val itemNodes: List<VasdkNode> = items.mapIndexed { idx, item ->
    VasdkColumn(
      spacingDp = 2f,
      horizontalAlignment = VasdkAlignment.CENTER,
      modifier = VasdkModifier.Empty
        .weight(1f)
        .padding(horizontalDp = 4f, verticalDp = 8f)
        .semantics(description = "${item.label} navigation item", tag = modifier.testTag?.let { "${it}_$idx" })
        .clickable { onSelect(idx) },
      children = listOf(
        VasdkText(item.glyph, VasdkTextStyle(16f, bold = idx == selectedIndex), alignment = android.text.Layout.Alignment.ALIGN_CENTER),
        VasdkText(item.label, VasdkTextStyle(11f, bold = idx == selectedIndex), alignment = android.text.Layout.Alignment.ALIGN_CENTER),
      ),
    )
  }

  override val children: List<VasdkNode> get() = itemNodes
  private val barRect = RectF()
  private val pillRect = RectF()

  override fun measureContent(constraints: VasdkConstraints, density: Float, fontScale: Float): VasdkSize {
    val totalW = if (constraints.maxWidthPx != Int.MAX_VALUE) constraints.maxWidthPx else 320f.dpToPx(density)
    val itemW = if (itemNodes.isNotEmpty()) totalW / itemNodes.size else totalW
    var maxH = 60f.dpToPx(density)
    for (item in itemNodes) {
      val s = item.measure(VasdkConstraints(itemW, itemW, 48f.dpToPx(density), Int.MAX_VALUE), density, fontScale)
      maxH = max(maxH, s.heightPx)
    }
    return VasdkSize(totalW, maxH)
  }

  override fun layout(left: Int, top: Int, right: Int, bottom: Int, density: Float) {
    super.layout(left, top, right, bottom, density)
    if (itemNodes.isEmpty()) return
    val itemW = (right - left) / itemNodes.size
    itemNodes.forEachIndexed { idx, node ->
      val l = left + idx * itemW
      val r = if (idx == itemNodes.lastIndex) right else l + itemW
      node.layout(l, top, r, bottom, density)
    }
  }

  override fun drawContainerDecoration(canvas: Canvas, theme: VasdkTheme, density: Float) {
    barRect.set(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat())
    fillPaint.shader = null
    fillPaint.color = modifier.backgroundColor ?: theme.colors.surface
    canvas.drawRect(barRect, fillPaint)
    strokePaint.color = theme.colors.border
    strokePaint.strokeWidth = 1f.dpToPxFloat(density)
    canvas.drawLine(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.top.toFloat(), strokePaint)

    val active = itemNodes.getOrNull(selectedIndex)
    if (active != null) {
      val pad = 8f.dpToPxFloat(density)
      pillRect.set(active.bounds.left + pad, active.bounds.top + pad, active.bounds.right - pad, active.bounds.bottom - pad)
      fillPaint.color = VasdkTheme.withAlpha(theme.colors.primary, 0.14f)
      canvas.drawRoundRect(pillRect, 14f.dpToPxFloat(density), 14f.dpToPxFloat(density), fillPaint)
    }
  }

  override fun drawContent(canvas: Canvas, theme: VasdkTheme, density: Float, fontScale: Float) {
    for (node in itemNodes) {
      node.draw(canvas, theme, density, fontScale)
    }
  }
}
