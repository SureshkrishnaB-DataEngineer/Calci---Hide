# VaultShield v1.3.0 Release Builds

Signed, R8-minified release artifacts built from `main` @ `160d303` (PR #5, `versionCode = 5`, `versionName = "1.3.0"`, `minSdk = 29`, `targetSdk = 36`).

Includes:
- **Easy Guided Setup Wizard for Real App Hiding (`TASK-017`)** — visual 3-step setup wizard with progress bar and auto-checkmarks, 1-tap external shortcuts (Install Shizuku, About Phone, Developer Options, Security / Private Space) with auto-lock grace so users aren't kicked out mid-setup, compact **Quick Restart (After Reboot)** card, **Android 15+ Private Space** no-app option, collapsed **App Hiding Ready** bar, and **1-tap Unhide All** confirmation dialog.
- **Shizuku-based Real App Hiding inside the Calculator Vault (`TASK-016`)** — 100% offline, no root, preserves app data/logins, auto-rehide on app-leave / screen-off / lock, Real-vault-only **Hide** tab, Decoy strictly isolated.
- **SQLCipher code-26 fix + `v1.0.x` seamless migration (`TASK-015`)** — preserved cleanly from `origin/main`.
- **All `v1.1.0` hardening (`S1`–`S9`, `F1`–`F4`, `U1`–`U7`)**.

## Files

- `VaultShield-v1.3.0-release.apk` — 18 MB (direct Android install)
- `VaultShield-v1.3.0-release.aab` — 14 MB (Google Play App Bundle)
- `SHA256SUMS.txt` — SHA-256 checksums

## Signing Certificate

- Subject: `CN=VaultShield, OU=Privacy, O=VaultShield, C=IN`
- SHA-256: `b195ea17adbfa3f757776e9059c4fbd72460476bca21ff4ce343db5653e341e1` (same key as v1.0.0–v1.2.0 for in-place upgrade)

## Verification

- **74/74** unit, Robolectric, and Roborazzi screenshot tests passed (0 failures, 0 errors, 0 skipped)
- `lintDebug`: 0 errors (94 warnings, 1 info)
- `lintVitalRelease`: passed
- `apksigner verify` (APK): verified
- `jarsigner -verify` (AAB): `jar verified.`
- Zero restricted permissions (`INTERNET`, `READ_CALL_LOG`, `READ_MEDIA_*`, `MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`, `BIND_ACCESSIBILITY_SERVICE`, `READ_CONTACTS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`). Only `moe.shizuku.manager.permission.API_V23` is added beyond the v1.1.0 baseline for optional Shizuku IPC.
