# VAS — Valdevra Android Studio SDK

> **Build Native. Build Independently. Build with Valdevra.**

[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Android API](https://img.shields.io/badge/Android_API-24--36-3DDC84.svg)](docs/VASDK_MASTER_SPECIFICATION.md)
[![Maven Central](https://img.shields.io/badge/Maven-com.valdevra%3Avaldevra--android--studio--sdk%3A0.1.0-0EA5E9.svg)](docs/BUILD_AND_PUBLISHING.md)
[![CI](https://github.com/valdevra/valdevra-android-studio-sdk/actions/workflows/ci.yml/badge.svg)](https://github.com/valdevra/valdevra-android-studio-sdk/actions/workflows/ci.yml)

**Valdevra Android Studio SDK (VAS)** is an independent, lightweight, high-performance native Android SDK and development ecosystem for building modern Android applications.

Built from the ground up on standard Kotlin, the JDK, and native Android OS APIs (`com.valdevra.vas.*`), VAS maintains **zero mandatory third-party, AndroidX, Compose, OkHttp, Hilt, or Room runtime dependencies** inside any SDK module.

---

## Official Project Identity

| Element | Official Value |
| :--- | :--- |
| **Project name** | **Valdevra Android Studio SDK** |
| **Short name** | **VAS** |
| **Tagline** | *Build Native. Build Independently. Build with Valdevra.* |
| **GitHub repository** | [`valdevra/valdevra-android-studio-sdk`](https://github.com/valdevra/valdevra-android-studio-sdk) |
| **Maven Group ID** | `com.valdevra` |
| **Maven Artifact ID** | `valdevra-android-studio-sdk` |
| **Root package** | `com.valdevra.vas` |

---

## Core Engineering Pillars

- **Lightweight:** Strict **< 512 KB** release artifact budget per module, minimal allocations, and granular capability splitting with R8 `consumer-rules.pro` bundled in all Android library AARs.
- **Independent:** Complete architectural ownership of core primitives (`VasSdk`, `VasdkResult`, `VasdkError`, `VasdkRuntime`, `VasdkContainer`, `VasdkNavigator`, `VasdkHostView` Canvas UI engine, `VasdkDatabase`, `VasdkHttpClient`, `VasdkAesGcmCipher`).
- **Compatible:** Android API `24`–`36` (`minSdk 24`, `compileSdk 36`), Java `11` bytecode, verified Kotlin/Java interoperability, SemVer `2.0.0`, Gradle Configuration Cache support, and unified Bill of Materials (`valdevra-android-studio-sdk-bom`).

---

## Quick Start

### Option A: Full SDK Umbrella Artifact

```kotlin
dependencies {
  implementation("com.valdevra:valdevra-android-studio-sdk:0.1.0")
}
```

### Option B: Granular Modules via Gradle BOM

```kotlin
dependencies {
  implementation(platform("com.valdevra:valdevra-android-studio-sdk-bom:0.1.0"))

  implementation("com.valdevra:vasdk-core")
  implementation("com.valdevra:vasdk-concurrency")
  implementation("com.valdevra:vasdk-runtime")
  implementation("com.valdevra:vasdk-architecture")
  implementation("com.valdevra:vasdk-ui")
  implementation("com.valdevra:vasdk-data")
  implementation("com.valdevra:vasdk-network")
  implementation("com.valdevra:vasdk-security")
  implementation("com.valdevra:vasdk-platform")
  implementation("com.valdevra:vasdk-media")
  implementation("com.valdevra:vasdk-hardware")
  implementation("com.valdevra:vasdk-services")

  // Optional AI & JS/npm compatibility modules
  implementation("com.valdevra:vasdk-ai")
  implementation("com.valdevra:vasdk-compat")

  // Testing harness
  testImplementation("com.valdevra:vasdk-testing")
}
```

Optionally apply the **VAS Architecture & Footprint Doctor** Gradle plugin (`com.valdevra.vas.doctor`):

```kotlin
plugins {
  id("com.valdevra.vas.doctor") version "0.1.0"
}
```

---

## Module Architecture (18 SDK/Tooling/BOM Artifacts + Showcase Studio)

| Module | Maven Artifact | Responsibility |
| :--- | :--- | :--- |
| `:valdevra-android-studio-sdk` | `com.valdevra:valdevra-android-studio-sdk` | Official umbrella SDK artifact & `VasSdk` manifest/bootstrap facade exporting the 12 core runtime modules |
| `:vasdk-core` | `com.valdevra:vasdk-core` | `VasdkResult`, sealed `VasdkError`, SemVer `2.0.0` `VasdkVersion`, ring-buffered `VasdkLogger`, `VasdkCompositeDisposable`, `VasdkConfig`, `VasdkDiagnostics`, `VasdkServiceRegistry`, ACA contracts & `VasdkCapabilityGraphResolver` |
| `:vasdk-concurrency` | `com.valdevra:vasdk-concurrency` | `VasdkDispatchers`, hierarchical `VasdkTaskToken`, `VasdkTask`, `VasdkObservable`/`VasdkMutableState`, bounded `VasdkChannel<T>`, stream operators (`debounce`, `throttleFirst`, `zipWith`, `scan`, `buffer`), `VasdkStore<S, A>`, `VasdkEventBus`, `VasdkWorkScheduler` |
| `:vasdk-runtime` | `com.valdevra:vasdk-runtime` | `VasdkRuntime` atomic bootstrap rollback & topological module loader, `VasdkCapabilityManager`, `VasdkAdaptiveOptimizationEngine`, `VasdkAndroidJobScheduler`, `VasdkLifecycle`, `VasdkStateStore` |
| `:vasdk-architecture` | `com.valdevra:vasdk-architecture` | Reflection-free `VasdkContainer` DI, `VasdkStateHolder`, lossless JSON `VasdkNavigator` (`replace`, typed `arg`/`intArg`, deep-link router, `VasdkNavigationGuard`), `VasdkMultiStackNavigator` |
| `:vasdk-ui` | `com.valdevra:vasdk-ui` | Independent declarative `android.graphics.Canvas` UI (`vasdkUi` DSL, `VasdkHostView`, weighted `VasdkRow`/`Column`/`Box`/`FlowRow`/`Grid`, `VasdkLazyColumn`, `VasdkScrollColumn`/`Row` with fling, `VasdkAnimationEngine`, `VasdkCompositionLocal`, rich `AccessibilityNodeProvider`, sparklines, radial gauges, theme & component suite) |
| `:vasdk-data` | `com.valdevra:vasdk-data` | `VasdkDatabase` (WAL, FK & SQL identifier guards), observable `VasdkPreferences`, `VasdkMemoryCache`, `VasdkFileStore`, SHA-256 atomic `VasdkDiskCache`, `VasdkPager`, `VasdkJson`, XXE-hardened `VasdkXml`, schema-versioned `VasdkBinaryCodec` |
| `:vasdk-network` | `com.valdevra:vasdk-network` | `VasdkHttpClient`, wildcard `VasdkCertificatePinner`, `VasdkHttpCacheInterceptor` (`Cache-Control` + `ETag` `304`), `VasdkCookieJar`, `VasdkMultipartBuilder`, `VasdkTransferClient`, RFC-6455 `VasdkWebSocketClient`, `VasdkSseClient`, `VasdkConnectivityMonitor` |
| `:vasdk-security` | `com.valdevra:vasdk-security` | `VasdkKeyStore` rotation, `VasdkAesGcmCipher` (AES-256-GCM), `v2:` key-bound AAD `VasdkSecurePreferences`, `VasdkHashing` + memory wipe, `VasdkInputValidator`, native `VasdkBiometricAuth` |
| `:vasdk-platform` | `com.valdevra:vasdk-platform` | `VasdkDeviceCapabilities`, `VasdkWindowInsetsHelper`, `VasdkPermissionManager`, `VasdkNotificationHelper`, `VasdkClipboard`, `VasdkHaptics` |
| `:vasdk-media` | `com.valdevra:vasdk-media` | `VasdkBitmapDecoder` (EXIF orientation + path guard), `VasdkImageLoader`, `VasdkCameraController`, `VasdkAudioPlayer`, `VasdkAudioRecorder`, `VasdkPdfDocument` |
| `:vasdk-hardware` | `com.valdevra:vasdk-hardware` | Least-privilege `VasdkSensorHub`, `VasdkLocationClient`, `VasdkBleScanner`, `VasdkNfcReader` |
| `:vasdk-services` | `com.valdevra:vasdk-services` | `VasdkFormatter`, `VasdkStringCatalog`, `VasdkAdaptiveInspector`, `VasdkBatteryMonitor`, `VasdkCrashMonitor`, `VasdkMemoryMonitor`, `VasdkStartupTracker`, `VasdkHealthMonitor` |
| `:vasdk-ai` | `com.valdevra:vasdk-ai` | Optional provider-agnostic `VasdkAiProvider`, `VasdkStructuredSchema`, `BinaryAttachment`, `VasdkToolRegistry`, `VasdkAgentMemory`, `VasdkAgent` |
| `:vasdk-compat` | `com.valdevra:vasdk-compat` | Optional JS/TS/npm compatibility layer (`VasdkNpmCompatibilityAnalyzer`, `VasdkNativeModuleRegistry`, `VasdkJsBridge`, `VasdkWebViewJsHost`) |
| `:vasdk-testing` | `com.valdevra:vasdk-testing` | `VasdkTestDispatcher`, `VasdkTestClock`, `VasdkUiTestDriver`, `VasdkLeakTracker`, `VasdkBenchmark` |
| `:vasdk-tooling` | `com.valdevra:vasdk-tooling` | `VasdkArchitectureValidator`, `VasdkBuildCapabilityAnalyzer`, `VasdkApiSurfaceScanner`, `VasdkModuleScaffolder`, `VasdkDoctorPlugin` (`com.valdevra.vas.doctor`) |
| `:vasdk-bom` | `com.valdevra:valdevra-android-studio-sdk-bom` | Gradle `java-platform` BOM aligning all 17 SDK/tooling artifact versions |
| `:app` (**VAS Studio**) | Showcase & Diagnostics App | Interactive workbench running live `VasdkVerifier` (14/14 runtime checks), `VasdkHealthMonitor`, and embedded `VasdkHostView` Canvas controls |

---

## Verification & Local Maven Publishing

```bash
# 1. Build release AARs & run VAS Architecture Doctor + Capability Analyzer
./gradlew assembleRelease -x :app:packageRelease vasdkVerifyArchitecture vasdkAnalyzeCapabilities --console=plain

# 2. Run all unit & Robolectric tests across all 19 projects + publish local Maven artifacts & BOM
./gradlew :valdevra-android-studio-sdk:testDebugUnitTest \
  :vasdk-core:test :vasdk-concurrency:test :vasdk-runtime:testDebugUnitTest \
  :vasdk-architecture:testDebugUnitTest :vasdk-ui:testDebugUnitTest :vasdk-data:testDebugUnitTest \
  :vasdk-network:testDebugUnitTest :vasdk-security:testDebugUnitTest :vasdk-platform:testDebugUnitTest \
  :vasdk-media:testDebugUnitTest :vasdk-hardware:testDebugUnitTest :vasdk-services:testDebugUnitTest \
  :vasdk-ai:test :vasdk-testing:testDebugUnitTest :vasdk-tooling:test :vasdk-compat:testDebugUnitTest \
  :app:testDebugUnitTest publishToMavenLocal --console=plain
```

---

## Documentation & Project Governance

- [`ARCHITECTURE.md`](ARCHITECTURE.md) — Architectural constitution, dependency graph, and layer overview
- [`PROGRESS.md`](PROGRESS.md) — Authoritative module verification matrix and audit evidence
- [`CHANGELOG.md`](CHANGELOG.md) — Release history (`0.1.0`)
- [`CONTRIBUTING.md`](CONTRIBUTING.md) & [`SECURITY.md`](SECURITY.md) — Contributor checklist and vulnerability reporting (`valdevra0@gmail.com`)
- [`docs/`](docs/VASDK_MASTER_SPECIFICATION.md) — Full specification, API design, UI engine, capability runtime, security policy, and publishing guides
- [`LICENSE`](LICENSE) — Apache License 2.0
