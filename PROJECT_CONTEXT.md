# PROJECT_CONTEXT.md — VaultShield Architecture & Requirements

## Purpose
**VaultShield** is a 100% offline Android privacy vault disguised as a working scientific calculator. It protects media, documents, audio, secret notes, app access, incoming calls, and—starting in v1.2.0—genuinely hides installed apps from the home screen & app drawer via Shizuku (no root, no `INTERNET`).

## Architecture Overview
- **UI:** Jetpack Compose + Material 3 (`ui/calculator`, `ui/vault`, `ui/apphide`, `ui/applock`, `ui/calllock`, `ui/lock`, `ui/settings`, `ui/theme`).
- **Crypto & Key Hierarchy (`security/`):**
  - `KeyHierarchyManager`: Hardware-backed Android Keystore Master KEK (StrongBox preferred, TEE fallback) wrapping separate `prefsAead` and `vaultWrapAead` Tink AEAD keysets.
  - `VaultKeyEnvelope`: Two-factor key wrapping (PBKDF2 600k + Keystore `vaultWrapAead`) + Tink `ECIES_P256_HKDF_HMAC_SHA256_AES128_GCM` hybrid keypair for locked-state imports and intruder selfies.
  - `VaultStreamCipher`: Per-vault Tink `AesGcmHkdfStreaming` (`AES256_GCM_HKDF_4KB`) with zero plaintext temp files.
  - `PinHasher`, `LockoutClock`, `BiometricCryptoHelper`, `SessionLockManager`, `IntruderCameraCapture`.
- **Storage (`data/local/`, `data/backup/`):**
  - Room `VaultDatabase` (`version = 2`, `MIGRATION_1_2` lossless upgrade) backed by SQLCipher (`vault_real.db` / `vault_decoy.db`).
  - Tables: `vault_folders`, `vault_items`, `secret_notes`, `locked_apps`, `intruder_logs`, `hidden_apps`.
  - Encrypted DataStore `vault_prefs.pb` + redundant `vault_keys_shadow.pb` (`EncryptedPrefsStore`).
  - `.pvault` v2 streaming backups (`EncryptedBackupManager`).
- **Isolated Blob Directories:** `vault_blobs_real/`, `vault_blobs_decoy/`, `vault_intruder_blobs/`.
- **App Hiding (`apphide/` — v1.2.0):**
  - `AppHideDecisionEngine`: Pure-Kotlin validator, protected-package blocklist, auto-rehide grace engine, and emergency ADB command formatter.
  - `IAppHideService.aidl` + `ShizukuAppHideUserService`: UID 2000 process running `pm disable-user --user 0` / `pm enable --user 0`.
  - `ShizukuAppHideManager`: Lifecycle-safe Shizuku binder/permission tracker and `UserService` client.
- **App Lock & Call Lock (`applock/`, `calllock/`):**
  - `AppLockMonitorService`: `specialUse` foreground service polling UsageStats while screen is ON, pausing on `ACTION_SCREEN_OFF`, enforcing App Lock AND auto-rehiding temporarily open hidden apps.
  - `CallLockOverlayManager`: `TYPE_APPLICATION_OVERLAY` privacy overlay on `RINGING` with S1 PIN unwrap, S6 monotonic lockout, and S7 biometric trampoline.
