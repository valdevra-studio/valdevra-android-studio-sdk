# Contributing to VAS (Valdevra Android Studio SDK)

## 1. Core Engineering Rules

Before modifying or adding any module in VAS:
1. Read `PROGRESS.md`, `docs/DEPENDENCY_POLICY.md`, and `docs/MODULE_ARCHITECTURE.md`.
2. Verify any new capability belongs inside an existing `:vasdk-*` module or justifies a new module via `VasdkModuleScaffolder`.
3. Never introduce third-party libraries or `androidx.*` / Compose / OkHttp / Hilt / Room imports into any SDK module (`com.valdevra.vas.*`). Keep `:app` showcase UI cleanly separated from framework modules.
4. Add or update `consumer-rules.pro` for every Android library module.

## 2. Verification Checklist (Required Before Completion)

Run the workspace verification and unit/Robolectric test suites:

```bash
# Audit dependency independence, DAG acyclicity, and <512 KB budgets
./gradlew assembleRelease -x :app:packageRelease vasdkVerifyArchitecture vasdkAnalyzeCapabilities --console=plain

# Run tests across all SDK modules, umbrella artifact, showcase app, and publish local BOM/artifacts
./gradlew :valdevra-android-studio-sdk:testDebugUnitTest \
  :vasdk-core:test :vasdk-concurrency:test :vasdk-runtime:testDebugUnitTest \
  :vasdk-architecture:testDebugUnitTest :vasdk-ui:testDebugUnitTest :vasdk-data:testDebugUnitTest \
  :vasdk-network:testDebugUnitTest :vasdk-security:testDebugUnitTest :vasdk-platform:testDebugUnitTest \
  :vasdk-media:testDebugUnitTest :vasdk-hardware:testDebugUnitTest :vasdk-services:testDebugUnitTest \
  :vasdk-ai:test :vasdk-testing:testDebugUnitTest :vasdk-tooling:test :vasdk-compat:testDebugUnitTest \
  :app:testDebugUnitTest publishToMavenLocal --console=plain
```

## 3. Progress & Documentation Discipline

- Update `PROGRESS.md`, `CHANGELOG.md`, and `docs/FEATURE_IMPLEMENTATION_MATRIX.md` after every milestone.
- Only mark capabilities `VERIFIED` when backed by passing tests or Gradle checks run against the final code state; mark unconfigured external infrastructure (such as remote Maven Central GPG credentials) truthfully as `DEFERRED`.
