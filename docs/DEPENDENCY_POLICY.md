# VASDK — Dependency Policy

## 1. Zero Third-Party Runtime Dependencies Rule

All `:vasdk-*` library and tooling modules must compile and execute solely against:
1. The Kotlin Standard Library (`kotlin-stdlib` supplied by the Kotlin Gradle Plugin).
2. Standard JDK APIs (for JVM modules `:vasdk-core`, `:vasdk-concurrency`, `:vasdk-ai`, `:vasdk-tooling`).
3. Android Framework SDK APIs (`android.*`, `java.*`, `javax.*`, `org.json.*`, `org.xmlpull.*`) for Android library modules.
4. Internal acyclic `:vasdk-*` project dependencies as enforced by `VasdkArchitectureValidator`.

**Strictly Prohibited Inside `:vasdk-*` Main Sources & Build Scripts:**
- `androidx.*` (Core, AppCompat, Lifecycle, Navigation, Room, WorkManager, Compose, Hilt, Security)
- `com.google.android.material.*`
- `com.squareup.*` (OkHttp, Retrofit, Moshi, LeakCanary)
- `io.reactivex.*`
- `dagger.*`, `com.google.dagger.*`, `io.insert-koin.*`
- `org.jetbrains.compose.*`
- `kotlinx.coroutines` (VASDK owns `VasdkDispatchers`, `VasdkTaskToken`, `VasdkChannel`, and `VasdkWorkScheduler` directly)

## 2. Internal Module Dependency DAG

- `:vasdk-core` has **zero** internal module dependencies.
- Leaf/mid-tier capabilities depend only on `:vasdk-core` and strictly lower-tier foundations (e.g., `:vasdk-concurrency`, `:vasdk-runtime`, `:vasdk-data`).
- `:vasdk-compat` and `:vasdk-ai` are optional leaf integrations; no foundational module may depend on them.
- Circular dependencies are automatically rejected at build verification time by `VasdkArchitectureValidator.auditWorkspace`.

## 3. Automated Enforcement

Run `./gradlew vasdkVerifyArchitecture vasdkAnalyzeCapabilities` (registered by `VasdkDoctorPlugin` in `:vasdk-tooling`) or `:vasdk-tooling:test`:
- Audits every `:vasdk-*` `build.gradle.kts` for forbidden external dependency strings.
- Scans every `:vasdk-*` `src/main` `.kt`/`.java` file for forbidden `import` statements.
- Fails if dependency cycles exist or any compiled module artifact exceeds `512 KB`.
- Reports unused declared `:vasdk-*` modules per project via `VasdkBuildCapabilityAnalyzer`.
