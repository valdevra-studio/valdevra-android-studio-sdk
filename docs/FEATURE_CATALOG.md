# VAS — Feature Catalog

**VAS — Valdevra Android Studio SDK (`com.valdevra:valdevra-android-studio-sdk:0.1.0`)**

This catalog summarizes every native capability across the 18 SDK/umbrella/tooling/BOM projects and the `:app` showcase workbench.

---

## 1. Core & Concurrency (`:vasdk-core`, `:vasdk-concurrency`)
- **Result & Error Model (`:vasdk-core`):** `VasdkResult<T>` (`Success`/`Failure`, `map`, `flatMap`, `fold`, `getOrNull`, `getOrThrow`), sealed `VasdkError` (`Io`, `Network`, `Security`, `Validation`, `State`, `Platform`, `Timeout`, `Cancelled`, `Unexpected`), `runCatchingVasdk`.
- **Versioning & Lifecycle Contracts:** `VasdkVersion` (SemVer 2.0.0 with `0.y.z` breaking semantics and numeric pre-release ordering), `VasdkDisposable`, `VasdkCompositeDisposable`.
- **Diagnostics & Logging:** Isolated `VasdkLogger` sinks with ring buffer, `VasdkDiagnostics` counters and `VasdkTimerStats` latency histograms, `VasdkConfig.Builder`, `VasdkServiceRegistry`.
- **Adaptive Capability Contracts (ACA Core):** `VasdkCapabilityState`, `VasdkResourceTier`, `VasdkCapabilityDescriptor`, `VasdkCapabilityContract`, `VasdkCapabilityGraphResolver` (topological sort, conflict rejection, `minApiLevel` enforcement).
- **Concurrency & Reactive Streams (`:vasdk-concurrency`):** `VasdkDispatchers`, `VasdkTaskToken` (hierarchical tree cancellation), `VasdkTask`, `VasdkObservable`, `VasdkDisposableObservable`, `VasdkMutableState`, `VasdkEventBus`, `VasdkTaskScheduler` (retry/backoff), synchronized `VasdkWorkScheduler`.
- **Stream Operators, Channels & State Store:** Bounded `VasdkChannel<T>` (`trySend`/`send`/`tryReceive`/`receive`/`consumeEach`/`close`), stream operators (`distinctUntilChanged`, `filter`, `debounce`, `throttleFirst`, `zipWith`, `scan`, `buffer`), and unidirectional `VasdkStore<S, A>` with `VasdkStoreMiddleware` + atomic `transaction`.

## 2. Runtime, Architecture & Adaptive Optimization (`:vasdk-runtime`, `:vasdk-architecture`)
- **Runtime Bootstrap:** `VasdkRuntime` with topological `VasdkModuleSorter`, atomic rollback on init failure, reverse-order shutdown.
- **Lifecycle & State:** `VasdkLifecycle` + `Activity` bridge, `VasdkStateStore` (`Bundle` save/restore), `VasdkAndroidMainDispatcher`.
- **Adaptive Capability Architecture (`VasdkCapabilityManager`):** Lazy capability registration, topological/conflict validation, atomic activation rollback, reverse disposal.
- **Adaptive Optimization Engine (`VasdkAdaptiveOptimizationEngine`):** Reacts to `ComponentCallbacks2` memory trim levels, `PowerManager` thermal status (API 29+) and battery saver mode, `ActivityManager.MemoryInfo`, and `Settings.Global.ANIMATOR_DURATION_SCALE` via reactive `VasdkObservable<VasdkOptimizationPolicy>`.
- **OS Job Scheduling (`VasdkAndroidJobScheduler`):** Native wrapper over `android.app.job.JobScheduler` (`JobInfo.Builder` network, charging, idle, persisted, backoff validation).
- **Application Architecture (`:vasdk-architecture`):** Reflection-free `VasdkContainer` DI (singleton, factory, scoped, child scopes), `VasdkStateHolder` (`launchTask` structured cancellation), lossless JSON `VasdkNavigator` (`replace`, typed `arg`/`intArg`, deep-link router, `VasdkNavigationGuard`), and `VasdkMultiStackNavigator` (named per-tab stacks with `VasdkStateStore` persistence).

## 3. Independent Native UI Engine (`:vasdk-ui`)
- **Canvas Node Tree & Layout Engine:** `VasdkHostView` (`android.view.View` + `Canvas`), `VasdkNode`, `VasdkBox`, weighted `VasdkRow`/`VasdkColumn`/`VasdkSpacer`, `VasdkFlowRow`, `VasdkGrid`, `VasdkScrollColumn`, `VasdkScrollRow`, `VasdkExpandablePanel`.
- **Transforms, Layout Modifiers & Gestures:** `alpha`, `scaleX`, `scaleY`, `rotationDeg`, `translationXDp`, `translationYDp`, `offset` (draw + `hitTest`), `aspectRatio`, `shadow`, `clipCircle`/`clipRounded`, `onClick`, `onLongClick` (main-looper timed), `onDoubleClick`, horizontal/vertical `OverScroller` fling scrolling, scroll/drag state preservation across `bindState` rebuilds.
- **Components, Composition & Input:** `VasdkText`, `VasdkAnnotatedText`, `VasdkButton`, `VasdkIconButton`, `VasdkFloatingActionButton`, `VasdkCard`, `VasdkGradientCard`, `VasdkBadge`, `VasdkSwitch`, `VasdkSlider`, `VasdkRatingBar`, `VasdkCheckbox`, `VasdkRadioButton`, `VasdkChip`, `VasdkSegmentedControl`, `VasdkTabs`, `VasdkDialog`, `VasdkBottomSheet`, `VasdkNavigationBar`, `VasdkSnackbar`, `VasdkTextInput` (password masking, `maxLength`, IME submit, clipboard copy/paste), `VasdkLazyColumn` (variable-height viewport virtualization), `VasdkImage`, `VasdkSparkline`, `VasdkRadialGauge`, plus `VasdkCompositionLocal`/`VasdkLocalProvider` & `VasdkMemoStore`.
- **Animation & Accessibility:** `VasdkAnimationSpec` (`TweenSpec`, damped harmonic `SpringSpec`, `DecaySpec`, `KeyframeSpec`), `VasdkAnimationEngine` (`isReducedMotionPreferred`, `animateFloat`, `animateColor`), rich `AccessibilityNodeProvider` (including `isCheckable`/`isChecked` semantics), `VasdkTheme` (Light/Dark + API 31+ dynamic color fallback).

## 4. Persistence, Networking & Security (`:vasdk-data`, `:vasdk-network`, `:vasdk-security`)
- **Data (`:vasdk-data`):** `VasdkDatabase` (`SQLiteOpenHelper` with optional WAL, FK enforcement, identifier validation, migrations, `insertOrReplace`, `exists`), observable `VasdkPreferences`, `VasdkMemoryCache`, atomic SHA-256 keyed `VasdkDiskCache`, `VasdkFileStore`, `VasdkPager` (`VasdkLoadPhase` `IDLE`/`LOADING_INITIAL`/`APPENDING`/`EMPTY`/`ERROR`, `retry()`, `reset()`), `VasdkJson`, XXE-safe `VasdkXml`, schema-versioned `VasdkBinaryCodec`.
- **Network (`:vasdk-network`):** `VasdkHttpClient` (`HttpURLConnection` + interceptor chain), wildcard `VasdkCertificatePinner` (SPKI SHA-256), `VasdkCookieJar` (`secure` + RFC-6265 `Expires`), `VasdkMultipartBuilder`, `VasdkTransferClient`, hostname/pin-verified RFC-6455 `VasdkWebSocketClient`, `VasdkSseClient` (`text/event-stream` + `Last-Event-ID`), `VasdkHttpCacheInterceptor` + `VasdkMemoryHttpCacheStore` (`Cache-Control` + `ETag` `304`), `VasdkConnectivityMonitor`.
- **Security (`:vasdk-security`):** `VasdkKeyStore` (AndroidKeyStore key generation/rotation/StrongBox fallback), `VasdkAesGcmCipher` (AES-256-GCM + IV validation), key-bound AAD `v2:` `VasdkSecurePreferences`, `VasdkHashing` (SHA-256, HMAC-SHA256, memory wipe), `VasdkInputValidator` (HTTPS, path traversal, email guards), `VasdkBiometricAuth` (native `BiometricManager` / `BiometricPrompt` / `KeyguardManager`).

## 5. Platform, Media, Hardware, Services & AI (`:vasdk-platform`, `:vasdk-media`, `:vasdk-hardware`, `:vasdk-services`, `:vasdk-ai`)
- **Platform:** `VasdkDeviceCapabilities`, `VasdkWindowInsetsHelper` (`VasdkSafeInsets`, system bars, `DisplayCutout`, IME), `VasdkPermissionManager`, `VasdkNotificationHelper`, `VasdkClipboard`, `VasdkHaptics`.
- **Media:** `VasdkBitmapDecoder` (EXIF orientation + size guards), `VasdkImageLoader`, `VasdkCameraController` (Camera2 preview & JPEG capture), `VasdkAudioPlayer`/`VasdkAudioRecorder`, `VasdkPdfDocument`.
- **Hardware (Least-Privilege):** Permission-checked `VasdkSensorHub`, `VasdkLocationClient`, `VasdkBleScanner`, `VasdkNfcReader`.
- **Services:** `VasdkFormatter` (i18n/RTL/currency), `VasdkStringCatalog`, `VasdkAdaptiveInspector` (Phone/Tablet/Foldable/TV/Watch/Auto), `VasdkBatteryMonitor`, `VasdkCrashMonitor`, `VasdkMemoryMonitor`, `VasdkStartupTracker`, `VasdkHealthMonitor`.
- **AI Contracts (`:vasdk-ai`):** Optional provider-agnostic `VasdkAiProvider`, `VasdkStructuredSchema`, `VasdkToolRegistry`, `VasdkAgentMemory`, `VasdkAgent`.

## 6. Ecosystem Compatibility, Tooling, Testing & Distribution (`:vasdk-compat`, `:vasdk-testing`, `:vasdk-tooling`, `:vasdk-bom`)
- **Optional JS/npm Compatibility (`:vasdk-compat`):** `VasdkNpmCompatibilityAnalyzer` (5-tier compatibility classification + ESM/CJS/Dual/DOM/addon detection), `VasdkNativeModuleRegistry`, `VasdkJsBridge` (JSON Promise envelopes + runtime JS shims), `VasdkWebViewJsHost`.
- **Testing (`:vasdk-testing`):** `VasdkTestDispatcher`, `VasdkTestClock`, `VasdkUiTestDriver` (`tap`, `doubleTap`, `longTap`, `drag`, `scroll`, `typeText`, `sendKey`), `VasdkLeakTracker`, `VasdkBenchmark`.
- **Tooling (`:vasdk-tooling`):** `VasdkArchitectureValidator` (DAG + source import audit + `<512 KB` budget + R8 rule verification), `VasdkBuildCapabilityAnalyzer` (`vasdkAnalyzeCapabilities`), `VasdkApiSurfaceScanner`, `VasdkModuleScaffolder`, `VasdkDoctorPlugin`.
- **Distribution BOM (`:vasdk-bom`):** Gradle `java-platform` aligning all 16 library/tooling artifacts (`com.valdevra:valdevra-android-studio-sdk-bom:0.1.0`).
