# Task Tracker — VaultShield

> Authoritative task backlog. Update immediately as tasks start, complete, or get blocked.
> Allowed statuses: `NOT STARTED`, `IN PROGRESS`, `PARTIALLY COMPLETED`, `COMPLETED`, `BLOCKED`, `NEEDS TESTING`, `VERIFIED`.

## Phase 7 — Documentation, Audit Remediation, QA & Release Readiness

| Task ID | Description | Priority | Dependencies | Phase | Status | Completed Date |
| --- | --- | --- | --- | --- | --- | --- |
| `TASK-001` | Audit entire repository and establish permanent 15-file documentation system in GitHub. | P0 | None | Phase 7 | `COMPLETED` | 2026-12-23 |
| `TASK-015` | Fix critical SQLCipher `SQLiteNotADatabaseException` (code 26): dual-AAD `v2→v1` prefs decryption, seamless `v1.0.x` DB key migration, eager verified open (`openAndVerifyEncrypted`), `DatabaseErrorRecoveryScreen`, safe sidecar archival, passphrase zeroize-on-close, double-tap unlock guard, and 12 new tests. | P0 | `TASK-001` | Phase 7 | `NEEDS TESTING` | — *(code & 68/68 JVM/Robolectric tests pass; physical-device SQLCipher runtime test pending)* |
| `TASK-016` | Implement Shizuku-based real app hiding inside Calculator Vault (`v1.2.0`, `versionCode = 4`): `dev.rikka.shizuku:13.1.5`, AIDL `UserService`, `AppHideDecisionEngine`, Room `v2` `MIGRATION_1_2` (`hidden_apps`), Real-vault-only `HideAppsScreen`, auto-rehide on leave/screen-off/lock, emergency ADB recovery, zero `INTERNET`/`QUERY_ALL_PACKAGES`. | P1 | `TASK-015` | Phase 7 | `NEEDS TESTING` | — *(code, 68/68 tests, lint 0 errors, signed APK/AAB pass; live Shizuku device test pending)* |
| `TASK-017` | Simplify real app hiding setup (`v1.3.0`, `versionCode = 5`): pure-Kotlin `AppHideSetupAdvisor`, 3-step visual setup wizard with 1-tap Install Shizuku / Developer Options / About Phone / Allow shortcuts, post-reboot quick restart card (`shizukuSetupCompletedOnce`), Android 15+ Private Space shortcut, 1-tap Unhide All dialog. | P1 | `TASK-016` | Phase 7 | `NEEDS TESTING` | — *(code, 74/74 tests, lint 0 errors, signed APK/AAB pass; live Shizuku/OEM settings jump test pending)* |
| `TASK-002` | Remove unused legacy `appLockPinHash`, `appLockPinSalt`, `appLockPinIterations` fields from `EncryptedPrefsStore.kt` (keeping `ignoreUnknownKeys = true` for backward compatibility). | P2 | `TASK-001` | Phase 7 | `NOT STARTED` | — |
| `TASK-003` | Wire `IntruderCameraCapture` on 3rd failed PIN attempt in `CallLockOverlayManager.kt` and replace ad-hoc `CoroutineScope(Dispatchers.Main)` with a lifecycle-managed scope cancelled on `dismissOverlay()`. | P1 | `TASK-001` | Phase 7 | `NOT STARTED` | — |
| `TASK-004` | Add Robolectric test covering `EncryptedPrefsStore.recoverFromShadowOrThrow()` after real `vault_prefs.pb` corruption/deletion to verify `DataStore` recovers cleanly (or recreate `DataStore` safely if cached failure persists). | P1 | `TASK-001` | Phase 7 | `NOT STARTED` | — |
| `TASK-005` | Run expired Recycle Bin (>30 days) cleanup on vault unlock in `MainActivity.kt` / `VaultShieldApplication.kt` so items expire even if WorkManager never fires while unlocked. | P2 | `TASK-001` | Phase 7 | `NOT STARTED` | — |
| `TASK-006` | Harden `.pvault` v2 backup: zeroize `verifyBackup()` read buffer in `finally`, decide & implement thumbnail backup (`thumbFileName`) or regeneration, add dedup strategy for notes/folders on repeat restore, and surface warnings if any DB items lack blobs on export. | P1 | `TASK-001` | Phase 7 | `NOT STARTED` | — |
| `TASK-007` | Commit Roborazzi baseline golden PNGs (including landscape Calculator Gate) and change CI step from `recordRoborazziDebug` to `verifyRoborazziDebug`. | P2 | `TASK-001` | Phase 7 | `NOT STARTED` | — |
| `TASK-008` | Add optional Pattern unlock fallback to `CallLockOverlayManager.kt` when user configures Pattern lock (or document intentional PIN+Biometric-only scope). | P3 | `TASK-003` | Phase 7 | `NOT STARTED` | — |
| `TASK-009` | Refactor `MainActivity.kt` (1,361 LOC) by extracting crypto key-wrapping, recovery rotation, queue flushing, and backup/restore orchestration into a dedicated `VaultViewModel` / Repository layer. | P2 | `TASK-002`, `TASK-005` | Phase 7 | `NOT STARTED` | — |
| `TASK-010` | Clean up newly written `blobFile` and `thumbFileName` immediately inside `MediaImportManager.importUri()` if `itemDao.insert(entity)` throws, rather than waiting for the 10-minute orphan sweep. | P2 | `TASK-001` | Phase 7 | `NOT STARTED` | — |
| `TASK-011` | Configure GitHub Secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) and verify CI builds signed `app-release.apk` and `app-release.aab` with R8 enabled. | P1 | External (repo owner) | Phase 7 | `VERIFIED` | 2026-12-23 *(CI run `51277158938`)* |
| `TASK-012` | Execute mandatory physical-device QA matrix (Pixel + OEM device) documented in [TESTING_DOCUMENTATION.md](TESTING_DOCUMENTATION.md) — StrongBox, biometric invalidation, Call Lock over OEM dialers, `<500 ms` App Lock, 100 MB video scrub, PDF viewer, `adb shell` zero-plaintext audit, multi-GB backup memory, R8 runtime reflection, reboot recovery, TalkBack. | P1 | `TASK-003`, `TASK-004`, `TASK-006`, `TASK-011` | Phase 7 | `NOT STARTED` | — |
| `TASK-013` | Record Play Console FGS `specialUse` demo video, finalize transparent Play Store listing & icon assets, and pass Play Console closed testing track. | P2 | `TASK-011`, `TASK-012` | Phase 7 | `BLOCKED` | — |

## Phase 8 — V2 Post-Launch

| Task ID | Description | Priority | Dependencies | Phase | Status | Completed Date |
| --- | --- | --- | --- | --- | --- | --- |
| `TASK-014` | Design and implement Per-Contact Call Lock using `CallScreeningService` + Contact Picker (maintaining zero `READ_CALL_LOG` / `READ_CONTACTS`). | P3 | `TASK-013` | Phase 8 | `NOT STARTED` | — |

## Completed Historical Milestones

| Task ID | Description | Phase | Status | Completed Date | Commit / PR |
| --- | --- | --- | --- | --- | --- |
| `HIST-001` | Upload original `Application Bio Data — VaultShield.pdf` blueprint | Pre-Phase 1 | `COMPLETED` | 2026-12-22 | `69a1032` |
| `HIST-002` | Build VaultShield v1.0.0 Android app, CI workflow & `.agents/environment.json` | Phases 1–5 | `COMPLETED` | 2026-12-23 | `b62a88f` (PR #1 `10ebe83`) |
| `HIST-003` | Fix v1.0.1 audit findings (Call Lock biometric trampoline, `MediaImportWorker`, tests, adaptive icons) | Phases 1–5 | `COMPLETED` | 2026-12-23 | `786a39d` (PR #2 `16003e8`) |
| `HIST-004` | VaultShield v1.1.0 security, reliability & UX hardening (S1–S9, F1–F4, U1–U7) | Phase 6 | `VERIFIED` (CI) | 2026-12-23 | `12b0d55` (PR #3 `64c561d`) |
