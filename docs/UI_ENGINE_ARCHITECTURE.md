# VASDK — Independent UI Engine Architecture

## 1. Rendering Pipeline (`VasdkHostView` + `VasdkNode`)

`:vasdk-ui` is a self-contained declarative Canvas UI framework with zero AndroidX Compose or Material View dependencies:

1. **Declarative Tree Construction (`vasdkUi` DSL):** Builds an immutable-style `VasdkNode` hierarchy (`VasdkColumn`, `VasdkRow`, `VasdkBox`, `VasdkFlowRow`, `VasdkGrid`, `VasdkScrollColumn`, `VasdkScrollRow`, `VasdkLazyColumn`, plus controls).
2. **State Binding (`VasdkHostView.bindState`):** Observes a `VasdkObservable<T>` on `VasdkDispatchers.main`, preserves scroll offsets and active drag/focus states by `testTag`, and triggers `requestLayout()` + `invalidate()`.
3. **Measure & Constraint Pass (`measure`):** Resolves `VasdkConstraints`, modifier `padding`, fixed `width`/`height`, `fillMaxWidth`/`fillMaxHeight`, `aspectRatio`, and weighted flex distribution across `VasdkRow`/`VasdkColumn`.
4. **Layout Pass (`layout`):** Computes integer `VasdkRect` bounds and caches modifier `offset(xDp, yDp)` deltas.
5. **Canvas Draw Pass (`draw`):** Handles `alpha` layer save, `offset`, `scale`/`rotation`/`translation`, `VasdkClipShape` (`Circle`/`Rounded`), `shadow` elevation layers, container borders/fills, and `StaticLayout` text rendering.

## 2. Virtualization, Gestures & Input

- **Virtualized Lists (`VasdkLazyColumn`):** Materializes only the visible viewport slice while caching variable per-item measured heights so 1,000+ item feeds scroll smoothly without measuring offscreen nodes.
- **Gestures & Physics Fling:** `VasdkHostView` tracks touch slop, press ripples, long-press timers, double-tap timeouts, horizontal/vertical `VelocityTracker` + `OverScroller` fling, and offset-aware `hitTest`.
- **IME & Hardware Keyboard:** `VasdkTextEditable` integrates via `onCreateInputConnection` (`BaseInputConnection`) and `onKeyDown` (`VasdkTextInput` with password masking, `maxLength`, submit callbacks, and `ClipboardManager` copy/paste).

## 3. Composition Context, Memoization & Accessibility

- **Composition Locals & Memoization (`VasdkComposition.kt`):** `VasdkCompositionLocal<T>` / `VasdkLocalProvider` supply scoped configuration values down DSL trees, and `VasdkMemoStore` caches expensive subtrees/objects by slot and dependency keys.
- **Accessibility (`AccessibilityNodeProvider`):** Exposes virtual nodes with bounds, `contentDescription`, `testTag`, `isCheckable`/`isChecked`, `isEditable`, hint text, and `ACTION_CLICK` support for TalkBack and automated testing (`VasdkUiTestDriver`).
