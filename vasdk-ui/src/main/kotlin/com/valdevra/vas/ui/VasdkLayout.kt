package com.valdevra.vas.ui

import kotlin.math.roundToInt

data class VasdkConstraints(
  val minWidthPx: Int = 0,
  val maxWidthPx: Int = Int.MAX_VALUE,
  val minHeightPx: Int = 0,
  val maxHeightPx: Int = Int.MAX_VALUE,
) {
  fun constrainWidth(w: Int): Int = w.coerceIn(minWidthPx, maxWidthPx.coerceAtLeast(minWidthPx))
  fun constrainHeight(h: Int): Int = h.coerceIn(minHeightPx, maxHeightPx.coerceAtLeast(minHeightPx))
}

data class VasdkSize(val widthPx: Int, val heightPx: Int)

data class VasdkRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
  val width: Int get() = right - left
  val height: Int get() = bottom - top
  fun contains(x: Float, y: Float): Boolean = x >= left && x <= right && y >= top && y <= bottom
}

data class VasdkEdgeInsets(
  val leftDp: Float = 0f,
  val topDp: Float = 0f,
  val rightDp: Float = 0f,
  val bottomDp: Float = 0f,
) {
  constructor(allDp: Float) : this(allDp, allDp, allDp, allDp)
  constructor(horizontalDp: Float, verticalDp: Float) : this(horizontalDp, verticalDp, horizontalDp, verticalDp)

  fun horizontalPx(density: Float): Int = ((leftDp + rightDp) * density).roundToInt()
  fun verticalPx(density: Float): Int = ((topDp + bottomDp) * density).roundToInt()
}

enum class VasdkAlignment { START, CENTER, END }

sealed class VasdkClipShape {
  data object Circle : VasdkClipShape()
  data class Rounded(val radiusDp: Float) : VasdkClipShape()
}

data class VasdkModifier(
  val padding: VasdkEdgeInsets = VasdkEdgeInsets(),
  val fillMaxWidth: Boolean = false,
  val fillMaxHeight: Boolean = false,
  val widthDp: Float? = null,
  val heightDp: Float? = null,
  val aspectRatio: Float? = null,
  val weight: Float = 0f,
  val offsetXDp: Float = 0f,
  val offsetYDp: Float = 0f,
  val backgroundColor: Int? = null,
  val borderColor: Int? = null,
  val borderWidthDp: Float = 1f,
  val cornerRadiusDp: Float? = null,
  val shadowElevationDp: Float = 0f,
  val clipShape: VasdkClipShape? = null,
  val alpha: Float = 1f,
  val scaleX: Float = 1f,
  val scaleY: Float = 1f,
  val rotationDeg: Float = 0f,
  val translationXDp: Float = 0f,
  val translationYDp: Float = 0f,
  val contentDescription: String? = null,
  val testTag: String? = null,
  val onClick: (() -> Unit)? = null,
  val onLongClick: (() -> Unit)? = null,
  val onDoubleClick: (() -> Unit)? = null,
) {
  fun padding(allDp: Float) = copy(padding = VasdkEdgeInsets(allDp))
  fun padding(horizontalDp: Float, verticalDp: Float) = copy(padding = VasdkEdgeInsets(horizontalDp, verticalDp))
  fun fillMaxWidth() = copy(fillMaxWidth = true)
  fun fillMaxHeight() = copy(fillMaxHeight = true)
  fun width(dp: Float) = copy(widthDp = dp)
  fun height(dp: Float) = copy(heightDp = dp)
  fun aspectRatio(ratio: Float) = copy(aspectRatio = ratio.takeIf { it > 0f })
  fun weight(w: Float) = copy(weight = w)
  fun offset(xDp: Float = 0f, yDp: Float = 0f) = copy(offsetXDp = xDp, offsetYDp = yDp)
  fun background(color: Int) = copy(backgroundColor = color)
  fun border(color: Int, widthDp: Float = 1f) = copy(borderColor = color, borderWidthDp = widthDp)
  fun cornerRadius(dp: Float) = copy(cornerRadiusDp = dp)
  fun shadow(elevationDp: Float) = copy(shadowElevationDp = elevationDp.coerceAtLeast(0f))
  fun clipCircle() = copy(clipShape = VasdkClipShape.Circle)
  fun clipRounded(radiusDp: Float) = copy(clipShape = VasdkClipShape.Rounded(radiusDp.coerceAtLeast(0f)))
  fun alpha(value: Float) = copy(alpha = value.coerceIn(0f, 1f))
  fun scale(sx: Float, sy: Float = sx) = copy(scaleX = sx, scaleY = sy)
  fun rotation(degrees: Float) = copy(rotationDeg = degrees)
  fun translation(xDp: Float = 0f, yDp: Float = 0f) = copy(translationXDp = xDp, translationYDp = yDp)
  fun semantics(description: String? = contentDescription, tag: String? = testTag) =
    copy(contentDescription = description, testTag = tag)
  fun clickable(action: () -> Unit) = copy(onClick = action)
  fun longClickable(action: () -> Unit) = copy(onLongClick = action)
  fun doubleClickable(action: () -> Unit) = copy(onDoubleClick = action)

  companion object {
    val Empty = VasdkModifier()
  }
}

internal fun Float.dpToPx(density: Float): Int = (this * density).roundToInt()
internal fun Float.dpToPxFloat(density: Float): Float = this * density
