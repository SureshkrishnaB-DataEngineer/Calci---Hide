# VaultShield v1.2.0 Release Builds

Signed, R8-minified release artifacts built from `main` @ `9244308` (PR #4, `versionCode = 4`, `versionName = "1.2.0"`, `minSdk = 29`, `targetSdk = 36`).

Includes:
- **Shizuku-based Real App Hiding inside the Calculator Vault (`TASK-016`)** — 100% offline, no root, preserves app data/logins, auto-rehide on app-leave / screen-off / lock, Real-vault-only **Hide** tab, emergency ADB recovery command.
- **SQLCipher code-26 fix + `v1.0.x` seamless migration (`TASK-015`)** — preserved cleanly from `origin/main`.
- **All `v1.1.0` hardening (`S1`–`S9`, `F1`–`F4`, `U1`–`U7`)**.

## Files

- `VaultShield-v1.2.0-release.apk` — 18 MB (direct Android install)
- `VaultShield-v1.2.0-release.aab` — 14 MB (Google Play App Bundle)
- `SHA256SUMS.txt` — SHA-256 checksums

## Signing Certificate

- Subject: `CN=VaultShield, OU=Privacy, O=VaultShield, C=IN`
- SHA-256: `b195ea17adbfa3f757776e9059c4fbd72460476bca21ff4ce343db5653e341e1` (same key as v1.0.0–v1.1.0 for in-place upgrade)

## Verification

- **68/68** unit, Robolectric, and Roborazzi screenshot tests passed (0 failures, 0 errors, 0 skipped)
- `lintDebug`: 0 errors (92 warnings)
- `lintVitalRelease`: passed
- `apksigner verify` (APK): verified
- `jarsigner -verify` (AAB): `jar verified.`
- Zero restricted permissions (`INTERNET`, `READ_CALL_LOG`, `READ_MEDIA_*`, `MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`, `BIND_ACCESSIBILITY_SERVICE`, `READ_CONTACTS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`). Only `moe.shizuku.manager.permission.API_V23` was added for optional Shizuku IPC.
