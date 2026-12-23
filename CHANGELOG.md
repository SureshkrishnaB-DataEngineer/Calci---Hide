# Changelog

All notable changes to **VaultShield (Calci---Hide)** are documented here.

## [1.2.0] - 2026-12-23 (`versionCode = 4`)
### Added
- **Shizuku-based Real App Hiding inside the Calculator Vault** (100% offline, no root):
  - Added `dev.rikka.shizuku:api:13.1.5` and `dev.rikka.shizuku:provider:13.1.5`, enabled AIDL, declared `rikka.shizuku.ShizukuProvider`, and added `<package android:name="moe.shizuku.privileged.api" />` to `<queries>`.
  - Added `IAppHideService.aidl` and `ShizukuAppHideUserService` running in Shizuku's UID 2000 process using strict argument arrays (`pm disable-user --user 0` / `pm enable --user 0`).
  - Added pure-Kotlin `AppHideDecisionEngine` enforcing strict package-name regex validation, self/Shizuku/launcher/system blocklists, launch-grace auto-rehide rules, and sanitized emergency ADB recovery commands.
  - Added `ShizukuAppHideManager` for lifecycle-safe binder/permission tracking and safe `UserService` binding.
  - Added Real-vault-only **Hide** tab (`HideAppsScreen`) with Shizuku setup status card, Wireless Debugging guide, searchable app picker, **Open**, **Unhide**, **Re-hide All**, and copyable emergency ADB unhide command (`adb shell pm enable --user 0 <pkg>`).
  - Upgraded Room `VaultDatabase` to **v2** with lossless `MIGRATION_1_2` creating `hidden_apps` (`HiddenAppEntity` / `HiddenAppDao`).
  - Extended `EncryptedPrefsStore` (`hiddenPackagesSnapshot`, `temporarilyUnhiddenPackages`, `autoRehideHiddenApps`), `VaultShieldApplication` (`rehidePackages`, `rehidePackagesAsync`), and `AppLockMonitorService` (auto-rehide on app-leave after 5 s grace and on `ACTION_SCREEN_OFF`).
  - Added `AppHideDecisionEngineTest`, `HiddenAppDao` Robolectric isolation test, and `hideAppsScreen_screenshot` Roborazzi test.
  - Added ProGuard/R8 keep rules for `rikka.shizuku.**`, `moe.shizuku.**`, `IAppHideService`, and `ShizukuAppHideUserService`.
- Added repository tracking documentation: `AGENTS.md`, `PROJECT_CONTEXT.md`, `DEVELOPMENT_STATUS.md`, `DEVELOPMENT_PLAN.md`, `TASK_TRACKER.md`, `SESSION_HANDOFF.md`, and `CHANGELOG.md`.

### Changed
- Bottom navigation bar in **Real Vault** mode now shows 5 concise tabs (`Vault`, `Hide`, `Lock`, `Calls`, `Settings`).
- **Decoy Vault** mode remains strictly limited to 2 tabs (`Vault`, `Settings`) with zero visibility into hidden apps or Shizuku controls.
- Updated `README.md` and `PRIVACY_POLICY.md`.
- **Verified:** 56/56 unit/Robolectric/Roborazzi tests passed (0 failures, 0 errors), `lintDebug` 0 errors (92 warnings), `lintVitalRelease` passed, R8-minified signed APK (`ee0ce1d4…`, 18 MB) and AAB (`4c65d216…`, 14 MB) verified via `apksigner verify` and `jarsigner -verify`. Only `moe.shizuku.manager.permission.API_V23` was added; zero restricted permissions.

## [1.1.0] - 2026-12-23 (`versionCode = 3`, PR #3 @ `64c561d`)
### Added / Changed
- **S1:** Two-factor PIN-bound `VaultKeyEnvelope` (PBKDF2 600k + Keystore `vaultWrapAead`), split `prefsAead` vs `vaultWrapAead`, Tink ECIES hybrid sealing for locked-state background imports and intruder selfies.
- **S2 / S8:** Streaming `.pvault` v2 backup via Tink `AesGcmHkdfStreaming` (4 KB segments, min 600k PBKDF2, min 12-char passphrase).
- **S3:** Isolated `vault_blobs_real/` and `vault_blobs_decoy/`, independent per-vault media keys, Decoy-safe Settings.
- **S4:** Atomic Room restore transaction with blob rollback, duplicate skipping, and orphan `.enc` cleanup.
- **S5:** Redundant `vault_keys_shadow.pb` and non-destructive `CorruptedPrefsRecoveryScreen`.
- **S6:** 6–12 digit PINs, OWASP 600k PBKDF2, monotonic reboot-aware `LockoutClock`.
- **S7:** `BiometricPrompt` `CryptoObject` invalidated on new enrollment + shared-phone warning dialog.
- **S9:** 60 s external picker background timeout + `EXTRA_IS_SENSITIVE` Recovery Key clipboard flag.
- **F1–F4:** Data-loss warning, last-backup date, Verify Backup, Change Master PIN, automatic Recovery Key rotation, zero-temp-file in-app `EncryptedPdfViewer`, multi-select move/trash.
- **U1–U7:** Single-salt fast calc eval, quiet lockout, real `RAD`/`DEG` toggle, long-press `=` recovery, import retry/notification, leftover-originals warning with Gallery shortcut, disguise limits note, drag-pattern setup, responsive landscape calculator.
- Added `README.md` and `PRIVACY_POLICY.md`.
- Verified: 50/50 tests passing, `lintDebug` 0 errors, `lintVitalRelease` passed, signed APK/AAB on `release-artifacts/v1.1.0`.

## [1.0.1] - 2026-12-23 (`versionCode = 2`, PR #2 @ `16003e8`)
- Fixed all v1.0.0 audit findings (39/39 tests passing, `lintDebug`/`lintVitalRelease` 0 errors, signed APK/AAB on `release-artifacts/v1.0.1`).

## [1.0.0] - 2026-12-23 (`versionCode = 1`, PR #1 @ `10ebe83`)
- Initial VaultShield Android application build (Kotlin, Compose, Material 3, Room + SQLCipher, Tink, App Lock, Call Lock, Calculator Disguise, `.pvault` v1 backup).
