# Decision Log (ADRs) — VaultShield

Records significant technical and architectural decisions, alternatives considered, rationale, and consequences.

---

### `ADR-001` — 100% Offline, Zero-Permission-Bloat Architecture
- **Date:** 2026-12-22 (Blueprint `69a1032`)
- **Problem:** Privacy vault apps frequently face Play Store rejections for restricted permissions (`READ_CALL_LOG`, `READ_CONTACTS`, `MANAGE_EXTERNAL_STORAGE`, `READ_MEDIA_*`, `BIND_ACCESSIBILITY_SERVICE`) and user distrust of cloud uploads.
- **Alternatives:** (a) Cloud-synced account vault; (b) Full storage permissions + Accessibility Service; (c) Zero `INTERNET` + Photo Picker/SAF + `UsageStatsManager` + `READ_PHONE_STATE`.
- **Selected Approach:** Option (c) — strictly offline with minimum Play-Store-safe permissions.
- **Reason:** Eliminates server cost, cloud data-breach risk, and restricted-permission Play Store rejections.
- **Consequences:** Uninstall/lost-PIN causes permanent data loss unless user keeps `.pvault` backups; Photo Picker may leave originals behind on some OEMs (mitigated with leftover-originals warning dialog).

### `ADR-002` — Application ID `io.github.sureshkrishnab.vaultshield`
- **Date:** 2026-12-23 (PR #1 `b62a88f`)
- **Problem:** Original PDF blueprint had a placeholder `[com.yourpackage.vaultshield]`.
- **Alternatives:** Placeholder ID vs. GitHub reverse-DNS namespace.
- **Selected Approach:** `io.github.sureshkrishnab.vaultshield` (debug suffix `.debug`).
- **Reason:** Globally unique reverse-DNS tied to the repository owner.
- **Consequences:** Must be kept immutable once published to Google Play.

### `ADR-003` — Tink + Jetpack DataStore Instead of `androidx.security:security-crypto`
- **Date:** 2026-12-23 (PR #1 `b62a88f`)
- **Problem:** `EncryptedSharedPreferences` / `security-crypto` is deprecated.
- **Alternatives:** `security-crypto` vs. Tink `Aead` + `StreamingAead` + Jetpack DataStore.
- **Selected Approach:** Google Tink `1.21.0` + DataStore `1.1.7`.
- **Reason:** Actively maintained, modern AEAD + 4 KB streaming encryption without temp files.
- **Consequences:** Custom `Serializer<VaultPrefsData>` required; R8 keep rules needed for Tink protobuf lite.

### `ADR-004` — Two-Factor `VaultKeyEnvelope` & Split Tink Keysets (S1)
- **Date:** 2026-12-23 (PR #3 `12b0d55`)
- **Problem:** Wrapping vault keys solely with Android Keystore allows a root/code-as-app attacker to decrypt vaults without the PIN; storing a separate PIN hash leaks verification oracle state.
- **Alternatives:** (a) Keystore-only wrapping + separate PIN hash; (b) PIN-only wrapping; (c) Two-factor wrapping (PIN-derived inner AES-256-GCM + Keystore outer `vaultWrapAead`) with no stored vault PIN hash, plus `ECIES_P256` hybrid public key for locked-state imports/selfies.
- **Selected Approach:** Option (c).
- **Reason:** Neither Keystore alone nor PIN alone can decrypt the vault. Background locked-state operations only hold the public key.
- **Consequences:** Higher CPU cost on unlock (`600,000` PBKDF2 iterations); mitigated by single shared salt between Real and Decoy envelopes (U1).

### `ADR-005` — Strict Real vs. Decoy Storage & Key Isolation (S3)
- **Date:** 2026-12-23 (PR #3 `12b0d55`)
- **Problem:** Blueprint originally referenced a shared `filesDir/vault_blobs/` directory. Shared blob directory or shared media keys weakens plausible deniability and isolation.
- **Alternatives:** Shared blob folder vs. separate `vault_blobs_real/` and `vault_blobs_decoy/` with independent media keys and hidden Decoy Settings tabs.
- **Selected Approach:** Complete separation of DBs, blob directories, media keys, `ActiveVaultSession`, and Decoy UI tabs.
- **Reason:** Prevents cross-vault decryption or metadata leakage in Decoy mode.
- **Consequences:** Minor extra wiring in `VaultShieldApplication.openVault()`; Decoy mode hides App Lock, Call Lock, Disguise, Biometrics, Intruder Logs, Backup, and Permissions.

### `ADR-006` — `.pvault` v2 Streaming Archive Format (S2/S8)
- **Date:** 2026-12-23 (PR #3 `12b0d55`)
- **Problem:** Buffering entire archives in RAM causes `OutOfMemoryError` on multi-GB vaults; weak passphrases/low KDF iterations weaken offline resistance.
- **Alternatives:** In-memory ZIP/AES vs. Tink `AesGcmHkdfStreaming` (`AES256_GCM_HKDF_4KB`) with `≥12` char passphrase & `≥600,000` PBKDF2 iterations.
- **Selected Approach:** `.pvault` v2 streaming format with 5 MB manifest cap, atomic Room restore transaction, and blob rollback.
- **Reason:** Constant 4 KB segment memory, authenticated chunks, strong offline brute-force resistance.
- **Consequences:** Incompatible with v1 backups (rejected by `version == 2` check).

### `ADR-007` — Non-Destructive Corrupted Prefs Recovery + Shadow Key Backup (S5)
- **Date:** 2026-12-23 (PR #3 `12b0d55`)
- **Problem:** Auto-resetting a corrupted DataStore silently destroys wrapped vault keys and permanently orphans encrypted blobs.
- **Alternatives:** `ReplaceFileCorruptionHandler` (destructive) vs. `PrefsLoadState.Corrupted` + `vault_keys_shadow.pb` + explicit `RESET` typing gate.
- **Selected Approach:** Non-destructive recovery screen with shadow key restore.
- **Reason:** Protects user data against transient corruption or crashes.
- **Consequences:** Requires verifying `DataStore` re-initialization behavior after deleting `vault_prefs.pb` (`TASK-004`).

### `ADR-008` — Monotonic Reboot-Aware `LockoutClock` & OWASP 600k PBKDF2 (S6)
- **Date:** 2026-12-23 (PR #3 `12b0d55`)
- **Problem:** Wall-clock lockouts can be bypassed by changing the system date or rebooting; 210k iterations (original PDF) is below OWASP's 600k PBKDF2-HMAC-SHA256 recommendation.
- **Alternatives:** `System.currentTimeMillis()` vs. `SystemClock.elapsedRealtime()` + `Settings.Global.BOOT_COUNT`.
- **Selected Approach:** `LockoutClock` + `600,000` iterations + `6–12` digit PINs.
- **Reason:** Prevents trivial lockout bypass and strengthens brute-force resistance.
- **Consequences:** Slightly slower unlock (~hundreds of ms on mid-range phones); must be validated on low-end devices.

### `ADR-009` — Proxy-FD In-App PDF Viewer (`EncryptedPdfViewer`) (F3)
- **Date:** 2026-12-23 (PR #3 `12b0d55`)
- **Problem:** Android's `PdfRenderer` requires a `ParcelFileDescriptor`, tempting apps to write decrypted temp PDFs to cache.
- **Alternatives:** Temp file in `cacheDir` vs. `StorageManager.openProxyFileDescriptor` over Tink `SeekableByteChannel`.
- **Selected Approach:** Proxy FD + dedicated `HandlerThread("VaultPdfProxy")` feeding `PdfRenderer`.
- **Reason:** Maintains strict zero-plaintext-on-disk guarantee.
- **Consequences:** Requires physical-device testing across OEM Android versions for `openProxyFileDescriptor` quirks.

### `ADR-010` — GitHub-Centric Permanent Documentation System
- **Date:** 2026-12-23 (Phase 7)
- **Problem:** Relying on conversation history loses project context across AI models, accounts, and long pauses.
- **Alternatives:** Ad-hoc README notes vs. structured 15-file documentation system inside GitHub.
- **Selected Approach:** Permanent docs (`AGENTS.md`, `SESSION_HANDOFF.md`, etc.) maintained alongside code commits.
- **Reason:** Enables seamless takeover by any developer or AI agent with zero prior conversation context.
- **Consequences:** Every meaningful change must update affected docs in the same logical commit.

### `ADR-011` — Eager SQLCipher Open Verification & Non-Destructive `v1.0.x → v1.1.0` Recovery
- **Date:** 2026-12-23 (Phase 7)
- **Problem:** `v1.1.0` changed `PREFS_AAD` from `"vaultshield_prefs_v1"` to `"vaultshield_prefs_v2"` with no fallback and dropped legacy DB key fields. Upgrading forced users to reset prefs while leaving `vault_real.db` encrypted with the old key, causing `SQLiteNotADatabaseException (code 26)` on `SELECT COUNT(*) FROM sqlite_schema;`. Decoy rotation also deleted only `.db` without sidecars, and lazy Room opens crashed Compose collectors.
- **Alternatives:** (a) Delete/recreate DB automatically on code 26 (unacceptable data loss); (b) Suppress the exception; (c) Dual-AAD `v2→v1` prefs decryption, seamless DB key migration preserving the original SQLCipher key, eager verified open (`openAndVerifyEncrypted`), read-only header diagnostics, backup-first sidecar archival (`recovery_backups/`), and `DatabaseErrorRecoveryScreen`.
- **Selected Approach:** Option (c).
- **Reason:** Zero data loss, preserves existing encrypted databases, fixes both the root upgrade break and stale sidecar hazards, and surfaces actionable safe diagnostics without logging keys.
- **Consequences:** Legacy `v1.0.x` fields remain in `VaultPrefsData` solely for read-only migration until cleared after upgrade. Physical-device testing with real `libsqlcipher.so` is still required.
