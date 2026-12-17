# Security Policy — VAS (Valdevra Android Studio SDK)

## Supported Versions

| Version | Supported |
| :--- | :--- |
| `0.1.x` | Yes |

## Reporting a Vulnerability

Please report security vulnerabilities responsibly rather than opening a public GitHub issue:

- **Contact:** `valdevra0@gmail.com`
- **Subject prefix:** `[SECURITY][VAS]`
- **Include:** Affected module (e.g., `:vasdk-security`, `:vasdk-network`), VAS version, Android API level, reproduction steps or PoC, and impact summary.

We aim to acknowledge reports within 48 hours and coordinate remediation and disclosure promptly.

For architectural security guarantees (KeyStore AES-256-GCM, `v2:` AAD preferences, certificate pinning, path traversal guards, SQL identifier validation, and XXE hardening), see [`docs/SECURITY_POLICY.md`](docs/SECURITY_POLICY.md).
