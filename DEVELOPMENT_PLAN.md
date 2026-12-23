# Development Plan — VaultShield

> Phased roadmap combining completed MVP/hardening phases (reconstructed accurately from Git history & blueprint) and upcoming phases. Live statuses are tracked in [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md); granular items in [TASK_TRACKER.md](TASK_TRACKER.md).

---

## Phase 1 — Core Foundation, Dual Vault & Disguise (`v1.0.0`)
- **Objective:** Establish Android project (`targetSdk = 36`, R8, `FLAG_SECURE`), Room + SQLCipher dual DBs, Tink + DataStore, `PinHasher`, `CalculatorEngine`, and `<activity-alias>` launcher icon switcher.
- **Features Included:** `REQ-01`, `REQ-02`, `REQ-03`, `REQ-04`, `REQ-05`.
- **Dependencies:** JDK 17, Android SDK 36, Gradle `8.11.1`.
- **Expected Results:** Functional scientific calculator gate unlocking isolated Real/Decoy SQLCipher DBs; backup exclusion rules blocking cloud/ADB extraction.
- **Testing Requirements:** Unit tests for `PinHasher` and `CalculatorEngine`; Robolectric SQLCipher isolation test.
- **Completion Criteria:** 100% unit tests passing on crypto/calculator; backup exclusion rules present in manifest/XML.
- **Status:** `VERIFIED` (merged in PR #1 `b62a88f` and hardened in PR #3 `12b0d55`).

## Phase 2 — Encrypted Media Vault, Zero-Leak Viewers & Notes (`v1.0.0` / `v1.0.1`)
- **Objective:** Zero-permission Photo Picker/SAF import, Tink `StreamingAead` blob storage, RAM-only Coil 3 image viewer, Media3 `SeekableByteChannel` video player, Secret Notes, custom folders, and 30-day Recycle Bin.
- **Features Included:** `REQ-06`, `REQ-07`, `REQ-08`.
- **Dependencies:** Phase 1 crypto/DB.
- **Expected Results:** Encrypt/view/unhide media and docs with zero plaintext temp files; crash-safe `WorkManager` import worker.
- **Testing Requirements:** DB lifecycle test; physical-device 100 MB video scrubbing + `adb shell` cache audit.
- **Completion Criteria:** Automated tests pass AND physical device shows zero plaintext leaks.
- **Status:** `NEEDS TESTING` (implemented; physical-device verification and unlock-time trash purge remain).

## Phase 3 — Real-Time App Locker & Biometric Security (`v1.0.0` / `v1.0.1`)
- **Objective:** Foreground app polling service paused on `ACTION_SCREEN_OFF`, `LruCache` icons, `AppLockOverlayActivity` (PIN/Pattern/Biometric), re-lock policies, and boot recovery.
- **Features Included:** `REQ-09`, `REQ-10`, `REQ-15`.
- **Dependencies:** `PACKAGE_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`.
- **Expected Results:** Fast interception of locked apps; Back routes to Home; 0% polling when screen is OFF.
- **Testing Requirements:** `AppLockDecisionEngineTest`; physical-device latency `<500 ms` across 2+ OEMs & reboot test.
- **Completion Criteria:** Automated tests pass + physical OEM tests pass.
- **Status:** `NEEDS TESTING` (automated tests green; hardware tests pending).

## Phase 4 — Incoming Call Locker & Live Preview (`v1.0.0` / `v1.0.1`)
- **Objective:** `READ_PHONE_STATE` receiver triggering full-screen `TYPE_APPLICATION_OVERLAY` hiding caller ID on `RINGING`, auto-dismissing on `OFFHOOK`/`IDLE`, plus Live Preview simulator and `CallLockBiometricActivity` trampoline.
- **Features Included:** `REQ-11`.
- **Dependencies:** `READ_PHONE_STATE`, `SYSTEM_ALERT_WINDOW`, Phase 3 biometric helper.
- **Expected Results:** Reliable incoming call lock without stuck overlays or emergency-call interference.
- **Testing Requirements:** `CallLockDecisionEngineTest`; real incoming calls (locked, unlocked, missed, answered).
- **Completion Criteria:** Automated tests pass + gaps fixed + real-call QA passed.
- **Status:** `PARTIALLY COMPLETED` (missing Call Lock intruder capture, Pattern option, tracked coroutine scope, and real-call QA).

## Phase 5 — Intruder Selfie, `.pvault` Backup & CI Pipeline (`v1.0.0` / `v1.0.1`)
- **Objective:** Optional CameraX intruder selfie, `.pvault` SAF backup/restore, Roborazzi screenshots, Android Lint, and GitHub Actions CI.
- **Features Included:** `REQ-12`, `REQ-13`, `REQ-16`.
- **Dependencies:** CameraX, `kotlinx-serialization-json`, GitHub Actions.
- **Expected Results:** Encrypted intruder capture, working backup/restore, zero lint errors, CI builds debug & (when secrets exist) signed release APK/AAB.
- **Testing Requirements:** `EncryptedBackupManagerTest`, `VaultShieldScreenshotTest`, `lintDebug`, signed release build check.
- **Completion Criteria:** 0 lint errors, all tests green, Roborazzi verification gating enabled, signed release built.
- **Status:** `PARTIALLY COMPLETED` (debug CI green; signing secrets, Roborazzi baseline verification, and backup gaps remain).

## Phase 6 — Security, Reliability & UX Hardening (`v1.1.0`)
- **Objective:** Implement S1–S9, F1–F4, and U1–U7 hardening items: two-factor `VaultKeyEnvelope`, Tink ECIES hybrid sealing, `.pvault` v2 streaming, Real/Decoy blob/key isolation, atomic restore tx with rollback, `CorruptedPrefsRecoveryScreen` + shadow keys, 6–12 digit PINs & 600k PBKDF2, monotonic `LockoutClock`, biometric enrollment invalidation, `EncryptedPdfViewer`, multi-select, single-salt fast eval, `RAD`/`DEG`, drag pattern, landscape layout, `README.md`, and `PRIVACY_POLICY.md`.
- **Features Included:** Hardens `REQ-01` through `REQ-15`.
- **Dependencies:** Phases 1–5.
- **Expected Results:** Clean PR merged with 50/50 tests passing and 0 lint errors.
- **Testing Requirements:** `VaultKeyEnvelopeTest`, `LockoutClockTest`, expanded `EncryptedBackupManagerTest` & `VaultShieldScreenshotTest`.
- **Completion Criteria:** CI green on `main` (Run `51253374164`).
- **Status:** `VERIFIED` (merged via PR #3 `64c561d`; hardware validations tracked in Phase 7).

## Phase 7 — Audit Remediation, QA Matrix & Play Store Release Readiness
- **Objective:** Establish permanent GitHub-centric documentation, resolve remaining code-audit findings, enable Roborazzi regression verification, refactor `MainActivity.kt` into ViewModel/Repository layers, run the physical-device QA matrix, configure release signing secrets, and prepare Play Store submission assets.
- **Tasks Required:**
  1. Establish 15-file permanent documentation suite (`TASK-001`).
  2. Clean up unused legacy `appLockPin*` prefs fields (`TASK-002`).
  3. Add Intruder Selfie capture & lifecycle-tracked coroutine scope to `CallLockOverlayManager` (`TASK-003`).
  4. Add Robolectric test validating `EncryptedPrefsStore.recoverFromShadowOrThrow()` recovery path (`TASK-004`).
  5. Trigger expired-trash purge upon vault unlock (`TASK-005`).
  6. Harden `.pvault` v2 backup: zeroize `verifyBackup` buffer, address thumbnail/dedup behavior, handle missing blobs explicitly (`TASK-006`).
  7. Commit Roborazzi baseline screenshots and switch CI from `recordRoborazziDebug` to `verifyRoborazziDebug` (`TASK-007`).
  8. Add optional Pattern unlock support to `CallLockOverlayManager` (`TASK-008`).
  9. Extract crypto/backup/vault orchestration from `MainActivity.kt` into a `VaultViewModel` / Repository layer (`TASK-009`).
  10. Delete orphaned temp blob in `MediaImportManager.importUri` immediately on DB insert failure (`TASK-010`).
  11. Configure release signing GitHub Secrets and verify signed release APK/AAB (`TASK-011`).
  12. Execute full physical-device QA matrix (Pixel + OEM device) (`TASK-012`).
  13. Record Play Console FGS `specialUse` demo video, complete transparent store listing, and launch closed testing (`TASK-013`).
  14. Implement Shizuku-based real app hiding inside Calculator Vault (`TASK-016`, `v1.2.0`, Room v2 `MIGRATION_1_2`).
- **Dependencies:** Phase 6 merged.
- **Completion Criteria:** All high/medium audit tasks closed & tested, CI signed release passes, physical QA matrix signed off, Play Console closed track approved.
- **Status:** `IN PROGRESS` (`TASK-001`, `TASK-011` done; `TASK-015` SQLCipher fix & `TASK-016` Shizuku app hiding implemented & passing 68/68 JVM/Robolectric tests, pending physical-device QA).

## Phase 8 — V2 Post-Launch Features (`v2.0.0`)
- **Objective:** Implement Per-Contact Call Lock using Android `CallScreeningService` + Contact Picker while preserving zero `READ_CALL_LOG` / `READ_CONTACTS` permissions.
- **Features Included:** `REQ-17`.
- **Dependencies:** Phase 7 public release.
- **Completion Criteria:** Unit & physical-device tests verifying selective contact call locking with zero restricted permissions.
- **Status:** `NOT STARTED`.
