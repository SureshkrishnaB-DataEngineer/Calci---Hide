# VaultShield v1.0.0 — Final Release Artifacts

This orphan branch hosts the compiled, R8-minified, resource-shrunk, signed **VaultShield v1.0.0** (`versionCode = 1`, `minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`) build outputs without polluting `main`.

## Files
- `VaultShield-v1.0.0-release.apk` (18 MB) — Direct-install signed Android APK (APK Signature Scheme v2 verified).
- `VaultShield-v1.0.0-release.aab` (13 MB) — Signed Play App Bundle (`.aab`, `jarsigner -verify` passed).
- `SHA256SUMS.txt` — SHA-256 checksums for integrity verification.

## Note on Signing Key
Signed with a self-signed RSA-2048 release keystore (SHA-256 cert fingerprint `b195ea17adbfa3f757776e9059c4fbd72460476bca21ff4ce343db5653e341e1`) kept strictly outside git. For Google Play Store production uploads, configure your permanent keystore in GitHub Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) so CI signs automatically.
