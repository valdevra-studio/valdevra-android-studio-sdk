# VASDK — Compatibility & Footprint Matrix

| Parameter | Supported Range / Value | Notes |
| :--- | :--- | :--- |
| **Android `minSdk`** | API 24 (Android 7.0) | Verified across all Android library modules |
| **Android `compileSdk` / `targetSdk`** | API 36 (Android 16) | Robolectric SDK 36 test matrix active |
| **JVM Bytecode Target** | Java 11 | Full Kotlin + Java caller interoperability (`@JvmOverloads`) |
| **Kotlin Toolchain** | 2.4.x / AGP 9.1.1 built-in Kotlin | No legacy kapt/external Kotlin Android plugin required |
| **External Runtime Deps (`:vasdk-*`)** | `0` third-party libraries | Zero AndroidX, Compose, OkHttp, Retrofit, Hilt, or Room inside SDK |
| **Theme Dynamic Color** | API 31+ (`system_accent1_*`) | Graceful fallback to `VasdkTheme.Light` / `VasdkTheme.Dark` on API 24–30 |
| **Adaptive Form Factors** | Phone, Tablet, Foldable, TV, Watch, Auto | Driven natively by `VasdkAdaptiveInspector` without WindowManager deps |
| **Artifact Footprint Budget** | `< 512 KB` per module | Enforced continuously by `:vasdk-tooling` `VasdkArchitectureValidator` |

## Versioning & Deprecation Policy
1. **Semantic Versioning (`MAJOR.MINOR.PATCH`):** Checked at runtime by `VasdkVersion`.
2. **Binary & Source Compatibility:** Public types in `com.valdevra.vas.*` remain additive within a `MINOR` series; breaking changes require a full `@Deprecated(level = WARNING -> ERROR)` cycle across at least one minor release before removal in a `MAJOR` release.
