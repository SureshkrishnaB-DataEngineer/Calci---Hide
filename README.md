# VaultShield v1.1.0 Release Builds

Signed, R8-minified release artifacts built from `main` @ `64c561d` (`versionCode = 3`, `versionName = "1.1.0"`, `minSdk = 29`, `targetSdk = 36`).

## Files

- `VaultShield-v1.1.0-release.apk` — 18 MB (direct Android install)
- `VaultShield-v1.1.0-release.aab` — 14 MB (Google Play App Bundle)
- `SHA256SUMS.txt` — SHA-256 checksums

## Signing Certificate

- Subject: `CN=VaultShield, OU=Privacy, O=VaultShield, C=IN`
- SHA-256: `b195ea17adbfa3f757776e9059c4fbd72460476bca21ff4ce343db5653e341e1`

## Verification

- 50/50 unit, Robolectric, and Roborazzi screenshot tests passed (0 failures, 0 errors)
- `lintDebug`: 0 errors
- `lintVitalRelease`: passed
- `apksigner verify` (APK): verified
- `jarsigner -verify` (AAB): `jar verified.`
- Zero restricted permissions (`INTERNET`, `READ_CALL_LOG`, `READ_MEDIA_*`, `MANAGE_EXTERNAL_STORAGE`, `BIND_ACCESSIBILITY_SERVICE`, `READ_CONTACTS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)
