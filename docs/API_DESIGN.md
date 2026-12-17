# VASDK — API Design & Conventions

## 1. Core Principles

- **Explicit Return Types over Unchecked Exceptions:** Fallible SDK operations return `VasdkResult<T>` (`Success` / `Failure` carrying a sealed `VasdkError` subtype: `Validation`, `Io`, `Network`, `Security`, `State`, `Platform`, `Cancelled`, `Unexpected`).
- **Lifecycle & Cancellation Ownership:** Operations spawning work or registering listeners accept a `VasdkTaskToken` or return a `VasdkDisposable` compatible with `VasdkCompositeDisposable`.
- **Java Interoperability:** Static utility facades in core/platform (`VasdkResult`, `VasdkDeviceCapabilities`, `VasdkPermissionManager`, `VasdkClipboard`, `VasdkHaptics`, `VasdkNotificationHelper`, `VasdkWindowInsetsHelper`) expose `@JvmStatic` entrypoints.

## 2. State Management & Reactive Contracts

- **Point-in-time Observable State (`VasdkObservable<T>` / `VasdkMutableState<T>`):** Thread-safe copy-on-write observer sets, optional immediate emission on `observe(notifyImmediately = true)`, plus stream operators (`map`, `distinctUntilChanged`, `filter`, `debounce`, `throttleFirst`, `zipWith`, `scan`, `buffer`).
- **Unidirectional Store (`VasdkStore<S, A>`):** Predictable reducer transitions `(state, action) -> newState`, ordered `VasdkStoreMiddleware<S, A>` interception, and atomic multi-action `transaction { ... }`.
- **State Holders (`VasdkStateHolder`):** Survives configuration changes cleanly and cancels owned `launchTask` jobs automatically on `dispose()`.

## 3. Dependency Injection & Navigation APIs

- **DI (`VasdkContainer`):** Explicit `singleton`, `factory`, `scoped` bindings without reflection or annotation processors (`register(type, scope)` / `resolve<T>()` / `createScope()`).
- **Navigation (`VasdkNavigator`, `VasdkMultiStackNavigator`):** Type-safe argument access (`arg`, `intArg`), deep-link templates (`vasdk://sdk/{mod}`), navigation guards (`VasdkNavigationGuard` returning `Allow`, `Cancel`, or `Redirect`), and lossless JSON `Bundle` state restoration via `VasdkStateStore`.

## 4. Public Surface Governance

- `:vasdk-tooling`'s `VasdkApiSurfaceScanner` extracts all public top-level declarations across every `:vasdk-*` module so breaking API changes are detectable prior to minor/major releases.
- Versioning follows SemVer 2.0.0 enforced programmatically by `VasdkVersion.isCompatibleWith`.
