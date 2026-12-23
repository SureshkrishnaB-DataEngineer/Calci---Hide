# Feature Requirements — VaultShield

> Complete requirement specification derived from [Application Bio Data — VaultShield.pdf](Application%20Bio%20Data%20%E2%80%94%20VaultShield.pdf) and hardened through `v1.1.0` (commit `64c561d`). Status vocabulary matches [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md).

| Status | Meaning |
| --- | --- |
| `VERIFIED` | Implemented and verified by passing automated tests (unit/Robolectric/CI) or hardware tests as noted. |
| `NEEDS TESTING` | Implemented in code; requires physical-device, instrumentation, or additional automated verification. |
| `PARTIALLY COMPLETED` | Core functionality exists, with known documented gaps. |
| `NOT STARTED` | Planned but not yet implemented. |
| `BLOCKED` | Waiting on external prerequisite (e.g., signing keys, Play Console access). |

---

## Core Requirements Matrix

| ID | Feature Name | Phase | Status | Primary Source File(s) |
| --- | --- | --- | --- | --- |
| `REQ-01` | Calculator Disguise & Scientific Engine | Phase 1 / v1.1 | `VERIFIED` | `disguise/CalculatorEngine.kt`, `ui/calculator/CalculatorGateScreen.kt` |
| `REQ-02` | Launcher Icon Disguise Switcher | Phase 1 | `NEEDS TESTING` | `disguise/AppIconSwitcher.kt`, `AndroidManifest.xml` |
| `REQ-03` | Dual Real / Decoy Isolated Vaults | Phase 1 / v1.1 | `VERIFIED` | `VaultShieldApplication.kt`, `data/local/VaultDatabase.kt`, `ui/settings/SettingsScreen.kt` |
| `REQ-04` | Two-Factor Key Hierarchy & Recovery Key | Phase 1 / v1.1 | `VERIFIED` | `security/KeyHierarchyManager.kt`, `security/VaultKeyEnvelope.kt`, `security/PinHasher.kt` |
| `REQ-05` | Monotonic Lockout & Quiet Failure Handling | Phase 1 / v1.1 | `VERIFIED` | `security/LockoutClock.kt`, `ui/calculator/CalculatorGateScreen.kt` |
| `REQ-06` | Encrypted Media & File Import/Export Vault | Phase 2 / v1.1 | `NEEDS TESTING` | `vault/MediaImportManager.kt`, `vault/MediaImportWorker.kt`, `vault/MediaExportManager.kt` |
| `REQ-07` | Zero-Leak In-App Image, Video/Audio & PDF Viewers | Phase 2 / v1.1 | `NEEDS TESTING` | `vault/EncryptedCoilFetcher.kt`, `vault/EncryptedMediaDataSource.kt`, `vault/EncryptedPdfViewer.kt` |
| `REQ-08` | Secret Notes, Folders, Multi-Select & 30-Day Trash | Phase 2 / v1.1 | `PARTIALLY COMPLETED` | `data/local/Daos.kt`, `vault/TrashPurgeWorker.kt`, `ui/vault/VaultScreen.kt` |
| `REQ-09` | Real-Time App Locker & Re-Lock Policies | Phase 3 | `NEEDS TESTING` | `applock/*`, `ui/applock/AppLockScreen.kt`, `ui/lock/LockScreens.kt` |
| `REQ-10` | Class 3 Biometric Binding & Invalidation | Phase 3 / v1.1 | `NEEDS TESTING` | `security/BiometricCryptoHelper.kt`, `applock/AppLockOverlayActivity.kt`, `calllock/CallLockBiometricActivity.kt` |
| `REQ-11` | Incoming Call Locker (All Calls) & Live Preview | Phase 4 | `PARTIALLY COMPLETED` | `calllock/*`, `ui/calllock/CallLockScreen.kt` |
| `REQ-12` | Optional CameraX Intruder Selfie & Logs | Phase 5 / v1.1 | `PARTIALLY COMPLETED` | `security/IntruderCameraCapture.kt`, `MainActivity.kt`, `applock/AppLockOverlayActivity.kt` |
| `REQ-13` | Streaming `.pvault` v2 Backup, Verify & Atomic Restore | Phase 5 / v1.1 | `PARTIALLY COMPLETED` | `data/backup/EncryptedBackupManager.kt`, `MainActivity.kt`, `ui/settings/SettingsScreen.kt` |
| `REQ-14` | Corrupted Preferences Safe Recovery | v1.1 | `NEEDS TESTING` | `data/local/EncryptedPrefsStore.kt`, `ui/settings/CorruptedPrefsRecoveryScreen.kt` |
| `REQ-15` | Permissions Guidance, OEM Battery Hints & Theme/A11y | Phase 3–5 / v1.1 | `VERIFIED` | `permissions/VaultPermissionChecker.kt`, `ui/theme/Theme.kt`, `ui/settings/SettingsScreen.kt` |
| `REQ-16` | Release Hardening, Signed Builds & Play Store Launch | Phase 5 / Release | `BLOCKED` | `app/build.gradle.kts`, `app/proguard-rules.pro`, `.github/workflows/android-ci.yml` |
| `REQ-17` | Per-Contact Call Lock (`CallScreeningService`) | V2 Post-Launch | `NOT STARTED` | — |

---

## Detailed Feature Specifications

### `REQ-01` — Calculator Disguise & Scientific Engine
- **Description:** App launches into a working basic/scientific calculator (portrait & landscape). Entering `MasterPIN` + `=` opens Real Vault; `DecoyPIN` + `=` opens Decoy Vault; long-pressing `=` opens Recovery Key reset.
- **Expected Behaviour:** Operator precedence, implicit multiplication (`2(3)`), `%`, `!` (up to `170`), `^` (right-associative), `√`, `sin`/`cos`/`tan` in real `DEG` or `RAD` mode, `ln`, `log`, `π`, `e`. Single-salt key derivation on `=` for 6–12 digit pure-digit strings.
- **Inputs / Outputs:** User button taps → formatted `Double` result or `EvalResult.Error` or vault unlock transition.
- **Dependencies:** `PinHasher`, `VaultKeyEnvelope`, `LockoutClock`.
- **Acceptance Criteria:** All calculator math tests pass; `extractCandidatePin` accepts only 6–12 pure-digit strings; `DEG`/`RAD` toggle updates trig evaluation; landscape layout renders cleanly.
- **Status:** `VERIFIED` (`CalculatorEngineTest`: 6/6 tests pass; Roborazzi screenshot captured for portrait & 1.3× font scale). Landscape layout screenshot not yet automated.

### `REQ-02` — Launcher Icon Disguise Switcher
- **Description:** Switch between 4 `<activity-alias>` entries (`.LauncherDefault`, `.LauncherCalculator`, `.LauncherNotes`, `.LauncherWeather`). Disclose disguise limitations in Settings and README.
- **Inputs / Outputs:** Selected `DisguiseAlias` → updates `vault_prefs.pb` and toggles `PackageManager.setComponentEnabledSetting(..., DONT_KILL_APP)` so exactly one alias is enabled.
- **Dependencies:** `AndroidManifest.xml` aliases, `EncryptedPrefsStore`.
- **Acceptance Criteria:** Only one launcher icon visible at a time; persists across app restart; Settings clearly notes Settings → Apps still reveals true identity.
- **Status:** `NEEDS TESTING` (implemented; launcher icon swap behavior varies by OEM launcher and needs physical-device validation).

### `REQ-03` — Dual Real / Decoy Isolated Vaults
- **Description:** Separate Master PIN and optional Decoy PIN open completely isolated vaults (`vault_real.db` vs `vault_decoy.db`, `vault_blobs_real/` vs `vault_blobs_decoy/`, independent 32-byte media keys).
- **Expected Behaviour:** In Decoy mode, App Lock and Call Lock tabs are hidden, and Settings hides Disguise, Biometrics, Intruder Logs, Backup/Restore, and Permissions controls. Master PIN and Decoy PIN cannot collide (enforced on setup, change, decoy creation, and recovery).
- **Inputs / Outputs:** Candidate PIN → `VaultMode.REAL`, `VaultMode.DECOY`, or failure.
- **Dependencies:** `VaultKeyEnvelope`, `VaultDatabase`, `SessionLockManager`.
- **Acceptance Criteria:** Real and Decoy DBs never share rows; Decoy cannot read Real blobs; Decoy Settings screenshot matches spec.
- **Status:** `VERIFIED` (`VaultDatabaseRobolectricTest`, `VaultKeyEnvelopeTest`, `settingsDecoyMode_screenshot`).

### `REQ-04` — Two-Factor Key Hierarchy & Recovery Key
- **Description:** No standalone vault PIN hash is stored. Vault key bundles (`dbPassphrase`, `mediaMasterKey`, Real-only `ECIES_P256` private key) are wrapped first with PBKDF2-HMAC-SHA256 (`600,000` iterations) key and second with Keystore-backed Tink `vaultWrapAead`. A 16-char (`XXXX-XXXX-XXXX-XXXX`) offline Recovery Key wraps a second copy of the Real bundle and rotates automatically after use.
- **Expected Behaviour:** Neither PIN alone nor Android Keystore alone can unwrap the vault. Changing Master PIN re-wraps the bundle in-place. Clipboard copy of Recovery Key sets `ClipDescription.EXTRA_IS_SENSITIVE` on API 33+.
- **Inputs / Outputs:** PIN/Recovery Key + salt + `vaultWrapAead` → `UnlockedVaultKeys` (zeroized on lock/background).
- **Dependencies:** `KeyHierarchyManager`, `PinHasher`, `VaultKeyEnvelope`, `SessionLockManager`.
- **Acceptance Criteria:** Wrong PIN, wrong AAD, or missing Keystore AEAD fails unwrap; recovery rotates key; RAM keys zeroized on lock.
- **Status:** `VERIFIED` (unit-tested in `VaultKeyEnvelopeTest` and `PinHasherTest`; **StrongBox** hardware key creation still requires physical-device verification).

### `REQ-05` — Monotonic Lockout & Quiet Failure Handling
- **Description:** Exponential lockout after repeated failed attempts (0–4: none; 5: 30 s; 6: 60 s; 7: 120 s; 8+: 300 s) using `SystemClock.elapsedRealtime()` + `Settings.Global.BOOT_COUNT`. Quiet failure mode on Calculator Gate (no warning banners flashing on disguise screen).
- **Inputs / Outputs:** Failed attempt count, boot count, elapsed ms → remaining lockout ms.
- **Dependencies:** `PinHasher`, `LockoutClock`, `EncryptedPrefsStore`.
- **Acceptance Criteria:** Wall-clock changes and reboots cannot bypass active lockout.
- **Status:** `VERIFIED` (`LockoutClockTest`: 3/3 tests pass; `PinHasherTest`).

### `REQ-06` — Encrypted Media & File Import/Export Vault
- **Description:** Zero-permission import via Android Photo Picker and SAF. Direct streaming via Tink `StreamingAead` (`AES256_GCM_HKDF_4KB`) into `vault_blobs_<mode>/<uuid>.enc` + encrypted JPEG thumbnail (`thumb_<uuid>.enc`). Locked-state background imports via `MediaImportWorker` use per-file random DEKs sealed with the Real vault's ECIES public key, flushed on next Real unlock. Safe unhide exports back to `MediaStore`.
- **Inputs / Outputs:** Content `Uri` + optional `folderId` → encrypted blob + `VaultItemEntity` + optional `MediaStore.createDeleteRequest()` `PendingIntent` (or leftover-originals warning dialog).
- **Dependencies:** `VaultStreamCipher`, `VaultKeyEnvelope`, `WorkManager`, `VaultItemDao`.
- **Acceptance Criteria:** Zero plaintext temp files; retry up to 3× on `IOException`; discreet completion notification; unhide cleans up vault row & blobs when `removeFromVault = true`; leftover-originals warning shown when OEM picker blocks deletion.
- **Status:** `NEEDS TESTING` (code complete; note minor debt: `MediaImportManager.importUri` relies on `cleanupOrphanBlobs()` if DB insert fails; physical-device `adb shell` cache leak check & locked-state WorkManager E2E test pending).

### `REQ-07` — Zero-Leak In-App Image, Video/Audio & PDF Viewers
- **Description:** View decrypted images via Coil 3 (`diskCache(null)` + `CachePolicy.DISABLED`), play/scrub video & audio via Media3 `ExoPlayer` with `EncryptedMediaDataSource` (Tink `SeekableByteChannel`), and render PDFs via `EncryptedPdfViewerDialog` (`PdfRenderer` + `StorageManager.openProxyFileDescriptor`).
- **Inputs / Outputs:** `blobFileName` + `VaultStreamCipher` → RAM bitmap / streaming playback / rendered PDF page bitmap.
- **Dependencies:** `VaultStreamCipher`, Coil 3, Media3, `StorageManager`.
- **Acceptance Criteria:** 100 MB encrypted video scrubs smoothly with zero plaintext temp files; multi-page PDF navigates forward/back and recycles bitmaps; images capped at 32 MB RAM decode.
- **Status:** `NEEDS TESTING` (implemented; physical-device 100 MB video scrubbing, PDF rendering, and `adb shell` zero-plaintext check pending).

### `REQ-08` — Secret Notes, Folders, Multi-Select & 30-Day Trash
- **Description:** Encrypted text notes in `secret_notes`, user albums in `vault_folders`, 30-day Recycle Bin (`trashedAtMillis` + `TrashPurgeWorker`), and long-press multi-select to Move to Folder or bulk Trash.
- **Inputs / Outputs:** CRUD operations on `VaultFolderDao`, `VaultItemDao`, `SecretNoteDao`.
- **Dependencies:** `VaultDatabase`, `TrashPurgeWorker`.
- **Acceptance Criteria:** Folder deletion sets item `folderId = NULL` (`SET NULL` FK); trash restores or permanently deletes blobs; expired trashed items (>30 days) auto-purge.
- **Known Gap:** `TrashPurgeWorker` exits early when vault is locked (`activeSessionOrNull() == null`) and `MainActivity` does not run an expired-trash purge on unlock — so expired items may linger if the 24h worker never fires while unlocked.
- **Status:** `PARTIALLY COMPLETED` (core CRUD & DB lifecycle tested in `VaultDatabaseRobolectricTest`; unlock-time trash purge gap tracked as `TASK-005`).

### `REQ-09` — Real-Time App Locker & Re-Lock Policies
- **Description:** `AppLockMonitorService` (`specialUse` foreground service) polls `UsageStatsManager` every `500 ms` while screen is ON (idle `1500 ms` when disabled/empty), pauses on `ACTION_SCREEN_OFF`, and launches `FLAG_SECURE` `AppLockOverlayActivity`. Supports `IMMEDIATE`, `SCREEN_OFF`, `ONE_MINUTE`, `FIVE_MINUTES`. Includes `LruCache` icons, search, locked-only filter, Back-to-Home, and reboot recovery (`VaultBootReceiver`).
- **Inputs / Outputs:** Installed app list & toggle → `locked_apps` table + `lockedPackagesSnapshot` in `vault_prefs.pb`.
- **Dependencies:** `PACKAGE_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`.
- **Acceptance Criteria:** `<500 ms` lock latency on 2+ OEMs; Back button cannot bypass; 0% idle screen-off drain; survives reboot.
- **Status:** `NEEDS TESTING` (`AppLockDecisionEngineTest`: 5/5 tests pass; physical-device OEM latency, battery, and reboot tests pending).

### `REQ-10` — Class 3 Biometric Binding & Invalidation
- **Description:** Optional `BIOMETRIC_STRONG` unlock for App Lock and Call Lock bound to Keystore key `vaultshield_biometric_bound_key` with `setUserAuthenticationRequired(true)` and `setInvalidatedByBiometricEnrollment(true)`.
- **Expected Behaviour:** Enrolling a new fingerprint/face throws `KeyPermanentlyInvalidatedException`, automatically disables `biometricEnabled`, sets `biometricInvalidatedNotice = true`, and forces PIN entry. Settings displays a shared-device warning dialog before enabling.
- **Status:** `NEEDS TESTING` (implemented; hardware biometric enrollment invalidation must be verified on a physical device).

### `REQ-11` — Incoming Call Locker (All Calls) & Live Preview
- **Description:** `IncomingCallReceiver` listens to `PHONE_STATE` (`READ_PHONE_STATE` only — zero `READ_CALL_LOG`/`READ_CONTACTS`). Attaches full-screen `TYPE_APPLICATION_OVERLAY` hiding caller ID during `RINGING`. Always dismisses on `OFFHOOK`/`IDLE` (emergency-safe). Includes Live Preview simulator in `CallLockScreen`.
- **Inputs / Outputs:** `PHONE_STATE` broadcast → show/dismiss overlay; PIN or Biometric unlock dismisses overlay.
- **Dependencies:** `READ_PHONE_STATE`, `SYSTEM_ALERT_WINDOW`, `CallLockDecisionEngine`, `CallLockBiometricActivity`.
- **Acceptance Criteria:** Verified over real incoming calls (locked, unlocked, missed, answered) on OEM dialers without stuck overlays.
- **Known Gaps:** `CallLockOverlayManager` does not trigger Intruder Selfie capture on 3rd failed PIN attempt, does not support Pattern unlock, and uses an untracked `CoroutineScope(Dispatchers.Main)` (`TASK-003`, `TASK-008`).
- **Status:** `PARTIALLY COMPLETED` (`CallLockDecisionEngineTest`: 4/4 tests pass; gaps & physical-device dialer QA pending).

### `REQ-12` — Optional CameraX Intruder Selfie & Logs
- **Description:** When explicitly enabled (requests `CAMERA` only on toggle ON), captures headless front-camera JPEG after every 3 consecutive failed attempts. When locked, seals per-file key using Real vault's ECIES public key into `vault_intruder_blobs/` and queues `PendingIntruderLog` in `vault_prefs.pb`, flushed on next Real unlock.
- **Known Gap:** Triggered in `MainActivity` (Calculator Gate) and `AppLockOverlayActivity`, but **not** wired into `CallLockOverlayManager` (`TASK-003`).
- **Status:** `PARTIALLY COMPLETED` (code implemented for 2 of 3 surfaces; physical camera test pending).

### `REQ-13` — Streaming `.pvault` v2 Backup, Verify & Atomic Restore
- **Description:** SAF-based passphrase-encrypted streaming archive using Tink `AesGcmHkdfStreaming` (`AES256_GCM_HKDF_4KB`), `≥12` char passphrase, `≥600,000` PBKDF2 iterations, 5 MB manifest cap, path-traversal guards, **Verify Backup**, last-backup timestamp, data-loss warning, confirmation dialog, atomic Room tx with blob rollback, media duplicate skipping by `blobFileName`, and orphan `.enc` cleanup.
- **Known Gaps:**
  - `VaultBackupItem` omits `thumbFileName` (thumbnails are lost on restore).
  - Notes and folders have no dedup key on restore (re-restoring the same backup creates duplicate notes/folders).
  - `verifyBackup()` does not zeroize its read buffer `buf` in a `finally` block.
  - `exportBackup()` silently omits missing blob files while keeping their metadata in the manifest.
- **Status:** `PARTIALLY COMPLETED` (`EncryptedBackupManagerTest`: 7/7 tests pass; gaps tracked as `TASK-006`).

### `REQ-14` — Corrupted Preferences Safe Recovery
- **Description:** `EncryptedPrefsStore` exposes `PrefsLoadState.Corrupted` rather than silently overwriting damaged `vault_prefs.pb`. Redundant `vault_keys_shadow.pb` stores wrapped envelopes so users can restore keys explicitly or type `RESET` to start fresh.
- **Status:** `NEEDS TESTING` (implemented + screenshot test; needs Robolectric test confirming `DataStore` instance recovers cleanly after deleting `vault_prefs.pb` and calling `updateData`, tracked as `TASK-004`).

### `REQ-15` — Permissions Guidance, OEM Battery Hints & Theme/A11y
- **Description:** Centralized `VaultPermissionChecker` checking Usage Access, Overlay, Phone State, Notifications, Camera, and Battery status; OEM-specific guides for Xiaomi/HyperOS, Oppo/Realme/OnePlus, Vivo/iQOO, and Samsung One UI. Material 3 *Calm Focus* palette with `SYSTEM`/`LIGHT`/`DARK`, tabular numerals, `contentDescription`, and `1.3×` font-scale checks.
- **Status:** `VERIFIED` (code complete; Roborazzi tests include `1.3×` font-scale checks; physical TalkBack & OEM settings navigation check recommended in QA matrix).

### `REQ-16` — Release Hardening, Signed Builds & Play Store Launch
- **Description:** R8 minification & resource shrinking (`proguard-rules.pro`), GitHub Actions signed release APK/AAB pipeline, Play Console FGS `specialUse` declaration video, transparent store listing, and closed testing track.
- **Status:** `BLOCKED` (R8 rules and CI workflow exist; GitHub Actions skips signed release builds because `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` secrets are not configured, and Play Store submission requires owner account + physical QA).

### `REQ-17` — Per-Contact Call Lock (`CallScreeningService`)
- **Description:** Post-launch V2 feature using Android `CallScreeningService` + Contact Picker (still zero `READ_CALL_LOG` / `READ_CONTACTS`) to lock calls only from chosen contacts.
- **Status:** `NOT STARTED` (explicitly deferred to V2 post-launch in original blueprint).
