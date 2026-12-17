# Contributing to VAS — Valdevra Android Studio SDK

Thank you for contributing to **VAS (`com.valdevra:valdevra-android-studio-sdk`)**.

## Engineering Constitution

Every change to a `:vasdk-*` or `:valdevra-android-studio-sdk` module must honor VAS's three core principles:

1. **Lightweight:** Keep module release artifacts strictly under **512 KB**, minimize allocations and reflection, and declare only necessary module dependencies.
2. **Independent:** Never add third-party libraries or `androidx.*`, Compose, OkHttp, Retrofit, Hilt, Room, or `kotlinx.coroutines` imports inside SDK modules (`com.valdevra.vas.*`). Keep `:app` showcase UI isolated from SDK library modules.
3. **Compatible:** Preserve Android API `24`–`36` compatibility, Java `11` bytecode, Java interoperability, SemVer `2.0.0`, and R8 `consumer-rules.pro` in every Android library module.

## Local Development & Verification

Before opening a pull request, run the full verification suite:

```bash
# 1. Verify DAG acyclicity, independence, consumer-rules.pro, and <512 KB release budgets
./gradlew assembleRelease -x :app:packageRelease vasdkVerifyArchitecture vasdkAnalyzeCapabilities --console=plain

# 2. Run all unit & Robolectric tests across all 19 Gradle projects and test Maven publication
./gradlew :valdevra-android-studio-sdk:testDebugUnitTest \
  :vasdk-core:test :vasdk-concurrency:test :vasdk-runtime:testDebugUnitTest \
  :vasdk-architecture:testDebugUnitTest :vasdk-ui:testDebugUnitTest :vasdk-data:testDebugUnitTest \
  :vasdk-network:testDebugUnitTest :vasdk-security:testDebugUnitTest :vasdk-platform:testDebugUnitTest \
  :vasdk-media:testDebugUnitTest :vasdk-hardware:testDebugUnitTest :vasdk-services:testDebugUnitTest \
  :vasdk-ai:test :vasdk-testing:testDebugUnitTest :vasdk-tooling:test :vasdk-compat:testDebugUnitTest \
  :app:testDebugUnitTest publishToMavenLocal --console=plain
```

## Pull Request Expectations

- Ensure `vasdkVerifyArchitecture` and `vasdkAnalyzeCapabilities` report zero violations, zero cycles, `unused=[]`, and `undeclared=[]`.
- Update `CHANGELOG.md`, `PROGRESS.md`, and relevant files in `docs/` when adding public APIs or changing behavior.
- See [`docs/CONTRIBUTING.md`](docs/CONTRIBUTING.md) and [`docs/BUILD_AND_PUBLISHING.md`](docs/BUILD_AND_PUBLISHING.md) for detailed architecture and publishing guidelines.
