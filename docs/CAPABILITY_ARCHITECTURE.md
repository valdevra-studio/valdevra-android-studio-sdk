# VASDK — Adaptive Capability Architecture (ACA)

VASDK manages optional runtime capabilities and system resource adaptation through **ACA**, keeping startup lean and ensuring zero initialization cost for unused features.

---

## 1. Core Contracts (`:vasdk-core`)
- **`VasdkCapabilityState`:** `REGISTERED`, `INACTIVE`, `ACTIVE`, `DISPOSED`, `FAILED`, `UNAVAILABLE`.
- **`VasdkResourceTier`:** `MINIMAL`, `LOW`, `MEDIUM`, `HIGH` budget classification.
- **`VasdkCapabilityDescriptor`:** Versioned descriptor specifying `id`, `version`, `requiredDependencies`, `optionalDependencies`, `conflictsWith`, `minApiLevel`, `resourceTier`, and `lazyActivation`.
- **`VasdkCapabilityContract<T>`:** Owns `isSupported(apiLevel)`, `create(): VasdkResult<T>`, `onActivate(instance)`, and `onDispose(instance)`.
- **`VasdkCapabilityGraphResolver`:** Performs deterministic topological ordering across required/optional dependencies, catches cycles and missing dependencies, rejects `conflictsWith` pairs, and enforces `minApiLevel`.

---

## 2. Runtime Coordinator (`:vasdk-runtime`)
- **`VasdkCapabilityManager`:**
  - Registers contracts without instantiating heavy objects (`INACTIVE` or `UNAVAILABLE` if unsupported on device API level).
  - Lazily activates target capabilities on `activate(id)` / `getOrActivate<T>(id)` in resolved dependency order.
  - Rejects activation if any active capability conflicts with the target subgraph.
  - Performs **atomic rollback** in reverse activation order if any dependency fails during `create()` or `onActivate()`.
  - Disposes active capabilities cleanly in reverse activation order on `disposeCapability(id)` or `VasdkRuntime.shutdown()`.

---

## 3. Adaptive Optimization Engine (`VasdkAdaptiveOptimizationEngine`)
- Hooks directly into Android's `ComponentCallbacks2`, `PowerManager` (thermal status on API 29+ & battery saver state), `ActivityManager.MemoryInfo`, and `Settings.Global.ANIMATOR_DURATION_SCALE`.
- Emits reactive `VasdkOptimizationPolicy` snapshots via `VasdkObservable<VasdkOptimizationPolicy>`:
  - `NORMAL` — full concurrency, `1.0x` cache scale, animations enabled.
  - `BALANCED` — moderate concurrency and `0.65x` cache scale under moderate memory trim or elevated thermal status.
  - `POWER_SAVER` — `<= 2` background tasks, `0.50x` cache scale, animations disabled under battery saver or severe thermal status.
  - `CRITICAL_MEMORY` — `1` background task, `0.20x` cache scale, animations disabled under `TRIM_MEMORY_COMPLETE` / `lowMemory`.
