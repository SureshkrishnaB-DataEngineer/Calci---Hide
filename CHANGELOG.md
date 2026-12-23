# Changelog — VaultShield

Chronological record of meaningful changes committed to this repository. Format loosely follows [Keep a Changelog](https://keepachangelog.com/).

---

## [1.3.0] - 2026-12-23 (`versionCode = 5`, PR #5)
### Added (`TASK-017`) — Guided Easy Setup for Real App Hiding
- Added pure-Kotlin `AppHideSetupAdvisor` computing 3-step wizard states, post-reboot quick-restart detection, and Android 15+ Private Space availability.
- Replaced text instructions in `HideAppsScreen` with a visual **Easy 3-Step Setup Wizard** (progress bar + auto-checkmarks): **1. Install Shizuku** (Play Store / official site), **2. Start Shizuku** (`Developer Options`, `About Phone`, `Open Shizuku`), **3. Allow VaultShield** (`Allow Hide Apps`).
- Added `shizukuSetupCompletedOnce` in `EncryptedPrefsStore` so after a phone reboot users see a compact **Quick Restart (~10 sec)** card instead of the full setup wizard.
- Added **No-App Option (Android 15+)** card linking directly to `Settings.ACTION_SECURITY_SETTINGS` (Private Space) on API 35+.
- Added `markExternalLaunch()` on all setup shortcuts so users are never kicked back to the PIN screen mid-setup.
- Added **1-tap Unhide All** button with confirmation dialog inside `HideAppsScreen`.
- Added `AppHideSetupAdvisorTest` (4 unit tests) and Roborazzi screenshot tests (`hideAppsSetupWizard_screenshot`, `hideAppsPostReboot_screenshot`).
- **Permissions unchanged:** zero `INTERNET`, `QUERY_ALL_PACKAGES`, or restricted permissions added.
- **Verification:** **74/74 tests passed** (0 failures, 0 errors, 0 skipped), `lintDebug` **0 errors** (94 warnings), `lintVitalRelease` passed, signed APK (`42813db8…`, 18 MB) & AAB (`3daa1ea8…`, 14 MB) verified via `apksigner verify` and `jarsigner -verify`. Visually inspected `hideAppsSetupWizard_screenshot.png` and `hideAppsPostReboot_screenshot.png`.

## [1.2.0] - 2026-12-23 (`versionCode = 4`, PR #4)
### Added (`TASK-016`) — Shizuku-Based Real App Hiding Inside Calculator
- Added `dev.rikka.shizuku:api:13.1.5` & `dev.rikka.shizuku:provider:13.1.5`, enabled AIDL (`aidl = true`), declared `rikka.shizuku.ShizukuProvider` & `<package android:name="moe.shizuku.privileged.api" />` in `<queries>`, and added R8 keep rules (`rikka.shizuku.**`, `moe.shizuku.**`, `IAppHideService`, `ShizukuAppHideUserService`).
- Added `IAppHideService.aidl`, `ShizukuAppHideUserService` (UID 2000 process invoking `pm disable-user --user 0` / `pm enable --user 0` via `ProcessBuilder` argument arrays), `ShizukuAppHideManager`, and pure-Kotlin `AppHideDecisionEngine` (strict package-name regex, self/Shizuku/launcher/system blocklist, launch-grace auto-rehide rules, sanitized emergency ADB command).
- Upgraded Room `VaultDatabase` to **`version = 2`** (`identityHash = "be76893ca9f171cb3f635d1ec65fa040"`) with lossless `MIGRATION_1_2` creating `hidden_apps` (`HiddenAppEntity` / `HiddenAppDao`), registered inside `openAndVerifyEncrypted()`.
- Added `hiddenPackagesSnapshot`, `temporarilyUnhiddenPackages`, and `autoRehideHiddenApps` to `EncryptedPrefsStore`.
- Added Real-vault-only **Hide** tab (`HideAppsScreen`) with Shizuku status card, Wireless Debugging setup guide, searchable app picker, **Open**, **Unhide**, **Re-hide All**, and copyable emergency ADB recovery command.
- Wired auto-rehide on app-leave (after 5 s launch grace) and `ACTION_SCREEN_OFF` inside `AppLockMonitorService`, plus explicit re-hide on **Lock Vault**.
- **Decoy isolation preserved:** Real vault shows 5 tabs (`Vault`, `Hide`, `Lock`, `Calls`, `Settings`); Decoy vault shows only 2 tabs (`Vault`, `Settings`).
- **Verification:** Merged cleanly with `origin/main` (`2ebedc7`, including `TASK-015` SQLCipher code-26 fix); **68/68 tests passing** (0 failures, 0 errors, 0 skipped), `lintDebug` **0 errors** (92 warnings). Live Shizuku Wireless Debugging IPC remains `NEEDS TESTING` on physical Android hardware.

## [Unreleased] — Phase 7 (Documentation, SQLCipher Fix & Audit Remediation)
### Fixed (2026-12-23) — SQLCipher `SQLiteNotADatabaseException: file is not a database (code 26)`
- **Root Cause Identified:**
  1. **Primary (`v1.0.x → v1.1.0` upgrade break):** `EncryptedPrefsStore.kt` changed `PREFS_AAD` from `"vaultshield_prefs_v1"` to `"vaultshield_prefs_v2"` with no fallback, and removed `wrappedRealDbKeyBase64` / `wrappedDecoyDbKeyBase64`. Upgrading caused `CorruptedPrefsRecoveryScreen` with no shadow keys; clicking `RESET` deleted `vault_prefs.pb` while leaving `databases/vault_real.db` and `vault_decoy.db` on disk. Re-setup then generated a brand-new random 32-byte DB key, causing SQLCipher to throw `SQLiteNotADatabaseException (code 26)` on `SELECT COUNT(*) FROM sqlite_schema;`.
  2. **Secondary (Decoy rotation stale sidecars):** `MainActivity.kt` called `getDatabasePath(DECOY_DB_NAME).delete()` without removing `-wal`, `-shm`, or `-journal` sidecars.
  3. **Secondary (Lazy DB open & double-tap race):** `VaultDatabase.openEncrypted()` built Room lazily with no controlled error handling (crashing Compose collectors), did not reject empty passphrases or plain SQLite files, did not zeroize `passphraseCopy` on close, and `MainActivity.onEqualsCandidatePin` had no concurrency guard against rapid double-taps.
  4. **Previous vs. New Behavior:** Previously, `v1.0.x` prefs triggered a false corruption screen, `resetCorruptedStoreForReSetup()` deleted `vault_prefs.pb` without backup, and code-26 errors crashed the app. Now, `v1.0.x` prefs decrypt non-destructively via `v2 → v1` AAD fallback and preserve the exact DB key across upgrade; all DB opens verify `SELECT COUNT(*) FROM sqlite_schema;` inside `openAndVerifyEncrypted()`; failures show `DatabaseErrorRecoveryScreen` without modifying or deleting any DB file; Decoy rotation and explicit reset always create a verified backup copy in `recovery_backups/` first and remove stale sidecars.
- **Files Created:** `VaultDatabaseDiagnostics.kt`, `DatabaseErrorRecoveryScreen.kt`, `VaultDatabaseDiagnosticsTest.kt`, `PrefsMigrationAndRecoveryTest.kt`.
- **Files Modified:** `VaultDatabase.kt`, `EncryptedPrefsStore.kt`, `KeyHierarchyManager.kt`, `VaultKeyEnvelope.kt`, `VaultShieldApplication.kt`, `MainActivity.kt`, `VaultDatabaseRobolectricTest.kt`, `VaultShieldScreenshotTest.kt`.
- **Verification:** `gradle testDebugUnitTest lintDebug recordRoborazziDebug assembleDebug --stacktrace` — **BUILD SUCCESSFUL** (**62/62 tests passing**, 0 failures, 0 lint errors). Physical-device SQLCipher runtime verification against an existing encrypted DB remains `NEEDS TESTING`.

### Added (2026-12-23)
- Permanent GitHub-centric documentation suite: `AGENTS.md`, `SESSION_HANDOFF.md`, `PROJECT_CONTEXT.md`, `REQUIREMENTS.md`, `DEVELOPMENT_STATUS.md`, `DEVELOPMENT_PLAN.md`, `TASK_TRACKER.md`, `TECHNICAL_ARCHITECTURE.md`, `DATABASE_SCHEMA.md`, `API_DOCUMENTATION.md`, `DECISION_LOG.md`, `TESTING_DOCUMENTATION.md`, `DEPLOYMENT_GUIDE.md`, and `CHANGELOG.md`.
- Expanded `README.md` with installation, environment setup, build/test/deploy commands, and links to all documentation files.

- **Release Signing (`TASK-011`):** Configured GitHub Actions release signing secrets (`[HIDDEN]`) and verified signed `app-release.apk` & `app-release.aab` (with R8 enabled) in CI run `51277158938`.

### Discovered (Audit Findings — Not Yet Fixed)
- Unused legacy `appLockPinHash`, `appLockPinSalt`, `appLockPinIterations` fields in `EncryptedPrefsStore.kt`.
- `CallLockOverlayManager` omits Intruder Selfie capture, Pattern option, and lifecycle-managed coroutine scope.
- `TrashPurgeWorker` only purges when unlocked; no purge triggered on vault unlock.
- `.pvault` v2 backup omits thumbnails (`thumbFileName`), lacks note/folder dedup on repeated restores, and does not zeroize the `verifyBackup` buffer.
- CI runs `recordRoborazziDebug` rather than `verifyRoborazziDebug` (no baseline goldens committed).

---

## [1.1.0] (`versionCode = 3`) — 2026-12-23
**Commit:** `12b0d55` (merged via PR #3 `64c561d`) — *Security, Reliability & UX Hardening*

### Added
- **S1:** Two-factor PIN-bound `VaultKeyEnvelope` (PBKDF2 600k + Keystore `vaultWrapAead`), Tink `ECIES_P256` hybrid sealing for locked-state background imports and intruder selfies, split `prefsAead` vs `vaultWrapAead` keysets.
- **S2:** Streaming `.pvault` v2 backup via Tink `AesGcmHkdfStreaming` (4 KB segments).
- **S3:** Isolated `vault_blobs_real/` and `vault_blobs_decoy/`, per-vault independent media keys, Decoy-safe Settings with App Lock & Call Lock tabs hidden.
- **S4:** Atomic Room restore transaction with blob rollback, media duplicate skipping, and automatic orphan `.enc` cleanup.
- **S5:** Non-destructive `CorruptedPrefsRecoveryScreen` + redundant `vault_keys_shadow.pb` shadow key backup.
- **S6:** Monotonic reboot-aware `LockoutClock` (`elapsedRealtime()` + `BOOT_COUNT`).
- **S7:** `BiometricCryptoHelper` binding `BiometricPrompt` to a Keystore key invalidated on new biometric enrollment, plus warning dialog in Settings.
- **F1:** Data-loss warning, last-backup timestamp, and **Verify Backup** action.
- **F2:** **Change Master PIN** flow and automatic Recovery Key rotation after use.
- **F3:** Zero-temp-file in-app `EncryptedPdfViewerDialog` (`PdfRenderer` + `StorageManager.openProxyFileDescriptor`).
- **F4:** Long-press multi-select, Move to Folder, and bulk Trash in `VaultScreen`.
- **Tests:** `LockoutClockTest`, `VaultKeyEnvelopeTest`, expanded `EncryptedBackupManagerTest`, `CalculatorEngineTest`, `PinHasherTest`, and `VaultShieldScreenshotTest` (50/50 tests pass).
- **Docs:** Initial `README.md` and `PRIVACY_POLICY.md`.

### Changed / Hardened
- **S6:** Enforced 6–12 digit PINs and OWASP 600,000 PBKDF2-HMAC-SHA256 iterations (up from 210,000).
- **S8:** Backup KDF minimum 600,000 iterations and 12+ character passphrase.
- **S9:** 60-second external picker background auto-lock timeout and `ClipDescription.EXTRA_IS_SENSITIVE` on copied Recovery Key.
- **U1–U7:** Single-salt fast calculator eval, quiet lockout mode, real `RAD`/`DEG` toggle, long-press `=` recovery trigger, import retry/notification, leftover-originals warning dialog, disguise limits note, interactive drag-pattern setup, and landscape calculator layout.

### Breaking Changes
- `.pvault` format upgraded to **v2**; v1 backup files are rejected by the v2 reader.
- Vault PINs now require **6–12 digits** and no standalone vault PIN hash is stored.

---

## [1.0.1] — 2026-12-23
**Commit:** `786a39d` (merged via PR #2 `16003e8`) — *Audit Fixes*

### Added
- `CallLockBiometricActivity` translucent trampoline for biometric unlock on incoming calls.
- `MediaImportWorker` for crash-safe background SAF imports via WorkManager.
- `EncryptedBackupManagerTest` and expanded `VaultShieldScreenshotTest`.

### Fixed
- Security, feature, lint, and UI audit findings across `MainActivity`, `AppLockOverlayActivity`, `CallLockOverlayManager`, `EncryptedBackupManager`, `EncryptedPrefsStore`, `VaultPermissionChecker`, `KeyHierarchyManager`, `CalculatorGateScreen`, `SettingsScreen`, `VaultScreen`, `EncryptedMediaDataSource`, and `themes.xml`.
- Moved adaptive launcher/disguise mipmaps from `mipmap-anydpi-v26` to `mipmap-anydpi`.

---

## [1.0.0] (`versionCode = 1`) — 2026-12-23
**Commit:** `b62a88f` (merged via PR #1 `10ebe83`) — *Initial VaultShield App & CI Setup*

### Added
- Complete initial VaultShield Android application (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 29`, Kotlin `2.1.21`, Jetpack Compose + Material 3, Room + SQLCipher, Tink, DataStore, Media3, Coil 3, WorkManager, CameraX).
- `.github/workflows/android-ci.yml` CI workflow and `.agents/environment.json`.
- Initial Room schema `1.json`, ProGuard/R8 rules, `backup_rules.xml`, `data_extraction_rules.xml`.
- Initial unit, Robolectric, and Roborazzi screenshot tests.

---

## [0.0.0] — 2026-12-22
**Commit:** `69a1032`

### Added
- Uploaded original technical & product blueprint: `Application Bio Data — VaultShield.pdf`.
