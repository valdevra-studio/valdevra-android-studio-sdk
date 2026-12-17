# VASDK — Known Limitations & Scope Boundaries

1. **Container Test Environment (No Live Physical Device / ADB):**
   - Verification inside this build environment runs on JVM unit tests, Robolectric SDK 36 shadows, loopback TCP sockets, and `VasdkArchitectureValidator`. Physical hardware peripherals (live Bluetooth LE radios, physical NFC tags, hardware StrongBox keystore chips, and live Camera2 ISP streams) require manual QA on physical Android hardware.
2. **Optional JS/npm Compatibility Engine (`:vasdk-compat`):**
   - `:vasdk-compat` provides `VasdkNpmCompatibilityAnalyzer` (package.json/module/DOM/native-addon static classifier) and `VasdkWebViewJsHost` (`android.webkit.WebView` JSON Promise bridge) to uphold VASDK's `< 512 KB` lightweight budget. Pure C/C++ Node native addons (`node-gyp`), OS child-process APIs (`child_process`, `cluster`), and browser DOM mutations remain explicitly classified `UNSUPPORTED` or `REQUIRES_MODIFICATION`. A bundled V8/QuickJS binary engine is intentionally excluded (`DEFERRED`).
3. **Remote Maven Central Publication:**
   - Local Maven (`publishToMavenLocal`) is configured and verified across all 17 SDK/BOM modules. Signing and remote upload to Maven Central await external Sonatype Central Portal / GPG credentials.
4. **Adaptive Form-Factor & AI Provider Integrations:**
   - `:vasdk-services` provides form-factor/adaptive inspection (`VasdkAdaptiveInspector`), and `:vasdk-ai` provides provider-agnostic LLM/tool/agent contracts; consumer apps supply concrete cloud API clients or external hardware integrations.
