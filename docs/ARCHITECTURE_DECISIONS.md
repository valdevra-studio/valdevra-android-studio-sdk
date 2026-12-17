# VASDK — Architectural Decision Records (ADRs)

## ADR-001: Pure Kotlin JVM Core & Concurrency (`:vasdk-core`, `:vasdk-concurrency`)
- **Decision:** `:vasdk-core` and `:vasdk-concurrency` compile as pure `org.jetbrains.kotlin.jvm` artifacts with zero Android SDK and zero third-party runtime dependencies.
- **Rationale:** Guarantees architectural independence, ultra-fast JVM unit testing, and compile-time prevention of Android context leaks into core domain contracts.

## ADR-002: Independent Native Canvas UI Engine (`:vasdk-ui`)
- **Decision:** `:vasdk-ui` implements its own layout constraint solver (`VasdkConstraints`), node tree (`VasdkNode`), virtualized list (`VasdkLazyColumn`), scroll container (`VasdkScrollColumn`), focusable text input (`VasdkTextInput`), and chart/gauge vector primitives directly on `android.view.View` and `android.graphics.Canvas`.
- **Rationale:** Eliminates mandatory reliance on Jetpack Compose or AndroidX UI while still allowing seamless embedding inside Compose (`AndroidView`) or standalone `Activity` trees.

## ADR-003: Zero-Third-Party Standard Library Primitives
- **Decision:** Networking (`HttpURLConnection` + raw RFC-6455 `Socket`/`SSLSocket`), SQLite persistence (`SQLiteOpenHelper`), JSON (`org.json`), DI (`VasdkContainer` reflection-free factories), and security (`AndroidKeyStore` + AES-256-GCM) are implemented directly over JVM and Android OS primitives.
- **Rationale:** Keeps per-module artifact footprints minimal, avoids transitive dependency conflicts, and preserves 100% ownership of public APIs.

## ADR-004: Least-Privilege Hardware & Media Isolation (`:vasdk-media`, `:vasdk-hardware`)
- **Decision:** Library manifests for `:vasdk-media` and `:vasdk-hardware` declare **zero** dangerous permissions (`CAMERA`, `RECORD_AUDIO`, `ACCESS_FINE_LOCATION`, `BLUETOOTH_SCAN`). All privileged APIs perform explicit runtime permission checks and return `VasdkResult.Failure(VasdkError.Platform(..., missingPermission = ...))`.
- **Rationale:** Complies with Google Play Developer Program least-privilege policies so consumer apps never inherit unused permissions.
