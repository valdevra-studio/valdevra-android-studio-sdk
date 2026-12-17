# VAS — Build & Publishing Guide

All **VAS — Valdevra Android Studio SDK** artifacts share the Maven Group ID `com.valdevra`, version `0.1.0`, root package `com.valdevra.vas`, and GitHub repository `valdevra-android-studio-sdk`.

---

## 1. Consuming VAS

### Option A: Single Umbrella Artifact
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
  implementation("com.valdevra:vasdk-runtime")
  implementation("com.valdevra:vasdk-ui")
  implementation("com.valdevra:vasdk-network")
  // Optional: implementation("com.valdevra:vasdk-compat")
}
```

---

## 2. Local Maven Publication
All 17 library/umbrella/tooling modules (`:valdevra-android-studio-sdk`, `:vasdk-core` ... `:vasdk-compat`) plus `:vasdk-bom` configure `maven-publish`:
```bash
./gradlew publishToMavenLocal --console=plain
```
Published outputs under `~/.m2/repository/com/valdevra/`:
- Umbrella SDK AAR (`com.valdevra:valdevra-android-studio-sdk`): `valdevra-android-studio-sdk`
- Pure JVM JARs: `vasdk-core`, `vasdk-concurrency`, `vasdk-ai`, `vasdk-tooling`
- Android AARs (each bundling `consumer-rules.pro` and `sources.jar`): `vasdk-runtime`, `vasdk-architecture`, `vasdk-ui`, `vasdk-data`, `vasdk-network`, `vasdk-security`, `vasdk-platform`, `vasdk-media`, `vasdk-hardware`, `vasdk-services`, `vasdk-testing`, `vasdk-compat`
- Maven BOM (`pom`): `valdevra-android-studio-sdk-bom`

Every published `.pom` includes standard Maven Central metadata configured in root `build.gradle.kts`:
- **URL:** `https://github.com/valdevra/valdevra-android-studio-sdk`
- **License:** Apache License 2.0 (`https://www.apache.org/licenses/LICENSE-2.0.txt`)
- **Developer:** `valdevra` (`valdevra0@gmail.com`)
- **SCM:** `scm:git:git://github.com/valdevra/valdevra-android-studio-sdk.git`

---

## 3. Automated Workspace Doctor (`VasdkDoctorPlugin`) & GitHub CI
`:vasdk-tooling` provides Gradle plugin `com.valdevra.vas.doctor` (`VasdkDoctorPlugin`) and `VasdkArchitectureValidator` to enforce:
- Acyclic module dependency graph.
- Zero forbidden external imports inside SDK modules (`com.valdevra.vas.*`).
- Presence of `consumer-rules.pro` across all Android library modules.
- Module size budget compliance (`< 512 KB`).

GitHub Actions workflow `.github/workflows/ci.yml` executes release AAR compilation, `vasdkVerifyArchitecture`, `vasdkAnalyzeCapabilities`, all 18 test suites, and `publishToMavenLocal` on pushes and pull requests targeting `main`.
