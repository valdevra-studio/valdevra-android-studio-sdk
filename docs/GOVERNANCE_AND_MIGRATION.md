# VASDK — Governance & Migration Guide

## Module Dependency Governance
1. `:vasdk-core` MUST have zero dependencies on any other `:vasdk-*` module or third-party library.
2. No `:vasdk-*` runtime module may depend on Jetpack Compose, AndroidX, Retrofit, OkHttp, Room, Hilt, or RxJava.
3. Optional integrations (e.g., hosting `VasdkHostView` inside Compose via `AndroidView`, or binding an external LLM endpoint to `VasdkAiProvider`) live strictly inside the consumer app or isolated adapter modules.
4. Automated verification via `:vasdk-tooling` (`VasdkArchitectureValidator.auditWorkspace`) runs in CI/unit tests to reject cycles or forbidden dependencies immediately.

## Migrating Common Android Patterns to VASDK

| Conventional Stack | VASDK Equivalent | Key Advantage |
| :--- | :--- | :--- |
| `Retrofit` + `OkHttp` | `VasdkHttpClient` + `VasdkCookieJar` + `VasdkWebSocketClient` | Zero transitive deps; `VasdkResult` + `VasdkTaskToken` cancellation |
| `WorkManager` | `VasdkWorkScheduler` (`:vasdk-concurrency`) | Lightweight constraint + unique policy engine without SQLite startup bloat |
| `Hilt` / `Koin` | `VasdkContainer` (`:vasdk-architecture`) | Zero reflection, zero annotation processing, explicit child scopes |
| `Coil` / `Glide` | `VasdkImageLoader` + `VasdkBitmapDecoder` (`:vasdk-media`) | Integrated `VasdkMemoryCache` + bounded `VasdkDiskCache` |
| `Compose` / `RecyclerView` | `VasdkHostView` + `vasdkUi` + `VasdkLazyColumn` (`:vasdk-ui`) | Native Canvas rendering & viewport virtualization with 0 framework overhead |
| `EncryptedSharedPreferences` | `VasdkKeyStore` + `VasdkSecurePreferences` (`:vasdk-security`) | Direct `AndroidKeyStore` AES-256-GCM without Jetpack Security |
