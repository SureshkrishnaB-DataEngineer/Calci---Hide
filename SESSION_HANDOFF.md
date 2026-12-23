# Session Handoff — VaultShield (`Calci---Hide`)

> **Read [AGENTS.md](AGENTS.md) and this file first on every session resume.** Update after every meaningful milestone.

## Last Updated
- **Date:** 2026-12-23
- **Branch:** `feat/shizuku-app-hiding` (merged `origin/main` @ `2ebedc7` → PR #4)
- **App Version:** `1.2.0` (`versionCode = 4`)
- **Latest Verified Local Suite:** **68/68 tests passing** (0 failures, 0 errors, 0 skipped), `lintDebug` **0 errors** (92 warnings), `lintVitalRelease` passed, `apksigner verify` & `jarsigner -verify` passed.
  - `VaultShield-v1.2.0-release.apk` (18 MB): `5eccdad53020c4fd8d76830ff3595172c73412eeb64057dff693c41acfaa3af4`
  - `VaultShield-v1.2.0-release.aab` (14 MB): `e3a3c17012552f9c0a200b46264a0aa55bffcdc85ec00b62a58459568f54c736`
  - Signing cert SHA-256: `b195ea17adbfa3f757776e9059c4fbd72460476bca21ff4ce343db5653e341e1`
- **Prior Docs / SQLCipher Fix:** `9cda3f4` (15-file docs), `1f12393` (`TASK-015` SQLCipher code-26 fix), `2ebedc7` (`TASK-011` CI run `51277158938` green).

## 0. Completed in v1.2.0 (`TASK-016` — Shizuku Real App Hiding)
- Implemented `dev.rikka.shizuku:api/provider:13.1.5`, `IAppHideService.aidl`, `ShizukuAppHideUserService`, `ShizukuAppHideManager`, pure-Kotlin `AppHideDecisionEngine`, and Real-vault-only `HideAppsScreen`.
- Upgraded Room `VaultDatabase` to **`version = 2`** with lossless `MIGRATION_1_2` (`hidden_apps`), registered inside `openAndVerifyEncrypted()`.
- Wired auto-rehide on app-leave (5 s launch grace), `ACTION_SCREEN_OFF`, and **Lock Vault**; kept Decoy mode strictly isolated (`Vault` + `Settings` only).
- Zero restricted permissions added (only `moe.shizuku.manager.permission.API_V23` from Shizuku provider).
- Physical-device verification of live Shizuku Wireless Debugging pairing/IPC remains `NEEDS TESTING`.

## 1. What Was Completed in This Session
1. **Permanent documentation suite (`9cda3f4`):** Audited repo and established 15-file GitHub-centric docs.
2. **Critical SQLCipher Initialization Fix (`TASK-015`):**
   - Diagnosed `net.zetetic.database.sqlcipher.SQLiteNotADatabaseException: file is not a database (code 26)` on `SELECT COUNT(*) FROM sqlite_schema;`:
     - **Primary root cause:** `v1.1.0` changed `PREFS_AAD` from `"vaultshield_prefs_v1"` to `"vaultshield_prefs_v2"` with no fallback and removed `wrappedRealDbKeyBase64` / `wrappedDecoyDbKeyBase64`. Upgrading from `v1.0.x` triggered `CorruptedPrefsRecoveryScreen` with no shadow keys; resetting deleted `vault_prefs.pb` while leaving `vault_real.db`/`vault_decoy.db` on disk, so re-setup generated a mismatched random 32-byte key.
     - **Secondary causes:** Decoy PIN rotation deleted only `vault_decoy.db` without `-wal`/`-shm`/`-journal` sidecars; `VaultDatabase.openEncrypted()` opened Room lazily with no controlled error handling or passphrase/header guards and didn't zeroize `passphraseCopy` on close; `MainActivity.onEqualsCandidatePin` had no concurrency guard against double-taps.
   - Implemented **non-destructive permanent fix** (never deletes or overwrites user DBs without verified backup & confirmation).
   - Verified with **62/62 passing automated tests** (12 new tests added), `lintDebug`, Roborazzi screenshot capture (visually inspected `databaseErrorRecovery_screenshot.png`), and `assembleDebug`.

## 2. Files Created
- `app/src/main/java/io/github/sureshkrishnab/vaultshield/data/local/VaultDatabaseDiagnostics.kt`
- `app/src/main/java/io/github/sureshkrishnab/vaultshield/ui/settings/DatabaseErrorRecoveryScreen.kt`
- `app/src/test/java/io/github/sureshkrishnab/vaultshield/data/local/VaultDatabaseDiagnosticsTest.kt`
- `app/src/test/java/io/github/sureshkrishnab/vaultshield/data/local/PrefsMigrationAndRecoveryTest.kt`

## 3. Files Modified
- `app/src/main/java/io/github/sureshkrishnab/vaultshield/data/local/VaultDatabase.kt`
- `app/src/main/java/io/github/sureshkrishnab/vaultshield/data/local/EncryptedPrefsStore.kt`
- `app/src/main/java/io/github/sureshkrishnab/vaultshield/security/KeyHierarchyManager.kt`
- `app/src/main/java/io/github/sureshkrishnab/vaultshield/security/VaultKeyEnvelope.kt`
- `app/src/main/java/io/github/sureshkrishnab/vaultshield/VaultShieldApplication.kt`
- `app/src/main/java/io/github/sureshkrishnab/vaultshield/MainActivity.kt`
- `app/src/test/java/io/github/sureshkrishnab/vaultshield/data/local/VaultDatabaseRobolectricTest.kt`
- `app/src/test/java/io/github/sureshkrishnab/vaultshield/ui/VaultShieldScreenshotTest.kt`
- Docs updated: `CHANGELOG.md`, `DEVELOPMENT_STATUS.md`, `TASK_TRACKER.md`, `DECISION_LOG.md`, `DATABASE_SCHEMA.md`, `TESTING_DOCUMENTATION.md`, `TECHNICAL_ARCHITECTURE.md`, `README.md`, `SESSION_HANDOFF.md`.

## 4. Tests Executed & Results
- `gradle testDebugUnitTest lintDebug recordRoborazziDebug assembleDebug --stacktrace` → **BUILD SUCCESSFUL in 3m 25s**
  - **62 tests, 0 failures, 0 skipped** across all 11 test classes.
  - `lintDebug` → 0 errors.
  - `databaseErrorRecovery_screenshot.png` visually inspected (clean Material 3 *Calm Focus* layout).
  - `app-debug.apk` built cleanly.
- **Limitation:** Real Android native `libsqlcipher.so` execution cannot run inside JVM Robolectric tests, so physical-device verification of `TASK-015` (existing encrypted DB open, `v1.0.x → v1.1.0` upgrade, persistence across app/device restart) remains `NEEDS TESTING`.

## 5. Current Development Phase & Active Task
- **Phase 7** — *Audit Remediation, QA Matrix & Play Store Release Readiness* (`IN PROGRESS`).
- **`TASK-001`:** `COMPLETED` (`9cda3f4`).
- **`TASK-015` (SQLCipher code-26 fix):** `NEEDS TESTING` on physical Android device (automated suite 62/62 green; commit/push pending right after this update).

## 6. Remaining Work (Prioritized)
See [TASK_TRACKER.md](TASK_TRACKER.md):
1. **`TASK-015` (P0, `NEEDS TESTING`):** Validate SQLCipher open, `v1.0.x` upgrade recovery, persistence across app/device restart, and `DatabaseErrorRecoveryScreen` on a physical Android device or emulator.
2. **`TASK-003` (P1):** Add `IntruderCameraCapture` & lifecycle-managed coroutine scope to `CallLockOverlayManager.kt`.
3. **`TASK-004` (P1):** Add Robolectric test verifying `EncryptedPrefsStore.recoverFromShadowOrThrow()`.
4. **`TASK-006` (P1):** Harden `.pvault` v2 backup (zeroize `verifyBackup` buffer, thumbnail backup, note/folder dedup, warn on missing blobs).
5. **`TASK-002` / `TASK-005` / `TASK-007` / `TASK-009` / `TASK-010` (P2):** Dead fields cleanup, unlock-time trash purge, Roborazzi baseline verification in CI, `MainActivity` refactor, immediate import orphan cleanup.
6. **`TASK-012` / `TASK-013`:** Physical-device QA matrix (incl. R8 release APK runtime check) and Play Console submission (`TASK-011` completed in run `51277158938`).

## 7. Known Problems / Notes
- Legacy `v1.0.x` migration preserves the exact **SQLCipher DB passphrase** (all notes, folders, item metadata, locked apps, and intruder logs stay intact). Legacy `v1.0.x` media blobs stored in `filesDir/vault_blobs/` under `vaultshield_streaming_keyset` are left untouched on disk and are **not** automatically re-encrypted into `vault_blobs_real/` during DB key migration.
- Two pre-existing Kotlin compiler warnings remain in untouched files (`VaultPermissionChecker.kt:61` `unsafeCheckOpNoThrow` deprecation, `VaultScreen.kt:269` `DriveFileMove` deprecation).
- If a user on `v1.1.0` already reset prefs and lost `vault_prefs.pb.corrupt_*` before this fix, the original random 32-byte key cannot be recovered mathematically — `DatabaseErrorRecoveryScreen` protects the existing file and lets them back it up to `recovery_backups/` safely before deciding to start fresh.

## 8. Next Recommended Action
Install the updated debug build on the affected Android device (or emulator) to test **`TASK-015`** against the existing database (do **NOT** clear app data or uninstall!). Then proceed to **`TASK-003`** and **`TASK-004`**.
