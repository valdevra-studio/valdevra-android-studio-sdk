# VASDK — Security Policy

VASDK enforces defense-in-depth across cryptography, transport security, storage, biometric verification, permissions, and input validation.

---

## 1. Cryptography & Key Management (`:vasdk-security`)
- **Hardware-Backed Keys (`VasdkKeyStore`):** Generates AES-256-GCM keys in `AndroidKeyStore` (`KeyProperties.BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`) with StrongBox support (API 28+) and deterministic key rotation (`hasKey`, `deleteKey`, `rotateKey`).
- **Authenticated Encryption (`VasdkAesGcmCipher`):** Enforces 12-byte random IVs and 128-bit GCM authentication tags, failing closed on tampered ciphertext or truncated IVs.
- **Key-Bound Preference Storage (`VasdkSecurePreferences`):** Stores entries with a `v2:` envelope binding preference keys into AES-GCM Associated Authenticated Data (AAD), preventing ciphertext swapping between keys.
- **Hashing & Memory Hygiene (`VasdkHashing`):** Provides SHA-256, constant-time digest comparison, HMAC-SHA256, and `wipe(ByteArray)` / `wipe(CharArray)` helpers.

## 2. Biometric & Device Credential Authentication (`:vasdk-security`)
- **`VasdkBiometricAuth`:** Uses native `android.hardware.biometrics.BiometricManager` / `BiometricPrompt` (API 28+/29+) and `KeyguardManager.isDeviceSecure` fallback checks without adding `androidx.biometric`.

## 3. Transport & Certificate Pinning (`:vasdk-network`)
- **`VasdkCertificatePinner`:** Validates SHA-256 SubjectPublicKeyInfo (`sha256/...`) pins across exact and wildcard hostnames (`*.example.com`).
- **`VasdkWebSocketClient` & `VasdkSseClient`:** Enforce TLS hostname verification and optional `VasdkCertificatePinner` verification prior to upgrading connections or reading event streams.
- **`VasdkCookieJar`:** Honors `Secure` cookie flag (never sending `Secure` cookies over `http://`) and RFC-6265 `Expires` / `Max-Age` eviction.

## 4. Storage, Input & Least-Privilege Guards
- **Path Traversal Protection (`VasdkFileStore`, `VasdkBitmapDecoder`):** Rejects `..` segments and canonicalizes targets inside intended storage directories.
- **SQL Identifier Validation (`VasdkDatabase`):** Validates table/column identifiers and rejects injection-prone tokens before SQL generation; enforces foreign keys when requested.
- **Zero Inherited Dangerous Permissions (`:vasdk-media`, `:vasdk-hardware`):** Library manifests declare zero dangerous permissions; APIs check runtime permissions explicitly and return typed `VasdkError.Platform` failures.
- **Input Validation (`VasdkInputValidator`):** Validates strict `https://` URLs, emails, and bounded identifiers.
