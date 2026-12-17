# VAS — Roadmap & Release Track

## Phase A — Core Foundation & Modular Ecosystem (`0.1.0`) — `VERIFIED`
- Complete 16 SDK/tooling modules + umbrella SDK (`:valdevra-android-studio-sdk`) + Maven BOM (`:vasdk-bom`) + showcase workbench (`:app`).
- Enforce zero external dependencies, acyclic module graph, `< 512 KB` module budgets, and consumer ProGuard/R8 rules.
- Full unit/Robolectric test coverage and `publishToMavenLocal` publication.

## Phase B — Production Depth & Ergonomics (`0.1.0+`) — `VERIFIED`
- Reactive stream operators (`scan`, `buffer`, `distinctUntilChanged`, `filter`, `debounce`, `throttleFirst`, `zipWith`), `VasdkStore` reducers & middlewares.
- Multi-stack bottom navigation (`VasdkMultiStackNavigator`) & `VasdkNavigationGuard` redirection/cancellation.
- Expanded Canvas UI: `offset` (draw + `hitTest`), `clipCircle`/`clipRounded`, `aspectRatio`, `shadow`, `VasdkScrollRow` horizontal scroll/fling, `VasdkCompositionLocal`/`VasdkMemoStore`, `VasdkAnnotatedText`, `VasdkIconButton`, `VasdkFloatingActionButton`, `VasdkRatingBar`, `VasdkBottomSheet`, `VasdkNavigationBar`.
- Native `VasdkXml` (XXE-safe `XmlPullParser`) and schema-versioned `VasdkBinaryCodec`, `VasdkWindowInsetsHelper`, `VasdkBatteryMonitor`, and `VasdkBuildCapabilityAnalyzer` (`vasdkAnalyzeCapabilities`).

## Phase C — Distribution & Ecosystem Infrastructure — `DEFERRED` / Planned
- **Remote Maven Central Publishing (`0.2.0`):** Configure Sonatype OSSRH / Central Portal token & GPG signing in CI (`VASDK-DIST-002`).
- **Physical Device / Instrumented Benchmark Suite:** Extend `VasdkBenchmark` baseline measurements across physical Android hardware profiles outside headless containers.
- **API Binary Compatibility Baseline:** Store golden `.api` snapshots produced by `VasdkApiSurfaceScanner` for automated PR diffing in CI.
