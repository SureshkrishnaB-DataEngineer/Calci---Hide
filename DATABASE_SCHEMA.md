# Database & Encrypted Storage Schema — VaultShield

> Authoritative schema reference matching Room schema [app/schemas/io.github.sureshkrishnab.vaultshield.data.local.VaultDatabase/2.json](app/schemas/io.github.sureshkrishnab.vaultshield.data.local.VaultDatabase/2.json) and [EncryptedPrefsStore.kt](app/src/main/java/io/github/sureshkrishnab/vaultshield/data/local/EncryptedPrefsStore.kt). **Never include real passwords, keys, salts, or tokens here.**

## 1. Room + SQLCipher Databases

Two physically isolated SQLCipher AES-256 databases share the same Room schema (`version = 2`, `exportSchema = true`, `identityHash = "be76893ca9f171cb3f635d1ec65fa040"`):
- `vault_real.db` — opened only in `VaultMode.REAL` with Real vault's 32-byte random passphrase.
- `vault_decoy.db` — opened only in `VaultMode.DECOY` with Decoy vault's 32-byte random passphrase.

### `vault_folders`
Organizes encrypted media/file items into albums.

| Column | SQLite Type | Constraints | Notes |
| --- | --- | --- | --- |
| `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT NOT NULL` | Auto-generated ID |
| `name` | `TEXT` | `NOT NULL` | Sorted `COLLATE NOCASE ASC` |
| `createdAtMillis` | `INTEGER` | `NOT NULL` | Epoch ms |

### `vault_items`
Metadata index pointing to Tink `StreamingAead` `.enc` blobs on disk.

| Column | SQLite Type | Constraints | Notes |
| --- | --- | --- | --- |
| `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT NOT NULL` | Auto-generated ID |
| `folderId` | `INTEGER` | `NULLABLE`, `FK → vault_folders(id) ON DELETE SET NULL`, `INDEX` | `index_vault_items_folderId` |
| `mediaType` | `TEXT` | `NOT NULL` | `PHOTO`, `VIDEO`, `AUDIO`, `DOCUMENT` |
| `originalName` | `TEXT` | `NOT NULL` | Display filename |
| `mimeType` | `TEXT` | `NOT NULL` | MIME type |
| `blobFileName` | `TEXT` | `NOT NULL`, `UNIQUE INDEX` | `index_vault_items_blobFileName` (`<uuid>.enc`) |
| `thumbFileName` | `TEXT` | `NULLABLE` | `thumb_<uuid>.enc` |
| `sizeBytes` | `INTEGER` | `NOT NULL` | Plaintext byte count |
| `durationMillis` | `INTEGER` | `NOT NULL` | Media duration (`0` for non-av) |
| `addedAtMillis` | `INTEGER` | `NOT NULL` | Epoch ms |
| `trashedAtMillis` | `INTEGER` | `NULLABLE`, `INDEX` | `index_vault_items_trashedAtMillis` (30-day Trash) |

**Foreign Keys:**
- `folderId` → `vault_folders.id` (`ON UPDATE NO ACTION`, `ON DELETE SET NULL`).

**Indexes:**
- `index_vault_items_folderId` (non-unique) on `(folderId)`
- `index_vault_items_blobFileName` (**unique**) on `(blobFileName)`
- `index_vault_items_trashedAtMillis` (non-unique) on `(trashedAtMillis)`

### `secret_notes`
Encrypted private text notes stored directly inside SQLCipher.

| Column | SQLite Type | Constraints | Notes |
| --- | --- | --- | --- |
| `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT NOT NULL` | Auto-generated ID |
| `title` | `TEXT` | `NOT NULL` | Note title |
| `body` | `TEXT` | `NOT NULL` | Note body text |
| `updatedAtMillis` | `INTEGER` | `NOT NULL` | Epoch ms |

### `locked_apps`
Tracks packages locked by App Lock (used strictly in `vault_real.db`; mirrored to `vault_prefs.pb.lockedPackagesSnapshot` for background service access while locked).

| Column | SQLite Type | Constraints | Notes |
| --- | --- | --- | --- |
| `packageName` | `TEXT` | `PRIMARY KEY NOT NULL` | Android package name |
| `isLocked` | `INTEGER` | `NOT NULL` | Boolean (`0`/`1`) |
| `lastUnlockedAtMillis` | `INTEGER` | `NOT NULL` | Epoch ms grace timestamp |

### `intruder_logs`
Records failed unlock attempts and encrypted front-camera snapshot references (Real DB only).

| Column | SQLite Type | Constraints | Notes |
| --- | --- | --- | --- |
| `id` | `INTEGER` | `PRIMARY KEY AUTOINCREMENT NOT NULL` | Auto-generated ID |
| `timestampMillis` | `INTEGER` | `NOT NULL` | Epoch ms |
| `targetSurface` | `TEXT` | `NOT NULL` | e.g., `CalculatorGate`, `AppLock:<Label>` |
| `failedAttempts` | `INTEGER` | `NOT NULL` | Cumulative failure count |
| `photoBlobName` | `TEXT` | `NULLABLE` | `intruder_<uuid>.enc` |

### `hidden_apps` *(Added in Schema v2 / `v1.2.0`)*
Tracks packages hidden from the Android launcher & app drawer via Shizuku (Real DB only; mirrored to `vault_prefs.pb.hiddenPackagesSnapshot` for background auto-rehide).

| Column | SQLite Type | Constraints | Notes |
| --- | --- | --- | --- |
| `packageName` | `TEXT` | `PRIMARY KEY NOT NULL` | Android package name |
| `displayLabel` | `TEXT` | `NOT NULL` | Cached app label |
| `isHidden` | `INTEGER` | `NOT NULL` | Boolean (`1` = hidden, `0` = temporarily open) |
| `addedAtMillis` | `INTEGER` | `NOT NULL` | Epoch ms |
| `lastOpenedAtMillis` | `INTEGER` | `NOT NULL` | Epoch ms of last in-vault launch |

## 2. Migrations & Schema History

- **Schema v1** (`v1.0.0` – `v1.1.0`, `identityHash = "a09348c2e3b788c19ba80c26983458e1"`): Initial schema (`vault_folders`, `vault_items`, `secret_notes`, `locked_apps`, `intruder_logs`).
- **Schema v2** (`v1.2.0`, `identityHash = "be76893ca9f171cb3f635d1ec65fa040"`): Lossless `MIGRATION_1_2` creates `hidden_apps` table (registered in both `VaultDatabase.openAndVerifyEncrypted()` and `openEncrypted()`).

## 3. Encrypted Jetpack DataStore (`vault_prefs.pb`)

JSON-serialized `VaultPrefsData` encrypted with Tink `prefsAead` (`AES256_GCM`). Reads try AAD `vaultshield_prefs_v2` first and fall back read-only to `vaultshield_prefs_v1` (`PrefsCryptoCodec`) so `v1.0.x → v1.1.0` upgrades never trigger false corruption or orphan existing SQLCipher databases.

| Field | Type | Default | Purpose |
| --- | --- | --- | --- |
| `isSetupComplete` | `Boolean` | `false` | Initial setup gate |
| `vaultPinSaltBase64` | `String` | `""` | Shared 16-byte salt for Real & Decoy PIN derivation (U1 single-salt fast eval) |
| `vaultPinIterations` | `Int` | `600_000` | PBKDF2-HMAC-SHA256 iterations |
| `recoveryKeySaltBase64` | `String` | `""` | Separate 16-byte salt for offline Recovery Key |
| `recoveryKeyIterations` | `Int` | `600_000` | PBKDF2-HMAC-SHA256 iterations |
| `realVaultEnvelopeBase64` | `String` | `""` | Two-factor wrapped Real `VaultKeyBundle` |
| `decoyVaultEnvelopeBase64` | `String` | `""` | Two-factor wrapped Decoy `VaultKeyBundle` (empty if unset) |
| `recoveryVaultEnvelopeBase64` | `String` | `""` | Recovery-Key-wrapped copy of Real `VaultKeyBundle` |
| `hybridPublicKeysetJson` | `String` | `""` | Real vault Tink ECIES public keyset (safe for locked-state encryption) |
| `lockType` | `LockType` | `PIN` | `PIN` or `PATTERN` |
| `patternHash` / `patternSalt` / `patternIterations` | `String` / `String` / `Int` | `""` / `""` / `600_000` | PBKDF2 hash of App Lock drag pattern |
| `appLockPinHash` / `appLockPinSalt` / `appLockPinIterations` | `String` / `String` / `Int` | `""` / `""` / `600_000` | **LEGACY / UNUSED** (retained for JSON compatibility; slated for removal in `TASK-002`) |
| `primaryPinHash` / `primaryPinSalt` / `primaryPinIterations`, `decoyPin*`, `recoveryKeyHash` / `recoveryKeySalt`, `wrappedRealDbKeyBase64`, `wrappedDecoyDbKeyBase64` | `String` / `Int` | `""` / `210_000` | **v1.0.x MIGRATION-ONLY** — populated only when decrypting a legacy `v1` prefs file so the original SQLCipher DB key can be preserved and upgraded into `v2` envelopes |
| `biometricEnabled` | `Boolean` | `false` | Class 3 biometric toggle |
| `biometricInvalidatedNotice` | `Boolean` | `false` | Set `true` on `KeyPermanentlyInvalidatedException` |
| `activeDisguiseAlias` | `DisguiseAlias` | `DEFAULT` | `DEFAULT`, `CALCULATOR`, `NOTES`, `WEATHER` |
| `appLockEnabled` | `Boolean` | `false` | Master App Lock toggle |
| `relockPolicy` | `RelockPolicy` | `IMMEDIATE` | `IMMEDIATE`, `SCREEN_OFF`, `ONE_MINUTE`, `FIVE_MINUTES` |
| `lockedPackagesSnapshot` | `Set<String>` | `emptySet()` | Background-readable mirror of `locked_apps` |
| `hiddenPackagesSnapshot` | `Set<String>` | `emptySet()` | Background-readable mirror of `hidden_apps` (`v1.2.0`) |
| `temporarilyUnhiddenPackages` | `Map<String, Long>` | `emptyMap()` | Hidden apps launched from the vault mapped to launch epoch ms for auto-rehide (`v1.2.0`) |
| `autoRehideHiddenApps` | `Boolean` | `true` | Auto re-hide opened hidden apps on leave / screen off / lock (`v1.2.0`) |
| `shizukuSetupCompletedOnce` | `Boolean` | `false` | Enables compact post-reboot Shizuku restart card instead of full 3-step wizard (`v1.3.0`) |
| `callLockEnabled` | `Boolean` | `false` | Master Call Lock toggle |
| `intruderSelfieEnabled` | `Boolean` | `false` | Optional intruder camera toggle |
| `themeMode` | `ThemeMode` | `SYSTEM` | `SYSTEM`, `LIGHT`, `DARK` |
| `lastBackupAtMillis` | `Long` | `0L` | Timestamp of last successful `.pvault` export |
| `failedAttempts` | `Int` | `0` | Cumulative failed unlock counter |
| `lockoutDurationMs` | `Long` | `0L` | Current lockout duration ms |
| `lockoutStartedElapsedMs` | `Long` | `0L` | `SystemClock.elapsedRealtime()` at lockout start |
| `lockoutBootCount` | `Int` | `0` | `Settings.Global.BOOT_COUNT` at lockout start |
| `lastScreenOffMillis` | `Long` | `0L` | Last `ACTION_SCREEN_OFF` timestamp |
| `pendingIntruderLogs` | `List<PendingIntruderLog>` | `emptyList()` | Locked-state intruder queue (contains `sealedDekBase64`) |
| `pendingImports` | `List<PendingVaultItemImport>` | `emptyList()` | Locked-state import queue (contains `sealedFileDekBase64`, `sealedThumbDekBase64`) |

## 4. Redundant Shadow Key Backup (`vault_keys_shadow.pb`)

Written atomically (`.tmp` → rename) whenever `update()` saves a complete setup with non-blank `realVaultEnvelopeBase64`. Encrypted with Tink `prefsAead` (AAD = `vaultshield_shadow_keys_v1`). Stores only:
- `vaultPinSaltBase64`, `vaultPinIterations`
- `recoveryKeySaltBase64`, `recoveryKeyIterations`
- `realVaultEnvelopeBase64`, `decoyVaultEnvelopeBase64`, `recoveryVaultEnvelopeBase64`
- `hybridPublicKeysetJson`, `savedAtMillis`

## 5. Android SharedPreferences (Keysets Only)

- `vaultshield_tink_keysets`: Contains Keystore-encrypted Tink keysets `vaultshield_aead_keyset` and `vaultshield_vault_wrap_keyset`. Excluded from backup/transfer via `backup_rules.xml` and `data_extraction_rules.xml`.

## 6. Recovery Backup Layout (Non-Destructive)

- `files/recovery_backups/<dbName>_<timestampMillis>/`: Created by `VaultDatabaseDiagnostics.createSafetyBackup()` and `archiveDatabaseAndSidecars()`. Stores size-verified copies of `.db`, `-wal`, `-shm`, and `-journal` files before any Decoy rotation or explicitly confirmed reset.
- `files/datastore/vault_prefs.pb.corrupt_<ts>` and `vault_prefs.pb.v1_backup_<ts>`: Automatically saved before `resetCorruptedStoreForReSetup()` or `v1.0.x → v1.1.0` migration overwrites `vault_prefs.pb`.
