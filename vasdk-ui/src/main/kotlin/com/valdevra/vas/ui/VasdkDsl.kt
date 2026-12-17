package com.valdevra.vas.ui

import com.valdevra.vas.concurrency.VasdkMutableState
import com.valdevra.vas.core.VasdkDisposable

/**
 * Declarative Kotlin DSL for building independent VASDK UI trees without external UI frameworks.
 */
@DslMarker
annotation class VasdkUiDsl

@VasdkUiDsl
class VasdkContainerScope {
  private val nodes = mutableListOf<VasdkNode>()

  fun add(node: VasdkNode) {
    nodes.add(node)
  }

  fun column(
    modifier: VasdkModifier = VasdkModifier.Empty,
    spacingDp: Float = 8f,
    alignment: VasdkAlignment = VasdkAlignment.START,
    block: VasdkContainerScope.() -> Unit,
  ) {
    val childScope = VasdkContainerScope().apply(block)
    nodes.add(VasdkColumn(modifier, spacingDp, alignment, childScope.build()))
  }

  fun row(
    modifier: VasdkModifier = VasdkModifier.Empty,
    spacingDp: Float = 8f,
    alignment: VasdkAlignment = VasdkAlignment.CENTER,
    block: VasdkContainerScope.() -> Unit,
  ) {
    val childScope = VasdkContainerScope().apply(block)
    nodes.add(VasdkRow(modifier, spacingDp, alignment, childScope.build()))
  }

  fun card(
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth().padding(14f),
    cornerRadiusDp: Float = 16f,
    block: VasdkContainerScope.() -> Unit,
  ) {
    val childScope = VasdkContainerScope().apply(block)
    val children = childScope.build()
    val root = if (children.size == 1) children.first() else VasdkColumn(spacingDp = 8f, children = children)
    nodes.add(VasdkCard(modifier, cornerRadiusDp, root))
  }

  fun text(
    value: String,
    style: VasdkTextStyle = VasdkTextStyle(14f),
    color: Int? = null,
    muted: Boolean = false,
    modifier: VasdkModifier = VasdkModifier.Empty,
  ) {
    nodes.add(VasdkText(value, style, color, muted, modifier = modifier))
  }

  fun button(
    label: String,
    primary: Boolean = true,
    modifier: VasdkModifier = VasdkModifier.Empty,
    onClick: () -> Unit,
  ) {
    nodes.add(VasdkButton(label, primary, modifier.clickable(onClick)))
  }

  fun badge(
    text: String,
    accentColor: Int? = null,
    modifier: VasdkModifier = VasdkModifier.Empty,
  ) {
    nodes.add(VasdkBadge(text, accentColor, modifier))
  }

  fun progressBar(
    progress: Float,
    heightDp: Float = 10f,
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
  ) {
    nodes.add(VasdkProgressBar(progress, heightDp, modifier))
  }

  fun spacer(
    widthDp: Float = 0f,
    heightDp: Float = 0f,
    modifier: VasdkModifier = VasdkModifier.Empty,
  ) {
    nodes.add(VasdkSpacer(widthDp, heightDp, modifier))
  }

  fun divider(modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth()) {
    nodes.add(VasdkDivider(modifier = modifier))
  }

  fun gradientCard(
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth().padding(16f),
    cornerRadiusDp: Float = 18f,
    startColor: Int? = null,
    endColor: Int? = null,
    block: VasdkContainerScope.() -> Unit,
  ) {
    val childScope = VasdkContainerScope().apply(block)
    val children = childScope.build()
    val root = if (children.size == 1) children.first() else VasdkColumn(spacingDp = 8f, children = children)
    nodes.add(VasdkGradientCard(modifier, cornerRadiusDp, startColor, endColor, root))
  }

  fun sparkline(
    points: List<Float>,
    heightDp: Float = 74f,
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
  ) {
    nodes.add(VasdkSparklineChart(points, heightDp, modifier))
  }

  fun radialGauge(
    progress: Float,
    centerText: String,
    subtitle: String = "",
    sizeDp: Float = 84f,
    modifier: VasdkModifier = VasdkModifier.Empty,
  ) {
    nodes.add(VasdkRadialGauge(progress, centerText, subtitle, sizeDp, modifier))
  }

  fun scrollColumn(
    modifier: VasdkModifier = VasdkModifier.Empty,
    spacingDp: Float = 8f,
    initialScrollPx: Int = 0,
    onScrollChanged: ((Int) -> Unit)? = null,
    block: VasdkContainerScope.() -> Unit,
  ) {
    val childScope = VasdkContainerScope().apply(block)
    nodes.add(VasdkScrollColumn(modifier, spacingDp, initialScrollPx, onScrollChanged, childScope.build()))
  }

  fun scrollRow(
    modifier: VasdkModifier = VasdkModifier.Empty,
    spacingDp: Float = 8f,
    initialScrollPx: Int = 0,
    onScrollChanged: ((Int) -> Unit)? = null,
    block: VasdkContainerScope.() -> Unit,
  ) {
    val childScope = VasdkContainerScope().apply(block)
    nodes.add(VasdkScrollRow(modifier, spacingDp, initialScrollPx, onScrollChanged, childScope.build()))
  }

  fun lazyColumn(
    itemCount: Int,
    estimatedItemHeightDp: Float = 56f,
    spacingDp: Float = 8f,
    initialScrollPx: Int = 0,
    onScrollChanged: ((Int) -> Unit)? = null,
    modifier: VasdkModifier = VasdkModifier.Empty,
    itemBuilder: VasdkContainerScope.(index: Int) -> Unit,
  ) {
    nodes.add(
      VasdkLazyColumn(
        itemCount = itemCount,
        estimatedItemHeightDp = estimatedItemHeightDp,
        spacingDp = spacingDp,
        initialScrollPx = initialScrollPx,
        onScrollChanged = onScrollChanged,
        modifier = modifier,
      ) { index ->
        val scope = VasdkContainerScope()
        scope.itemBuilder(index)
        val built = scope.build()
        if (built.size == 1) built.first() else VasdkColumn(spacingDp = 6f, children = built)
      },
    )
  }

  fun image(
    bitmap: android.graphics.Bitmap?,
    scaleMode: VasdkImageScaleMode = VasdkImageScaleMode.CROP,
    cornerRadiusDp: Float = 12f,
    modifier: VasdkModifier = VasdkModifier.Empty,
  ) {
    nodes.add(VasdkImage(bitmap, scaleMode, cornerRadiusDp, modifier))
  }

  fun textInput(
    value: String,
    placeholder: String = "",
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
    isPassword: Boolean = false,
    onSubmit: ((String) -> Unit)? = null,
    maxLength: Int? = null,
    onValueChange: (String) -> Unit,
  ) {
    nodes.add(VasdkTextInput(value, placeholder, onValueChange, modifier, isPassword, onSubmit, maxLength))
  }

  fun box(
    modifier: VasdkModifier = VasdkModifier.Empty,
    horizontalAlignment: VasdkAlignment = VasdkAlignment.START,
    verticalAlignment: VasdkAlignment = VasdkAlignment.START,
    block: VasdkContainerScope.() -> Unit,
  ) {
    val childScope = VasdkContainerScope().apply(block)
    nodes.add(VasdkBox(modifier, horizontalAlignment, verticalAlignment, childScope.build()))
  }

  fun switch(
    checked: Boolean,
    modifier: VasdkModifier = VasdkModifier.Empty,
    onCheckedChange: (Boolean) -> Unit,
  ) {
    nodes.add(VasdkSwitch(checked, onCheckedChange, modifier))
  }

  fun slider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
    onValueChange: (Float) -> Unit,
  ) {
    nodes.add(VasdkSlider(value, valueRange, onValueChange, modifier))
  }

  fun checkbox(
    checked: Boolean,
    label: String = "",
    modifier: VasdkModifier = VasdkModifier.Empty,
    onCheckedChange: (Boolean) -> Unit,
  ) {
    nodes.add(VasdkCheckbox(checked, label, onCheckedChange, modifier))
  }

  fun radioButton(
    selected: Boolean,
    label: String = "",
    modifier: VasdkModifier = VasdkModifier.Empty,
    onSelect: () -> Unit,
  ) {
    nodes.add(VasdkRadioButton(selected, label, onSelect, modifier))
  }

  fun chip(
    label: String,
    selected: Boolean = false,
    modifier: VasdkModifier = VasdkModifier.Empty,
    onClick: () -> Unit,
  ) {
    nodes.add(VasdkChip(label, selected, onClick, modifier))
  }

  fun segmentedControl(
    options: List<String>,
    selectedIndex: Int,
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
    onSelect: (Int) -> Unit,
  ) {
    nodes.add(VasdkSegmentedControl(options, selectedIndex, onSelect, modifier))
  }

  fun tabs(
    tabs: List<String>,
    selectedIndex: Int,
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
    onSelect: (Int) -> Unit,
  ) {
    nodes.add(VasdkTabs(tabs, selectedIndex, onSelect, modifier))
  }

  fun flowRow(
    horizontalSpacingDp: Float = 8f,
    verticalSpacingDp: Float = 8f,
    modifier: VasdkModifier = VasdkModifier.Empty,
    block: VasdkContainerScope.() -> Unit,
  ) {
    val childScope = VasdkContainerScope().apply(block)
    nodes.add(VasdkFlowRow(horizontalSpacingDp, verticalSpacingDp, childScope.build(), modifier))
  }

  fun grid(
    columns: Int = 2,
    horizontalSpacingDp: Float = 8f,
    verticalSpacingDp: Float = 8f,
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
    block: VasdkContainerScope.() -> Unit,
  ) {
    val childScope = VasdkContainerScope().apply(block)
    nodes.add(VasdkGrid(columns, horizontalSpacingDp, verticalSpacingDp, childScope.build(), modifier))
  }

  fun expandablePanel(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
    block: VasdkContainerScope.() -> Unit,
  ) {
    val children = VasdkContainerScope().apply(block).build()
    val contentNode = if (children.size == 1) children.first() else VasdkColumn(spacingDp = 6f, children = children)
    nodes.add(VasdkExpandablePanel(title, expanded, onToggle, contentNode, modifier))
  }

  fun dialog(
    title: String,
    message: String,
    confirmLabel: String = "OK",
    dismissLabel: String? = "Cancel",
    onConfirm: () -> Unit,
    onDismiss: (() -> Unit)? = null,
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth().fillMaxHeight(),
  ) {
    nodes.add(VasdkDialog(title, message, confirmLabel, dismissLabel, onConfirm, onDismiss, modifier))
  }

  fun snackbar(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth().padding(horizontalDp = 14f, verticalDp = 10f),
  ) {
    nodes.add(VasdkSnackbar(message, actionLabel, onAction, modifier))
  }

  fun annotatedText(
    spans: List<VasdkTextSpan>,
    baseSizeSp: Float = 14f,
    alignment: android.text.Layout.Alignment = android.text.Layout.Alignment.ALIGN_NORMAL,
    modifier: VasdkModifier = VasdkModifier.Empty,
  ) {
    nodes.add(VasdkAnnotatedText(spans, baseSizeSp, alignment, modifier))
  }

  fun iconButton(
    glyph: String,
    tintColor: Int? = null,
    modifier: VasdkModifier = VasdkModifier.Empty,
    onClick: () -> Unit,
  ) {
    nodes.add(VasdkIconButton(glyph, tintColor, onClick, modifier))
  }

  fun fab(
    glyph: String = "+",
    label: String? = null,
    modifier: VasdkModifier = VasdkModifier.Empty,
    onClick: () -> Unit,
  ) {
    nodes.add(VasdkFloatingActionButton(glyph, label, onClick, modifier))
  }

  fun ratingBar(
    rating: Int,
    maxStars: Int = 5,
    modifier: VasdkModifier = VasdkModifier.Empty,
    onRatingChange: ((Int) -> Unit)? = null,
  ) {
    nodes.add(VasdkRatingBar(rating, maxStars, onRatingChange, modifier))
  }

  fun bottomSheet(
    title: String? = null,
    onDismiss: () -> Unit,
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth().fillMaxHeight(),
    block: VasdkContainerScope.() -> Unit,
  ) {
    val children = VasdkContainerScope().apply(block).build()
    val contentNode = if (children.size == 1) children.first() else VasdkColumn(spacingDp = 8f, children = children)
    nodes.add(VasdkBottomSheet(title, onDismiss, contentNode, modifier))
  }

  fun navigationBar(
    items: List<VasdkNavItem>,
    selectedIndex: Int,
    modifier: VasdkModifier = VasdkModifier.Empty.fillMaxWidth(),
    onSelect: (Int) -> Unit,
  ) {
    nodes.add(VasdkNavigationBar(items, selectedIndex, onSelect, modifier))
  }

  fun build(): List<VasdkNode> = nodes.toList()
}

fun vasdkUi(
  modifier: VasdkModifier = VasdkModifier.Empty,
  spacingDp: Float = 10f,
  block: VasdkContainerScope.() -> Unit,
): VasdkNode {
  val children = VasdkContainerScope().apply(block).build()
  return if (children.size == 1 && modifier == VasdkModifier.Empty) {
    children.first()
  } else {
    VasdkColumn(modifier = modifier, spacingDp = spacingDp, children = children)
  }
}

/**
 * Convenience animation helper delegating to [VasdkAnimationEngine].
 */
object VasdkAnimator {
  @JvmOverloads
  fun animateFloat(
    from: Float,
    to: Float,
    durationMs: Long = 260L,
    target: VasdkMutableState<Float>,
    reducedMotion: Boolean = false,
  ): VasdkDisposable = VasdkAnimationEngine.animateFloat(
    from = from,
    to = to,
    spec = VasdkAnimationSpec.TweenSpec(durationMs = durationMs),
    target = target,
    reducedMotion = reducedMotion,
  )
}
