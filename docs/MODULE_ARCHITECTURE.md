# VASDK — Module Architecture

VASDK is organized as a strict acyclic Directed Acyclic Graph (DAG) of **16 SDK/Tooling/BOM modules** plus **1 showcase workbench (`:app`)** (17 SDK/BOM projects, 18 total Gradle projects).

---

## 1. Module Inventory & Dependency Rules

| Module | Plugin Type | Direct VASDK Dependencies | External Runtime Deps | Role |
| :--- | :--- | :--- | :--- | :--- |
| `:vasdk-core` | Kotlin JVM | None | 0 | Contracts, `VasdkResult`/`VasdkError`, SemVer, Logging, Diagnostics, ACA Core |
| `:vasdk-concurrency` | Kotlin JVM | `:vasdk-core` | 0 | Dispatchers, `VasdkTaskToken`, Observables, Channels, EventBus, Scheduler |
| `:vasdk-runtime` | Android Library | `:vasdk-core`, `:vasdk-concurrency` | 0 | `VasdkRuntime`, Lifecycle, `VasdkStateStore`, ACA Manager, Optimization Engine, OS `JobScheduler` |
| `:vasdk-architecture` | Android Library | `:vasdk-core`, `:vasdk-concurrency`, `:vasdk-runtime` | 0 | Reflection-free `VasdkContainer` DI, `VasdkStateHolder`, `VasdkNavigator` |
| `:vasdk-ui` | Android Library | `:vasdk-core`, `:vasdk-concurrency`, `:vasdk-runtime` | 0 | Independent `Canvas` UI, layout, transforms, gestures, animations, A11y |
| `:vasdk-data` | Android Library | `:vasdk-core`, `:vasdk-concurrency`, `:vasdk-runtime` | 0 | `VasdkDatabase` SQLite, Preferences, Disk/Memory Cache, `VasdkPager`, `VasdkJson` |
| `:vasdk-network` | Android Library | `:vasdk-core`, `:vasdk-concurrency`, `:vasdk-runtime` | 0 | `VasdkHttpClient`, Cert Pinning, Cookies, WebSockets, SSE, HTTP Cache |
| `:vasdk-security` | Android Library | `:vasdk-core`, `:vasdk-runtime` | 0 | KeyStore, AES-256-GCM, `VasdkSecurePreferences`, Hashing, Biometric Auth |
| `:vasdk-platform` | Android Library | `:vasdk-core`, `:vasdk-runtime` | 0 | Capabilities, Permissions, Notifications, Clipboard, Haptics |
| `:vasdk-media` | Android Library | `:vasdk-core`, `:vasdk-concurrency`, `:vasdk-data`, `:vasdk-network` | 0 | EXIF Bitmap decoder, `VasdkImageLoader`, Camera2, Audio, PDF |
| `:vasdk-hardware` | Android Library | `:vasdk-core`, `:vasdk-concurrency`, `:vasdk-platform` | 0 | Least-privilege Sensors, Location, BLE, NFC |
| `:vasdk-services` | Android Library | `:vasdk-core`, `:vasdk-data`, `:vasdk-platform` | 0 | i18n/RTL, Adaptive Form Factor, Crash/Memory/Health telemetry |
| `:vasdk-ai` | Kotlin JVM | `:vasdk-core`, `:vasdk-concurrency` | 0 | Provider-agnostic AI/Agent contracts & tool registry |
| `:vasdk-compat` | Android Library | `:vasdk-core`, `:vasdk-concurrency`, `:vasdk-data`, `:vasdk-runtime` | 0 | Optional JS/TS/npm classifier, JSON Promise bridge, WebView JS host |
| `:vasdk-testing` | Android Library | `:vasdk-core`, `:vasdk-concurrency`, `:vasdk-runtime`, `:vasdk-ui` | 0 (`testImplementation` Robolectric) | `VasdkTestDispatcher`, `VasdkTestClock`, `VasdkUiTestDriver`, Leak/Benchmark |
| `:vasdk-tooling` | Kotlin JVM + Gradle | `:vasdk-core` | 0 (Gradle API `compileOnly`) | Architecture DAG & source import validator, API scanner, Scaffolder, Doctor plugin |
| `:vasdk-bom` | `java-platform` | Constraints for all 16 SDK/tooling artifacts | 0 | Single-version BOM (`com.valdevra:valdevra-android-studio-sdk-bom:0.1.0`) |

---

## 2. Boundary Enforcement

1. **Zero Cycles & Zero External Dependencies:** Verified continuously by `VasdkArchitectureValidator.auditWorkspace` (`:vasdk-tooling:test`). Any forbidden source import (`androidx.*`, `compose`, `okhttp`, `retrofit`, `hilt`, `room`, `rxjava`) inside `:vasdk-*` fails the test suite.
2. **Module Artifact Budget (`< 512 KB`):** Enforced by `VasdkArchitectureValidator` during build/doctor checks.
3. **R8 Consumer Rules:** All 12 Android library modules (`:vasdk-runtime` through `:vasdk-compat`) package explicit `consumer-rules.pro` files into their published AARs.
