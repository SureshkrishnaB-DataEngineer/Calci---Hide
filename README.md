# VaultShield v1.0.1 — Final Release Artifacts

Hardened, R8-minified, resource-shrunk, signed **VaultShield v1.0.1** (`versionCode = 2`, `minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`) incorporating all security, feature, lint, and UI audit fixes.

## Files
- `VaultShield-v1.0.1-release.apk` (18 MB) — Direct-install signed Android APK (APK Signature Scheme v2 verified).
- `VaultShield-v1.0.1-release.aab` (13 MB) — Signed Play App Bundle (`.aab`, `jarsigner -verify` passed).
- `SHA256SUMS.txt` — SHA-256 checksums for integrity verification.

## Audit Fixes Included
- Zero plaintext temp files during `.pvault` export (direct Tink `SeekableByteChannel` streaming).
- Fixed Tink `SeekableByteChannelDecrypter` prime read before `size()` in both `.pvault` export and Media3 video playback.
- Picker/permission auto-lock guard (`suppressNextAutoLock`) preventing unexpected lockouts during Photo Picker, SAF, `createDeleteRequest()`, and OS permission intents.
- Persistent Tink-encrypted queues for intruder logs & background imports flushed only into `vault_real.db` on REAL unlock.
- Crash-safe `WorkManager` import (`MediaImportWorker`) and app-scoped Photo Picker import.
- RAM-only intruder selfie thumbnail & full-screen viewer + `.pvault` restore confirmation dialog.
- Class 3 Biometric unlock trampoline (`CallLockBiometricActivity`) & `WeakReference` leak fix in `CallLockOverlayManager`.
- Calculator Gate direct-entry guard so normal math doesn't increment failed PIN attempts.
- Removed restricted `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, fixed deprecations, moved adaptive icons to `mipmap-anydpi/`.
- Verified **39 / 39** unit/Robolectric/Roborazzi tests (including `VaultScreen`, `SettingsScreen`, and `1.3x` font-scale) and **0 lint errors**.
