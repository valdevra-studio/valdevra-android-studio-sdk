# VAS — Testing Strategy

Every **VAS — Valdevra Android Studio SDK** module is validated through automated unit tests, Robolectric Android SDK 36 tests, architecture governance checks, and live in-app verification (`VasdkVerifier`).

---

## 1. Testing Layers
1. **Pure JVM Unit Tests (`:vasdk-core`, `:vasdk-concurrency`, `:vasdk-ai`, `:vasdk-tooling`):**
   - Execute with zero Android runtime overhead on JVM 11.
   - Verify Java interoperability (`VasdkCoreJavaInteropTest`), SemVer 2.0.0 rules, ACA topological graph resolution, `VasdkChannel` and reactive stream operators, AI schema/tool execution, and workspace DAG/import/R8 compliance (`VasdkArchitectureValidator`).
2. **Robolectric SDK 36 Tests (All 12 Android Library Modules + `:app`):**
   - Exercise Android OS integration (`SQLiteOpenHelper`, `AndroidKeyStore`/cipher, `ComponentCallbacks2`, `PowerManager`, `JobScheduler`, `BiometricManager`, `WebView` bridge shims, `SensorManager`, `CameraManager`, `NdefMessage`, `Canvas` rendering, `AccessibilityNodeProvider`) against API 36.
   - Loopback `ServerSocket` tests validate `VasdkHttpClient`, `VasdkHttpCacheInterceptor`, `VasdkSseClient`, `VasdkWebSocketClient`, `VasdkCookieJar`, and `VasdkTransferClient`.
3. **VASDK Test Harness (`:vasdk-testing`):**
   - `VasdkTestDispatcher` & `VasdkTestClock` for deterministic async and debounce/throttle testing.
   - `VasdkUiTestDriver` driving `VasdkHostView` directly (`tap`, `doubleTap`, `longTap`, `drag`, `scroll`, `typeText`, `sendKey`).
   - `VasdkLeakTracker` (weak-reference GC leak assertions) and `VasdkBenchmark` (latency statistics).
4. **Live Showcase Verification (`:app` — Valdevra Android Studio SDK):**
   - `VasdkVerifier.runAll(context)` runs 14 live module checks inside the application, verified via `ExampleRobolectricTest` alongside Compose UI CUJ assertions.

---

## 2. Full Verification Command
```bash
./gradlew :valdevra-android-studio-sdk:testDebugUnitTest \
  :vasdk-core:test :vasdk-concurrency:test :vasdk-runtime:testDebugUnitTest \
  :vasdk-architecture:testDebugUnitTest :vasdk-ui:testDebugUnitTest :vasdk-data:testDebugUnitTest \
  :vasdk-network:testDebugUnitTest :vasdk-security:testDebugUnitTest :vasdk-platform:testDebugUnitTest \
  :vasdk-media:testDebugUnitTest :vasdk-hardware:testDebugUnitTest :vasdk-services:testDebugUnitTest \
  :vasdk-ai:test :vasdk-testing:testDebugUnitTest :vasdk-tooling:test :vasdk-compat:testDebugUnitTest \
  :app:testDebugUnitTest publishToMavenLocal --console=plain
```
