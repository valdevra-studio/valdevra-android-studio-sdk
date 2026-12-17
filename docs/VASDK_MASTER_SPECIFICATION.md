# VASDK Master Specification Alignment

**Framework:** Valdevra Android Studio SDK (`com.valdevra:vasdk-*:0.1.0`)  
**Base Package:** `com.valdevra.vas`  
**Minimum / Target / Compile Android API:** `24` / `36` / `36`  

---

## 1. Permanent Engineering Constitution

Every `:vasdk-*` library and tooling artifact strictly enforces five permanent design values:

1. **LIGHTWEIGHT:** `< 512 KB` artifact budget per SDK module (`vasdkVerifyArchitecture`), zero mandatory reflection, zero runtime bloat, and capability-oriented modular splitting.
2. **INDEPENDENT:** Complete architectural ownership of core primitives (`VasdkResult`, `VasdkError`, `VasdkContainer`, `VasdkNavigator`, `VasdkHostView`, `VasdkHttpClient`, `VasdkDatabase`, `VasdkAesGcmCipher`). Zero `androidx.*`, Compose, OkHttp, Hilt, Dagger, Koin, Room, or RxJava dependencies in `:vasdk-*`.
3. **COMPATIBLE:** Android API 24–36 compatibility with explicit runtime API-level checks, Java 11 bytecode, Java interoperability (`@JvmStatic`), optional Compose/Material host interoperability inside `:app` only, and optional `:vasdk-compat` JS/npm runtime bridging.
4. **PROFESSIONAL:** Enforced architectural governance via `:vasdk-tooling` (`VasdkDoctorPlugin`), consumer R8 keep rules (`consumer-rules.pro`) packaged in all 12 Android library AARs, SemVer 2.0.0 (`VasdkVersion`), and unified BOM (`:vasdk-bom`).
5. **FAST:** Direct `android.graphics.Canvas` rendering with variable-height `VasdkLazyColumn` virtualization, `OverScroller` hardware-timed fling, WAL SQLite option, `ETag` HTTP caching, and startup/memory/thermal adaptive telemetry.

---

## 2. Specification-to-Module Mapping

| Capability Area | Modules | Primary Public Contracts |
| :--- | :--- | :--- |
| Core Contracts & ACA Graph | `:vasdk-core` | `VasdkResult`, `VasdkError`, `VasdkVersion`, `VasdkConfig`, `VasdkLogger`, `VasdkDiagnostics`, `VasdkCapabilityContract`, `VasdkCapabilityGraphResolver` |
| Concurrency, Streams & Store | `:vasdk-concurrency` | `VasdkDispatchers`, `VasdkTaskToken`, `VasdkObservable`, `VasdkMutableState`, `VasdkChannel`, `VasdkStore`, `VasdkEventBus`, `VasdkWorkScheduler` |
| Runtime, ACA Activation & Opt | `:vasdk-runtime` | `VasdkRuntime`, `VasdkCapabilityManager`, `VasdkAdaptiveOptimizationEngine`, `VasdkAndroidJobScheduler`, `VasdkLifecycle`, `VasdkStateStore` |
| DI & Navigation | `:vasdk-architecture` | `VasdkContainer`, `VasdkStateHolder`, `VasdkNavigator`, `VasdkMultiStackNavigator`, `VasdkNavigationGuard` |
| Independent Native UI | `:vasdk-ui` | `vasdkUi` DSL, `VasdkHostView`, `VasdkNode`, `VasdkBox`/`Row`/`Column`/`FlowRow`/`Grid`, `VasdkScrollColumn`/`Row`/`VasdkLazyColumn`, `VasdkAnimationEngine`, `VasdkCompositionLocal`, `VasdkMemoStore`, `VasdkTheme` |
| Data & Codecs | `:vasdk-data` | `VasdkDatabase`, `VasdkPreferences`, `VasdkDiskCache`, `VasdkMemoryCache`, `VasdkFileStore`, `VasdkPager`, `VasdkJson`, `VasdkXml`, `VasdkBinaryCodec` |
| Networking | `:vasdk-network` | `VasdkHttpClient`, `VasdkCertificatePinner`, `VasdkHttpCacheInterceptor`, `VasdkCookieJar`, `VasdkMultipartBuilder`, `VasdkWebSocketClient`, `VasdkSseClient`, `VasdkConnectivityMonitor` |
| Security & Biometrics | `:vasdk-security` | `VasdkKeyStore`, `VasdkAesGcmCipher`, `VasdkSecurePreferences`, `VasdkHashing`, `VasdkInputValidator`, `VasdkBiometricAuth` |
| Platform, Media, Hardware & Services | `:vasdk-platform`, `:vasdk-media`, `:vasdk-hardware`, `:vasdk-services` | `VasdkWindowInsetsHelper`, `VasdkDeviceCapabilities`, `VasdkBitmapDecoder`, `VasdkCameraController`, `VasdkSensorHub`, `VasdkBatteryMonitor`, `VasdkHealthMonitor`, `VasdkFormatter` |
| Optional AI & JS Compat | `:vasdk-ai`, `:vasdk-compat` | `VasdkAiProvider`, `VasdkAgent`, `VasdkNpmCompatibilityAnalyzer`, `VasdkJsBridge`, `VasdkWebViewJsHost` |
| Testing, Tooling & BOM | `:vasdk-testing`, `:vasdk-tooling`, `:vasdk-bom` | `VasdkUiTestDriver`, `VasdkArchitectureValidator`, `VasdkBuildCapabilityAnalyzer`, `VasdkDoctorPlugin`, `vasdk-bom` |

See `docs/FEATURE_IMPLEMENTATION_MATRIX.md` for live verification status (`VERIFIED` vs `DEFERRED`) per feature ID.
