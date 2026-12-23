# Technical Architecture — VaultShield

> Authoritative architectural reference reflecting the actual implementation at `v1.1.0` (commit `64c561d`). For database schemas see [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md); for OS contracts & `.pvault` format see [API_DOCUMENTATION.md](API_DOCUMENTATION.md).

## 1. High-Level Architecture

VaultShield is a **single-module (`:app`)**, **100% offline** native Android application (`io.github.sureshkrishnab.vaultshield`) with zero backend servers, zero REST/GraphQL/WebSocket APIs, and zero `INTERNET` permission.

```mermaid
flowchart TD
    UI["Jetpack Compose UI Layer\n(CalculatorGate, Vault, AppLock, CallLock, Settings, Recovery)"]
    Main["MainActivity + VaultShieldApplication\n(ActiveVaultSession Coordinator)"]
    Sec["security/ (Zero UI Imports)\nKeyHierarchyManager, VaultKeyEnvelope, VaultStreamCipher,\nPinHasher, LockoutClock, SessionLockManager,\nBiometricCryptoHelper, IntruderCameraCapture"]
    Vault["vault/\nMediaImportManager, MediaImportWorker, MediaExportManager,\nEncryptedCoilFetcher, EncryptedMediaDataSource,\nEncryptedPdfViewer, TrashPurgeWorker"]
    Data["data/\nVaultDatabase (Room + SQLCipher),\nEncryptedPrefsStore (DataStore + Tink),\nEncryptedBackupManager (.pvault v2)"]
    Bg["applock/ & calllock/\nAppLockMonitorService, ForegroundAppDetector,\nAppLockOverlayActivity, VaultBootReceiver,\nIncomingCallReceiver, CallLockOverlayManager,\nCallLockBiometricActivity"]
    OS["Android OS\nKeystore (StrongBox/TEE), BiometricPrompt,\nPhoto Picker/SAF/MediaStore, UsageStatsManager,\nWindowManager Overlay, Telephony, CameraX"]

    UI --> Main
    Main --> Sec
    Main --> Vault
    Main --> Data
    Main --> Bg
    Vault --> Sec
    Vault --> Data
    Bg --> Sec
    Bg --> Data
    Sec --> OS
    Vault --> OS
    Bg --> OS
```

## 2. Package & Module Structure

All application code lives under `app/src/main/java/io/github/sureshkrishnab/vaultshield/`:

| Package | Files | Responsibilities |
| --- | --- | --- |
| *(root)* | `VaultShieldApplication.kt` (192 LOC), `MainActivity.kt` (1,361 LOC) | App lifecycle, `ActiveVaultSession` isolation, process-level auto-lock (`60 s` grace for external pickers), orphan `.enc` cleanup, Compose navigation & action orchestration. |
| `security/` | `KeyHierarchyManager.kt`, `VaultKeyEnvelope.kt`, `VaultStreamCipher.kt`, `PinHasher.kt`, `LockoutClock.kt`, `SessionLockManager.kt`, `BiometricCryptoHelper.kt`, `IntruderCameraCapture.kt` | Isolated cryptographic primitives, two-factor PIN+Keystore wrapping, ECIES hybrid sealing, `StreamingAead`, PBKDF2-600k hashing, monotonic lockout, RAM key zeroization, biometric key binding, headless CameraX capture. |
| `disguise/` | `CalculatorEngine.kt`, `AppIconSwitcher.kt` | Pure-Kotlin basic/scientific parser (`DEG`/`RAD`), candidate PIN extraction, `<activity-alias>` launcher icon switching. |
| `vault/` | `MediaImportManager.kt`, `MediaImportWorker.kt`, `MediaExportManager.kt`, `EncryptedCoilFetcher.kt`, `EncryptedMediaDataSource.kt`, `EncryptedPdfViewer.kt`, `TrashPurgeWorker.kt` | Streaming encryption import (foreground & locked background), thumbnail generation, `MediaStore` unhide, RAM-only Coil 3 fetcher, Media3 `SeekableByteChannel` `DataSource`, proxy-FD `PdfRenderer`, 30-day trash purge. |
| `applock/` | `AppLockDecisionEngine.kt`, `ForegroundAppDetector.kt`, `AppLockMonitorService.kt`, `AppLockOverlayActivity.kt`, `ScreenStateReceiver.kt`, `VaultBootReceiver.kt` | Pure-Kotlin policy engine, `UsageStatsManager` detector, battery-smart `specialUse` FGS (`500 ms` poll when interactive, stopped on `ACTION_SCREEN_OFF`), `FLAG_SECURE` lock overlay, reboot recovery. |
| `calllock/` | `CallLockDecisionEngine.kt`, `IncomingCallReceiver.kt`, `CallLockOverlayManager.kt`, `CallLockBiometricActivity.kt` | Pure-Kotlin telephony state machine, `PHONE_STATE` receiver, full-screen `TYPE_APPLICATION_OVERLAY` hiding caller ID during `RINGING`, translucent biometric activity trampoline. |
| `data/local/` | `Entities.kt`, `Daos.kt`, `VaultDatabase.kt`, `VaultDatabaseDiagnostics.kt`, `EncryptedPrefsStore.kt` | Room + SQLCipher dual DBs (`vault_real.db`, `vault_decoy.db`) with eager `openAndVerifyEncrypted()` & `ManagedVaultDatabase` zeroize-on-close, read-only header/sidecar diagnostics & backup-first archival, Tink-encrypted DataStore (`vault_prefs.pb`) with `v2→v1` AAD fallback (`PrefsCryptoCodec`) & shadow key backup (`vault_keys_shadow.pb`). |
| `data/backup/` | `EncryptedBackupManager.kt` | `.pvault` v2 streaming passphrase-encrypted export, verify, staging import, and non-duplicate promotion with rollback support. |
| `permissions/` | `VaultPermissionChecker.kt` | Runtime/special permission checks, OS Settings intents, OEM battery-killer instructions. |
| `ui/` | `theme/Theme.kt`, `calculator/CalculatorGateScreen.kt`, `lock/LockScreens.kt`, `vault/VaultScreen.kt`, `applock/AppLockScreen.kt`, `calllock/CallLockScreen.kt`, `settings/SettingsScreen.kt`, `settings/CorruptedPrefsRecoveryScreen.kt`, `settings/DatabaseErrorRecoveryScreen.kt` | Jetpack Compose Material 3 *Calm Focus* UI screens. |

## 3. Cryptographic & Key Hierarchy Architecture

1. **Android Keystore Master KEK** (`vaultshield_master_kek`, AES-256-GCM, StrongBox preferred with TEE fallback) wraps **two separate** Tink `AES256_GCM` keysets stored in SharedPreferences (`vaultshield_tink_keysets`):
   - `vaultshield_aead_keyset` (`prefsAead`): Encrypts `vault_prefs.pb` and `vault_keys_shadow.pb` so background services can read lock settings and lockout metadata.
   - `vaultshield_vault_wrap_keyset` (`vaultWrapAead`): Outer hardware-bound layer around PIN-derived vault key envelopes.
2. **Two-Factor `VaultKeyEnvelope` (No Stored Vault PIN Hash):**
   - Each vault bundle (`VaultKeyBundle`) holds a random 32-byte SQLCipher DB passphrase, a random 32-byte media master key (`AesGcmHkdfStreaming`), and (Real vault only) a Tink `ECIES_P256_HKDF_HMAC_SHA256_AES128_GCM` private keyset.
   - Inner layer: AES-256-GCM keyed with PBKDF2-HMAC-SHA256 (`600,000` iterations) derived from the 6–12 digit PIN (or 16-char Recovery Key) using a 16-byte `SecureRandom` salt and domain-separated AAD (`vault_real_bundle_v2`, `vault_decoy_bundle_v2`, `vault_recovery_bundle_v2`).
   - Outer layer: Encrypted with `vaultWrapAead` + same AAD.
   - Neither Keystore alone nor PIN alone can unlock a vault. A successful unwrap **is** the PIN verification.
3. **Hybrid Public-Key Sealing (Locked State):**
   - `hybridPublicKeysetJson` is stored in `vault_prefs.pb`.
   - When the vault is locked, `MediaImportWorker` and `IntruderCameraCapture` generate a fresh per-file random 32-byte DEK, encrypt the file with `AesGcmHkdfStreaming`, and seal the DEK to `hybridPublicKeysetJson` with the filename as `contextInfo`.
   - On next Real vault unlock, `MainActivity.flushPendingRealQueues()` unseals each DEK with the Real private key and re-encrypts the blob under the Real vault's media master key.
4. **Biometric Key Binding:**
   - `BiometricCryptoHelper` creates `vaultshield_biometric_bound_key` (AES-256-CBC/PKCS7) with `setUserAuthenticationRequired(true)` and `setInvalidatedByBiometricEnrollment(true)`.
   - Any newly enrolled biometric triggers `KeyPermanentlyInvalidatedException`, disabling biometrics and requiring PIN re-entry.
5. **RAM Zeroization:**
   - `SessionLockManager` stores copied byte arrays only while unlocked and calls `fill(0)` on `lock()`, `MainActivity.onStop()` (unless config change or active external picker grace), and `ProcessLifecycleOwner.onStop()` (after `60 s` grace if external picker was launched).

## 4. Storage Layout & Real/Decoy Isolation

| Path (under app private storage) | Vault Scope | Protection |
| --- | --- | --- |
| `databases/vault_real.db` | Real only | SQLCipher AES-256 (32-byte random passphrase from Real envelope) |
| `databases/vault_decoy.db` | Decoy only | SQLCipher AES-256 (32-byte random passphrase from Decoy envelope) |
| `files/vault_blobs_real/<uuid>.enc` | Real only | Tink `AesGcmHkdfStreaming` (`AES256_GCM_HKDF_4KB`, AAD = filename) |
| `files/vault_blobs_decoy/<uuid>.enc` | Decoy only | Tink `AesGcmHkdfStreaming` (independent Decoy key, AAD = filename) |
| `files/vault_intruder_blobs/intruder_<uuid>.enc` | Real only | Hybrid-sealed per-file DEK (re-encrypted to Real key on unlock) |
| `files/datastore/vault_prefs.pb` | App-wide | Tink `prefsAead` (AAD = `vaultshield_prefs_v2`) |
| `files/vault_keys_shadow.pb` | App-wide | Tink `prefsAead` (AAD = `vaultshield_shadow_keys_v1`) |
| `cache/pvault_stage_<uuid>/` | Transient restore | Re-encrypted blobs only; deleted in `finally` |

Cloud backup and ADB device transfer are blocked globally via `android:allowBackup="false"`, `res/xml/backup_rules.xml`, and `res/xml/data_extraction_rules.xml`.

## 5. Core Data & Control Flows

1. **Unlock Flow:** `CalculatorGateScreen` → `extractCandidatePin()` (6–12 digits) → single PBKDF2-600k derivation with shared `vaultPinSaltBase64` → tries `realVaultEnvelopeBase64` then `decoyVaultEnvelopeBase64` → opens isolated `ActiveVaultSession`. On Real unlock, flushes `pendingIntruderLogs` & `pendingImports` and runs `cleanupOrphanBlobs()` (10-minute grace window).
2. **Media Import Flow (Unlocked):** Photo Picker / SAF `Uri` → `MediaImportManager` streams bytes directly through `VaultStreamCipher` + compresses encrypted JPEG thumbnail → inserts `VaultItemEntity` → builds `MediaStore.createDeleteRequest()` on API 30+ if authority is `MediaStore.AUTHORITY`, otherwise triggers leftover-originals warning dialog.
3. **Zero-Leak Viewing:**
   - Photos: Coil 3 `EncryptedCoilFetcher` decrypts to `okio.Buffer` (max 32 MB), `diskCache(null)`, zeroes temp `ByteArray`.
   - Video/Audio: Media3 `ExoPlayer` reads from `vaultblob://blobs/<name>` via `EncryptedMediaDataSource` wrapping Tink `SeekableByteChannel` (primes 1 byte before calling `ch.size()`).
   - PDF: `EncryptedPdfViewerDialog` opens `StorageManager.openProxyFileDescriptor` backed by a single-threaded `HandlerThread("VaultPdfProxy")` and `SeekableByteChannel` feeding `PdfRenderer`.
4. **App Lock Flow:** `AppLockMonitorService` polls `UsageStatsForegroundAppDetector` every `500 ms` while screen is unlocked & interactive → `AppLockDecisionEngine` evaluates policy → launches `AppLockOverlayActivity` (`FLAG_SECURE`, `noHistory`, `excludeFromRecents`) → success records `unlockedTimestamps[pkg]`, Back routes to `CATEGORY_HOME`.
5. **Call Lock Flow:** `IncomingCallReceiver` parses `EXTRA_STATE` → `CallLockDecisionEngine` → on `RINGING` shows `CallLockOverlayManager` (`TYPE_APPLICATION_OVERLAY`, `FLAG_SECURE`, `FLAG_SHOW_WHEN_LOCKED`) → PIN unwrap or `CallLockBiometricActivity` dismisses; `OFFHOOK` / `IDLE` immediately dismisses.
6. **`.pvault` v2 Restore Flow:** User selects `.pvault` via SAF + enters passphrase → `EncryptedBackupManager.importToStaging()` verifies header & streams into re-encrypted staging files → confirmation dialog → `promoteNonDuplicateBlobs()` skips existing `blobFileName`s → `db.withTransaction { ... }` commits folders, items, notes; rolls back moved blob files if transaction throws → `cleanupOrphanBlobs()` & `cleanupStaging()`.

## 6. Third-Party Integrations & Dependencies

No cloud SDKs, analytics, ads, or remote services. All libraries are local/offline and pinned in [gradle/libs.versions.toml](gradle/libs.versions.toml). Key keep rules for R8 are maintained in [app/proguard-rules.pro](app/proguard-rules.pro).

## 7. Known Technical Debt

- `MainActivity.kt` (1,361 LOC) combines UI navigation with crypto/backup/queue orchestration (tracked in `TASK-009`).
- `EncryptedPrefsStore.kt` retains unused legacy fields `appLockPinHash`, `appLockPinSalt`, `appLockPinIterations` (tracked in `TASK-002`).
- `CallLockOverlayManager.kt` uses untracked `CoroutineScope(Dispatchers.Main)` instances rather than a managed scope tied to overlay lifecycle (tracked in `TASK-003`).
- `MainActivity.flushPendingRealQueues()` clears `pendingIntruderLogs` and `pendingImports` globally after flushing, assuming no concurrent worker appended an entry during the flush window (minor race condition worth tightening when refactoring).
