# API & System Contracts — VaultShield

> VaultShield has **no remote REST, GraphQL, WebSocket, or gRPC APIs** (zero `INTERNET` permission). All external and inter-component contracts are Android OS components, internal `ContentProvider`/MediaStore/SAF contracts, WorkManager jobs, and the `.pvault` v2 binary archive format.

## 1. Remote APIs

**None.** No backend exists. All data processing happens locally on-device.

## 2. Android Manifest Component Contracts

Source of truth: [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml).

| Component | Type | Exported | Launch / Special Config | Intent Actions / Extras / Purpose |
| --- | --- | --- | --- | --- |
| `.MainActivity` | Activity | `false` | `singleTask`, `adjustResize`, `FLAG_SECURE` | Single-activity Compose host for Calculator Gate, Vault, App Lock, Call Lock, Settings, and Recovery screens. |
| `.LauncherDefault` | `<activity-alias>` | `true` (default enabled) | Targets `.MainActivity` | `MAIN` / `LAUNCHER` — VaultShield icon. Only one alias enabled at a time. |
| `.LauncherCalculator` | `<activity-alias>` | `true` (disabled) | Targets `.MainActivity` | `MAIN` / `LAUNCHER` — Calculator disguise icon. |
| `.LauncherNotes` | `<activity-alias>` | `true` (disabled) | Targets `.MainActivity` | `MAIN` / `LAUNCHER` — Notes disguise icon. |
| `.LauncherWeather` | `<activity-alias>` | `true` (disabled) | Targets `.MainActivity` | `MAIN` / `LAUNCHER` — Weather disguise icon. |
| `.applock.AppLockOverlayActivity` | Activity | `false` | `excludeFromRecents`, `singleTop`, `noHistory`, `taskAffinity=""`, `FLAG_SECURE` | Launched by `AppLockMonitorService`. Extra: `extra_target_package` (`String`). |
| `.applock.AppLockMonitorService` | Foreground Service | `false` | `foregroundServiceType="specialUse"` | Actions: `io.github.sureshkrishnab.vaultshield.action.START_APP_LOCK`, `...STOP_APP_LOCK`. Notification ID `4101`, channel `vaultshield_app_lock`. |
| `.calllock.CallLockBiometricActivity` | Activity | `false` | `Theme.VaultShield.Translucent`, `excludeFromRecents`, `noHistory`, `showWhenLocked`, `turnScreenOn`, `FLAG_SECURE` | Trampoline launched from `CallLockOverlayManager` to host `BiometricPrompt` (`BIOMETRIC_STRONG`). |
| `.calllock.IncomingCallReceiver` | BroadcastReceiver | `true` (system) | — | Receives `android.intent.action.PHONE_STATE`. Reads `EXTRA_STATE` (`RINGING`, `OFFHOOK`, `IDLE`). |
| `.applock.VaultBootReceiver` | BroadcastReceiver | `false` | — | Receives `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` to restart `AppLockMonitorService` if enabled. |

## 3. Dynamic Broadcast Receivers

| Receiver | Registered In | Actions | Export Flag (API 33+) |
| --- | --- | --- | --- |
| `ScreenStateReceiver` | `AppLockMonitorService` | `ACTION_SCREEN_OFF`, `ACTION_SCREEN_ON`, `ACTION_USER_PRESENT` | `Context.RECEIVER_NOT_EXPORTED` |

## 4. WorkManager Contracts

| Worker | Work Type / Name | Input Data Keys | Output Data Keys | Retry / Policy |
| --- | --- | --- | --- | --- |
| `MediaImportWorker` | One-time (`enqueue`) | `key_uris` (`String[]`), `key_folder_id` (`Long`, `-1` = root) | `key_imported_count` (`Int`), `key_failed_count` (`Int`) | Retries up to `3` times on `IOException`. Channel `vaultshield_import`, Notification ID `4102`. |
| `TrashPurgeWorker` | Periodic (`24 h`, unique name `vaultshield_trash_purge`, `KEEP`) | None | None | Purges trashed items older than `30 days` **only if vault is unlocked**. |

## 5. Internal URI Scheme

| Scheme | Format | Handler | Purpose |
| --- | --- | --- | --- |
| `vaultblob://` | `vaultblob://blobs/<blobFileName>` | `EncryptedMediaDataSource` | Media3 `ExoPlayer` streaming decryption via Tink `SeekableByteChannel`. |

## 6. Android OS Storage & Query Contracts

- **Photo Picker / SAF Import:** Reads selected `content://` `Uri` streams via `ContentResolver.openInputStream()`.
- **Media Delete Request (API 30+):** `MediaStore.createDeleteRequest()` invoked only when `uri.authority == MediaStore.AUTHORITY`.
- **Unhide Export:** Inserts into `MediaStore` (`Pictures/VaultShield`, `Movies/VaultShield`, `Music/VaultShield`, `Downloads/VaultShield`) using `IS_PENDING = 1` → decrypt stream → `IS_PENDING = 0`.
- **PDF Proxy FD:** `StorageManager.openProxyFileDescriptor(MODE_READ_ONLY, ...)` backed by `HandlerThread("VaultPdfProxy")` and Tink `SeekableByteChannel`.
- **`<queries>` Declarations:** `MAIN+LAUNCHER`, `MAIN+HOME`, `ACTION_DIAL`, `android.settings.SETTINGS`.

## 7. `.pvault` v2 Binary Archive Contract

Implemented in [EncryptedBackupManager.kt](app/src/main/java/io/github/sureshkrishnab/vaultshield/data/backup/EncryptedBackupManager.kt).

### Unencrypted Header (28 bytes)
| Offset | Size | Field | Value / Constraint |
| --- | --- | --- | --- |
| 0 | 4 B | `magic` | ASCII `"PVLT"` |
| 4 | 4 B | `version` | Big-endian `Int = 2` |
| 8 | 16 B | `salt` | Random PBKDF2 salt |
| 24 | 4 B | `iterations` | Big-endian `Int`, enforced `600_000..5_000_000` |

### Encrypted Payload Stream
Encrypted using Tink `AesGcmHkdfStreaming` (`HmacSha256`, 32-byte key, `4096`-byte segments, AAD = `"vaultshield_pvault_v2"`). Key derived from passphrase (`≥12` chars) via `PBKDF2WithHmacSHA256`.

| Order | Field | Type / Constraint |
| --- | --- | --- |
| 1 | `manifestLen` | `Int`, enforced `1..5_242_880` (5 MB cap) |
| 2 | `manifestBytes` | UTF-8 JSON (`VaultBackupManifest`: `schemaVersion`, `createdAtMillis`, `folders[]`, `items[]`, `notes[]`) |
| 3 | `blobCount` | `Int`, enforced `0..100_000` |
| 4..N | Repeated `blobCount` times | `nameLen` (`Int` `1..256`), `name` (UTF-8, rejects `/`, `\`, `..`), `blobLen` (`Long >= 0`), `plainBytes` (`blobLen` bytes) |

### Error Handling
- Invalid magic/version/iterations → `IllegalArgumentException` before key derivation / stream read.
- Wrong passphrase / tampered segment → Tink `GeneralSecurityException` / `IOException`; staging directory is always deleted in `catch`.
- DB transaction failure during restore → all newly promoted blob files are deleted (`rollback`) and staging directory is deleted.

### Format Evolution Notes
- **v1 → v2 (`v1.1.0`):** Replaced previous format with streaming `AesGcmHkdfStreaming` (`AES256_GCM_HKDF_4KB`), enforced minimum `600,000` PBKDF2 iterations and `12+` char passphrase, added `verifyBackup()`. Note: v1 backups are intentionally rejected by v2 reader (`version == 2`).
- **Known gap:** `VaultBackupItem` does not yet carry `thumbFileName`.
