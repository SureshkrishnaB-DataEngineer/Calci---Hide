# Development Status — VaultShield

> Live dashboard of implementation and verification status as of **December 23, 2026** (`v1.3.0`, `versionCode = 5`, branch `feat/easy-app-hide-setup` → PR #5).
> Allowed statuses: `NOT STARTED`, `IN PROGRESS`, `PARTIALLY COMPLETED`, `COMPLETED`, `BLOCKED`, `NEEDS TESTING`, `VERIFIED`.

## Overall Summary

| Metric | Value |
| --- | --- |
| Current Branch | `feat/easy-app-hide-setup` (branched from `main` @ `9244308` → PR #5) |
| Previous `main` Commit | `9244308` (PR #4 — `v1.2.0` Shizuku real app hiding + `TASK-015` SQLCipher fix) |
| App Version | `1.3.0` (`versionCode = 5`) |
| Automated Tests | 13 test files / **74 `@Test` cases** (0 failures, 0 errors, 0 skipped) |
| Lint | `lintDebug` **0 errors** (94 warnings); `lintVitalRelease` passed |
| Signed Release APK / AAB | **Built & Verified** (`release-artifacts/v1.3.0`: APK `18 MB` `42813db8…`, AAB `14 MB` `3daa1ea8…`, `apksigner` & `jarsigner` verified) |
| Physical Device QA | `NOT STARTED` (required for live Shizuku Wireless Debugging IPC & SQLCipher existing-DB upgrade) |

## Phase Status Overview

| Phase | Scope | Status | Notes |
| --- | --- | --- | --- |
| Phase 1 | Foundation, Crypto, Calculator Gate, Dual Vault, Disguise | `VERIFIED` | Unit/Robolectric/CI green; StrongBox & launcher alias UX still need physical check. |
| Phase 2 | Encrypted Media Vault, Viewers, Secret Notes, Trash | `NEEDS TESTING` | Code complete; 100 MB video, PDF, `adb shell` leak check & unlock-time trash purge pending. |
| Phase 3 | Real-Time App Locker & Biometric Binding | `NEEDS TESTING` | Decision engine verified; `<500 ms` OEM latency, battery & biometric invalidation tests pending. |
| Phase 4 | Incoming Call Locker & Live Preview | `PARTIALLY COMPLETED` | Decision engine verified; missing Call Lock intruder capture/pattern option & real dialer QA. |
| Phase 5 | Intruder Selfie, `.pvault` Backup, CI & Release | `PARTIALLY COMPLETED` | CI signed release APK/AAB & unit tests green; backup thumbnail/dedup gaps & baseline goldens pending. |
| Phase 6 (`v1.1.0`) | Security, Reliability & UX Hardening (S1–S9, F1–F4, U1–U7) | `VERIFIED` | Merged via PR #3; hardware-dependent checks tracked in Phase 7. |
| Phase 7 | Documentation System, Audit Debt & Physical Device QA | `IN PROGRESS` | Docs & SQLCipher fix pushed; signed release CI verified; physical QA & remaining audit tasks open. |
| Phase 8 (`v2.0.0`) | Post-Launch (Per-Contact Call Lock via `CallScreeningService`) | `NOT STARTED` | Deferred to post-launch. |

## Feature / Module Status

| Module / Area | Status | Evidence / Remaining Work |
| --- | --- | --- |
| Calculator Engine (`DEG`/`RAD`, scientific) | `VERIFIED` | 6/6 tests in `CalculatorEngineTest`; Roborazzi screenshots pass. |
| Key Hierarchy & `VaultKeyEnvelope` (S1) | `VERIFIED` | 3/3 tests in `VaultKeyEnvelopeTest`; 8/8 in `PinHasherTest`; StrongBox hardware test pending. |
| Monotonic `LockoutClock` (S6) | `VERIFIED` | 3/3 tests in `LockoutClockTest`. |
| Room + SQLCipher Real/Decoy Isolation | `NEEDS TESTING` | Code & `TASK-015` recovery fix pass 62/62 JVM/Robolectric tests; real `libsqlcipher.so` device check pending. |
| Launcher Icon Disguise (`AppIconSwitcher`) | `NEEDS TESTING` | Implemented in manifest & switcher; needs OEM launcher verification. |
| Media Import/Export & Locked Queue (`MediaImportWorker`) | `NEEDS TESTING` | Code complete; needs physical E2E locked-import & OEM Photo Picker delete check. |
| Zero-Leak Viewers (Coil 3, Media3, `EncryptedPdfViewer`) | `NEEDS TESTING` | Code complete; needs physical 100 MB video scrubbing, PDF test & `adb shell` leak audit. |
| 30-Day Recycle Bin (`TrashPurgeWorker`) | `PARTIALLY COMPLETED` | Works while unlocked; expired trash is not purged on unlock when worker runs locked. |
| Real-Time App Locker (`AppLockMonitorService`) | `NEEDS TESTING` | 5/5 tests in `AppLockDecisionEngineTest`; physical latency/drain/reboot check pending. |
| Real App Hiding via Shizuku (`TASK-016`, `v1.2.0`) | `NEEDS TESTING` | 4/4 tests in `AppHideDecisionEngineTest`, `HiddenAppDao` test, `hideAppsScreen_screenshot`; live Shizuku Wireless Debugging IPC pending. |
| Biometric `CryptoObject` Invalidation (S7) | `NEEDS TESTING` | Implemented in `BiometricCryptoHelper`; needs physical enrollment-change test. |
| Incoming Call Locker (`CallLockOverlayManager`) | `PARTIALLY COMPLETED` | 4/4 tests in `CallLockDecisionEngineTest`; no intruder selfie on Call Lock, no Pattern, untracked scope, needs real dialer QA. |
| Intruder Selfie (`IntruderCameraCapture`) | `PARTIALLY COMPLETED` | Wired in Calculator Gate & App Lock; missing in Call Lock; camera hardware test pending. |
| `.pvault` v2 Streaming Backup / Verify / Restore | `PARTIALLY COMPLETED` | 7/7 tests in `EncryptedBackupManagerTest`; omits thumbnails, no note/folder dedup, `verifyBackup` buffer not zeroized. |
| Corrupted Prefs Safe Recovery (`EncryptedPrefsStore`) | `NEEDS TESTING` | UI screenshot tested; DataStore recovery after file deletion needs Robolectric test. |
| GitHub Actions Debug CI & Lint | `VERIFIED` | Run `51277158938` succeeded (`testDebugUnitTest`, `lintDebug`, `recordRoborazziDebug`, `assembleDebug`). |
| Roborazzi Regression Gating | `PARTIALLY COMPLETED` | CI runs `recordRoborazziDebug` (not `verifyRoborazziDebug`); no baseline PNGs committed. |
| Signed Release APK / AAB | `VERIFIED` | Run `51277158938` succeeded (`assembleRelease` + `bundleRelease` with R8 enabled). |
| Google Play Store Submission | `BLOCKED` | Requires physical QA matrix (incl. R8 runtime), FGS `specialUse` demo video, and Play Console account. |
| Per-Contact Call Lock (V2) | `NOT STARTED` | Post-launch roadmap item. |

## Verified Blockers & Open Risks

1. **Release Signing Secrets Missing:** CI skips `assembleRelease` and `bundleRelease` until repository secrets are added.
2. **Physical Device Validation Not Performed:** All hardware-dependent claims (StrongBox, biometric re-enrollment, OEM Call Lock, `<500 ms` App Lock, R8 reflection, zero plaintext `adb` check, multi-GB backup memory) remain unverified.
3. **Minor Security/Reliability Audit Findings:** Documented in [TASK_TRACKER.md](TASK_TRACKER.md) (`TASK-002` through `TASK-010`).
