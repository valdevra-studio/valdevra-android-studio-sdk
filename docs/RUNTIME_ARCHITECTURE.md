# VASDK — Runtime Architecture

## 1. Initialization & Deterministic Module Graph (`VasdkRuntime`)

- Applications initialize VASDK once via `VasdkRuntime.initialize(config, modules)`.
- `VasdkModuleSorter` validates module dependencies and executes topological sorting so dependencies always initialize before dependents.
- If any `VasdkModule.onInit(context)` fails, `VasdkRuntime` rolls back previously initialized modules in **reverse topological order** before returning `VasdkResult.Failure`, preventing half-initialized runtime state.

## 2. Adaptive Capability Architecture (`VasdkCapabilityManager`)

- Capabilities register declaratively with `VasdkCapabilityDescriptor(id, dependencies, conflicts, minApiLevel, resourceTier)`.
- `VasdkCapabilityGraphResolver` enforces minimum Android API level, conflict mutual exclusion, and missing-dependency rejection prior to activation.
- Activation occurs lazily (`activate(id)`) with atomic dependency activation and rollback on failure; disposal tears down active dependents in reverse order.

## 3. Adaptive Optimization Engine (`VasdkAdaptiveOptimizationEngine`)

Monitors live OS signals and updates `VasdkObservable<VasdkOptimizationPolicy>`:
- `ComponentCallbacks2` trim levels (`TRIM_MEMORY_RUNNING_LOW`, `TRIM_MEMORY_RUNNING_CRITICAL`, `TRIM_MEMORY_UI_HIDDEN`, etc.).
- `PowerManager.isPowerSaveMode` and thermal status (`PowerManager.getCurrentThermalStatus()` on API 29+).
- `ActivityManager.MemoryInfo.lowMemory` and `Settings.Global.ANIMATOR_DURATION_SCALE`.

Consumers react to `VasdkOptimizationLevel` (`BALANCED`, `CONSERVATIVE`, `CRITICAL`) to throttle background work, trim caches, or honor reduced motion (`isReducedMotionPreferred()`).

## 4. OS Lifecycle, State Store & Background Work

- `VasdkLifecycleRegistry` & `VasdkActivityLifecycleBridge`: independent state machine (`INITIALIZED` -> `CREATED` -> `STARTED` -> `RESUMED` -> `DESTROYED`) detached from AndroidX Lifecycle.
- `VasdkStateStore`: lightweight `Bundle`-backed saved-state persistence supporting primitives and navigator stacks.
- `VasdkAndroidJobScheduler`: zero-dependency wrapper over `android.app.job.JobScheduler` validating network, charging, idle, persisted, and backoff policies.
