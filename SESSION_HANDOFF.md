# SESSION_HANDOFF.md

**Updated:** 2026-12-23  
**Current Version:** `1.2.0` (`versionCode = 4`, branch `feat/shizuku-app-hiding` → merging via PR #4 into `main`)  
**Release Binaries:** `release-artifacts/v1.2.0`
- APK (18 MB): `ee0ce1d46f1c74ab7749c149f810b79ad3f011fd6d469a396872242da64c10be`
- AAB (14 MB): `4c65d216a469f1535927a388341210767fce4679bf9edaa99586738a9737a1d2`
- Signing Cert SHA-256: `b195ea17adbfa3f757776e9059c4fbd72460476bca21ff4ce343db5653e341e1`

## What Was Done in v1.2.0
- Added Shizuku-based real app hiding inside the Calculator Vault (`dev.rikka.shizuku:api/provider:13.1.5`, `IAppHideService.aidl`, `ShizukuAppHideUserService`, `ShizukuAppHideManager`, `AppHideDecisionEngine`, `HideAppsScreen`).
- Upgraded Room `VaultDatabase` to `version = 2` with lossless `MIGRATION_1_2` (`hidden_apps` table).
- Extended `EncryptedPrefsStore` (`hiddenPackagesSnapshot`, `temporarilyUnhiddenPackages`, `autoRehideHiddenApps`), `VaultShieldApplication` (`rehidePackages`, `rehidePackagesAsync`), and `AppLockMonitorService` (auto-rehide on leave after 5 s grace and on `ACTION_SCREEN_OFF`).
- Kept **Decoy** mode strictly isolated (`Vault` + `Settings` only — zero `Hide`, `Lock`, `Calls`, or Shizuku hints).
- Verified **56/56** unit/Robolectric/Roborazzi tests passed, `lintDebug` **0 errors** (92 warnings), `lintVitalRelease` passed, `apksigner verify` & `jarsigner -verify` passed, zero restricted permissions (`moe.shizuku.manager.permission.API_V23` only).
- Created/updated repo tracking docs (`AGENTS.md`, `PROJECT_CONTEXT.md`, `DEVELOPMENT_STATUS.md`, `DEVELOPMENT_PLAN.md`, `TASK_TRACKER.md`, `SESSION_HANDOFF.md`, `CHANGELOG.md`, `README.md`, `PRIVACY_POLICY.md`).

## Left Untracked / Deferred
- `APP_BIODATA.md` remains untracked on disk (v1.0.1 draft).
- Deferred P3 features: `F5` (in-vault CameraX capture), `U8` (Paging 3), optional Device Owner (MDM) backend.
- Physical-device verification required for live Shizuku Wireless Debugging pairing/IPC, auto-rehide timing on OEM ROMs, Call Lock overlay over OEM dialers, StrongBox/biometric enrollment invalidation, R8 runtime reflection, and multi-GB `.pvault` streaming memory usage.
