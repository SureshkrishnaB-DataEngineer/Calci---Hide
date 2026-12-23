# TASK_TRACKER.md

| ID | Task | Status | Notes |
| --- | --- | --- | --- |
| T-100 | VaultShield v1.0.0 initial build & release | Done | PR #1 (`10ebe83`), `release-artifacts/v1.0.0` |
| T-101 | VaultShield v1.0.1 audit fixes & release | Done | PR #2 (`16003e8`), `release-artifacts/v1.0.1` |
| T-110 | VaultShield v1.1.0 review hardening (`S1`–`S9`, `F1`–`F4`, `U1`–`U7`) | Done | PR #3 (`64c561d`), `release-artifacts/v1.1.0`, 50/50 tests |
| T-120 | Check Shizuku SDK (13.1.5) & inspect repo/config | Done | Verified `dev.rikka.shizuku:api/provider:13.1.5` |
| T-121 | Add Shizuku deps, manifest provider, AIDL, Room v2 `MIGRATION_1_2` | Done | Zero `INTERNET` / `QUERY_ALL_PACKAGES` added |
| T-122 | Implement `AppHideDecisionEngine`, `ShizukuAppHideUserService`, `ShizukuAppHideManager`, `HideAppsScreen` | Done | Strict regex + protected package blocklist |
| T-123 | Wire `MainActivity`, `VaultShieldApplication`, `AppLockMonitorService`, Decoy isolation | Done | Real vault: 5 tabs; Decoy vault: 2 tabs (`Vault`, `Settings`) |
| T-124 | Add unit/Robolectric/Roborazzi tests & update docs | Done | 56/56 tests pass, `lintDebug` 0 errors |
| T-125 | Verify signed APK/AAB, merge PR #4, publish `release-artifacts/v1.2.0` | Done | APK `ee0ce1d4…`, AAB `4c65d216…` verified |
| T-130 | F5: In-vault CameraX capture | Deferred (P3) | Not started |
| T-131 | U8: Paging 3 for large vaults | Deferred (P3) | Not started |
| T-132 | Physical-device QA pass (Shizuku, Call Lock, biometrics, R8, 1GB backup) | Pending | Requires real Android hardware |
