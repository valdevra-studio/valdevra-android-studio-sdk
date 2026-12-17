# VAS Architecture

**VAS — Valdevra Android Studio SDK** (*Build Native. Build Independently. Build with Valdevra.*) is engineered around three non-negotiable principles: **Lightweight**, **Independent**, and **Compatible**.

## Module Dependency Graph (Strict Acyclic DAG)

```
            ┌─────────────┐
            │  :vasdk-core  │  (Pure Kotlin JVM, ACA Contracts, 0 external deps)
            └──────┬──────┘
                   │
     ┌─────────────┼──────────────────┬──────────────────┐
     ▼             ▼                  ▼                  ▼
:vasdk-concurrency  :vasdk-tooling     :vasdk-ai            (isolated tooling & AI contracts)
     │             (DAG + Doctor)
     ├────────────────────────┐
     ▼                        ▼
:vasdk-runtime             (Bootstrap, ACA Manager, Adaptive Optimization, OS JobScheduler)
     │
     ├──▶ :vasdk-architecture   (Reflection-free DI, UDF StateHolder, Lossless JSON Navigator)
     ├──▶ :vasdk-ui             (Native Canvas: Layouts, Transforms, Gestures, Animations, A11y)
     ├──▶ :vasdk-data           (SQLite WAL/FK, Preferences, DiskCache, Pager Phases, Json)
     ├──▶ :vasdk-network        (HttpURLConnection, Cache, Cert Pinner, Cookies, WS, SSE)
     ├──▶ :vasdk-security       (KeyStore Rotation, AES-256-GCM, SecurePrefs, Biometric Auth)
     ├──▶ :vasdk-platform       (Capabilities, Permissions, Notifications, Clipboard, Haptics)
     ├──▶ :vasdk-services       (Localization/RTL, Adaptive Form Factor, Crash/Memory/Health)
     ├──▶ :vasdk-media          (EXIF Bitmap Sampler, ImageLoader, Camera2 JPEG, Audio, PDF)
     ├──▶ :vasdk-hardware       (Sensors, Location, BLE, NFC with least-privilege guards)
     ├──▶ :vasdk-compat         (Optional JS/npm Compatibility Analyzer, Native Bridge, WebView Host)
     └──▶ :vasdk-testing        (TestDispatcher, TestClock, UiTestDriver, LeakTracker, Benchmark)

┌─────────────────────────────────┐
│  :valdevra-android-studio-sdk   │  (Official umbrella artifact `com.valdevra:valdevra-android-studio-sdk`)
└─────────────────────────────────┘
┌─────────────────────────────────┐
│  :vasdk-bom                     │  (Maven BOM `com.valdevra:valdevra-android-studio-sdk-bom`)
└─────────────────────────────────┘
```

- **No circular dependencies & clean source boundaries:** Enforced continuously by `:vasdk-tooling` (`VasdkArchitectureValidator.auditWorkspace` including source import scanning + `VasdkApiSurfaceScanner` + `VasdkDoctorPlugin`) and verified at runtime by `VasdkModuleSorter`.
- **Zero mandatory third-party frameworks & R8 consumer rules:** Every SDK module compiles and runs using only Kotlin stdlib, standard JDK, and native Android SDK APIs (`minSdk 24`, `compileSdk 36`), and all Android library AARs package targeted `consumer-rules.pro`.
- **Documentation Suite:** See `docs/FEATURE_CATALOG.md`, `docs/FEATURE_IMPLEMENTATION_MATRIX.md`, `docs/MODULE_ARCHITECTURE.md`, `docs/CAPABILITY_ARCHITECTURE.md`, `docs/PERFORMANCE_STRATEGY.md`, `docs/SECURITY_POLICY.md`, `docs/TESTING_STRATEGY.md`, `docs/BUILD_AND_PUBLISHING.md`, `docs/ARCHITECTURE_DECISIONS.md`, `docs/COMPATIBILITY_MATRIX.md`, `docs/GOVERNANCE_AND_MIGRATION.md`, and `docs/KNOWN_LIMITATIONS.md`.
- **Showcase Workbench (`:app` — Valdevra Android Studio SDK):** Demonstrates all 14 runtime SDK modules working together with a live `VasdkVerifier` suite, `VasdkHealthMonitor` snapshot telemetry, and an embedded `VasdkHostView` Canvas showcase.
