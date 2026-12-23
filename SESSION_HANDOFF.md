# Session Handoff — VaultShield (`Calci---Hide`)

> **Read [AGENTS.md](AGENTS.md) and this file first on every session resume.** Update after every meaningful milestone.

## Last Updated
- **Date:** 2026-12-23
- **Branch:** `main` (tracking `origin/main`)
- **App Version:** `1.1.0` (`versionCode = 3`)
- **Code Commit Base (pre-docs):** `64c561d596586cf4a71d6f308316b21856519d1e` (PR #3 merge)
- **Latest CI Verification:** GitHub Actions `Android CI` run `51253374164` — **SUCCESS** (50 unit/Robolectric/Roborazzi tests, Lint, Debug APK; release build skipped due to missing signing secrets).

## 1. What Was Completed in This Session
- Performed a full code, config, schema, manifest, Git history, and CI audit of the existing `Calci---Hide` (VaultShield) repository.
- Read the original blueprint PDF (`Application Bio Data — VaultShield.pdf`), existing `README.md`, `PRIVACY_POLICY.md`, Gradle configs, `AndroidManifest.xml`, Room schema `1.json`, `proguard-rules.pro`, `.github/workflows/android-ci.yml`, `.agents/environment.json`, and core Kotlin packages (`security/`, `data/local/`, `data/backup/`, `vault/`, `applock/`, `calllock/`, `disguise/`, `permissions/`, `MainActivity.kt`, and UI screen outlines).
- Verified latest GitHub Actions run `51253374164` logs and artifacts (`vaultshield-screenshots`, `vaultshield-debug-apk`; confirmed `SKIP_RELEASE: true`).
- Created the complete 15-file permanent GitHub-centric documentation suite (and updated `README.md`).

## 2. Files Created
- `AGENTS.md`
- `SESSION_HANDOFF.md`
- `PROJECT_CONTEXT.md`
- `REQUIREMENTS.md`
- `DEVELOPMENT_STATUS.md`
- `DEVELOPMENT_PLAN.md`
- `TASK_TRACKER.md`
- `TECHNICAL_ARCHITECTURE.md`
- `DATABASE_SCHEMA.md`
- `API_DOCUMENTATION.md`
- `DECISION_LOG.md`
- `CHANGELOG.md`
- `TESTING_DOCUMENTATION.md`
- `DEPLOYMENT_GUIDE.md`

## 3. Files Modified
- `README.md` (added installation, environment setup, build/test/deploy instructions, and full documentation index).

## 4. Features Implemented
- None (documentation-first audit session; no application source code was modified, per master instruction).

## 5. Bugs Fixed
- None in this session. Verified code audit findings were logged as tracked tasks (`TASK-002` through `TASK-010`) rather than modified prematurely.

## 6. Tests Executed & Results
- **Local Gradle run:** Not executed this session (documentation-only changes).
- **Verified GitHub Actions CI (`51253374164` on `64c561d`):**
  - `gradle testDebugUnitTest lintDebug recordRoborazziDebug --stacktrace` → **BUILD SUCCESSFUL** (1m 38s)
  - `gradle assembleDebug --stacktrace` → **BUILD SUCCESSFUL** (16s)
  - Signed release APK/AAB → **SKIPPED** (`SKIP_RELEASE: true`: signing secrets not configured).

## 7. Current Development Phase
- **Phase 7** — *Audit Remediation, QA Matrix & Play Store Release Readiness* (`IN PROGRESS`).

## 8. Exact Task Being Worked On
- **`TASK-001`** — Repository audit & permanent 15-file documentation suite (`COMPLETED`, committed in `docs(project): audit repository and establish permanent documentation system` — verify hash via `git log -n 1`).

## 9. Remaining Work (Prioritized)
See [TASK_TRACKER.md](TASK_TRACKER.md) for full details:
1. **`TASK-003` (P1):** Add `IntruderCameraCapture` on 3rd failed PIN attempt & lifecycle-managed coroutine scope to `CallLockOverlayManager.kt`.
2. **`TASK-004` (P1):** Add Robolectric test validating `EncryptedPrefsStore.recoverFromShadowOrThrow()` after deleting/corrupting `vault_prefs.pb`.
3. **`TASK-006` (P1):** Harden `.pvault` v2 backup (zeroize `verifyBackup()` buffer, thumbnail handling, note/folder dedup on restore, warn on missing blobs during export).
4. **`TASK-002` (P2):** Remove unused legacy `appLockPinHash` / `appLockPinSalt` / `appLockPinIterations` fields from `EncryptedPrefsStore.kt`.
5. **`TASK-005` (P2):** Trigger expired-trash (>30 days) purge on vault unlock.
6. **`TASK-010` (P2):** Delete newly created blob/thumb immediately if `MediaImportManager.importUri()` fails on DB insert.
7. **`TASK-007` (P2):** Commit Roborazzi golden baseline PNGs (incl. landscape Calculator Gate) and switch CI to `verifyRoborazziDebug`.
8. **`TASK-009` (P2):** Extract crypto/backup/queue orchestration out of `MainActivity.kt` (1,361 LOC) into a `ViewModel` / Repository layer.
9. **`TASK-008` (P3):** Optional Pattern unlock support on `CallLockOverlayManager`.
10. **`TASK-011` (P1, BLOCKED):** Configure release signing GitHub Secrets and verify signed APK/AAB.
11. **`TASK-012` (P1):** Execute mandatory physical-device QA matrix ([TESTING_DOCUMENTATION.md](TESTING_DOCUMENTATION.md)).
12. **`TASK-013` (P2, BLOCKED):** Play Console FGS `specialUse` demo video, store listing & closed testing.
13. **`TASK-014` (P3, Phase 8 V2):** Per-Contact Call Lock via `CallScreeningService` + Contact Picker.

## 10. Known Problems / Audit Findings
1. Release signing secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) are missing in GitHub Secrets.
2. Zero physical-device testing has been performed yet.
3. `CallLockOverlayManager.kt` skips intruder selfie capture on wrong PIN, lacks Pattern unlock, and creates untracked `CoroutineScope(Dispatchers.Main)`.
4. `EncryptedPrefsStore.recoverFromShadowOrThrow()` deletes `vault_prefs.pb` and calls `dataStore.updateData(...)` on the same `DataStore` instance — needs explicit verification that DataStore recovers cleanly.
5. `EncryptedBackupManager` omits `thumbFileName`, lacks note/folder dedup on repeated restores, skips missing blobs silently on export, and does not zeroize the `verifyBackup()` read buffer.
6. `TrashPurgeWorker` exits early when vault is locked; expired items are not purged on vault unlock.
7. `EncryptedPrefsStore.kt` still carries unused legacy `appLockPin*` fields.
8. CI runs `recordRoborazziDebug` instead of `verifyRoborazziDebug` (no committed golden baselines).
9. `MainActivity.kt` (1,361 LOC) acts as a monolithic orchestrator, and `flushPendingRealQueues()` clears queues globally after flushing (minor concurrency window with background workers).
10. `VaultShield_Review.pdf` is referenced in commit `12b0d55` message but is not committed in the repository.

## 11. Next Recommended Action
Start a focused branch (e.g., `fix/phase7-audit-remediation`) and begin with **`TASK-003`** (`CallLockOverlayManager` intruder selfie + managed coroutine scope) and **`TASK-004`** (`EncryptedPrefsStore.recoverFromShadowOrThrow()` Robolectric test), then verify with `gradle testDebugUnitTest lintDebug recordRoborazziDebug assembleDebug`.

## 12. Important Instructions for the Next AI Agent
- Do **not** touch `security/` architecture or add network/restricted permissions.
- Always follow the startup protocol in [AGENTS.md](AGENTS.md).
- This repo has **no `gradlew`**; invoke `gradle` (`8.11.1`) directly (check `.agents/environment.json` if missing).
- Commit and push docs alongside code changes; never claim push/CI success without verifying exit status.
