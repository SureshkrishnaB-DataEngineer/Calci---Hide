# VaultShield Privacy Policy

**Effective Date:** December 23, 2026  
**Package:** `io.github.sureshkrishnab.vaultshield`  
**Contact:** Open an issue in the repository where you obtained VaultShield.

## 1. 100% Offline Guarantee

VaultShield does **not** request the `INTERNET` permission and cannot connect to the internet. We do **not** run servers, analytics, advertising SDKs, crash reporters, telemetry, or cloud sync.

## 2. Data Stored Locally on Your Device

Everything you put into VaultShield remains strictly inside your device's private encrypted app storage:

- **Vault Media, Documents & Audio:** Encrypted using Google Tink `StreamingAead` (`AES256_GCM_HKDF_4KB`) with per-vault random keys inside isolated directories (`vault_blobs_real/` and `vault_blobs_decoy/`).
- **Notes, Folders, Metadata, Locked Apps & Intruder Logs:** Encrypted inside SQLCipher Room databases (`vault_real.db` and `vault_decoy.db`).
- **App Settings & Wrapped Key Envelopes:** Encrypted inside `vault_prefs.pb` (and redundant `vault_keys_shadow.pb`) using an Android Keystore-protected Tink AEAD keyset. Your PIN is never stored in plaintext or as a standalone hash.
- **Intruder Selfies (Optional):** Only captured when you explicitly enable **Intruder Selfie** and grant `CAMERA` permission, triggered every 3 consecutive failed attempts. Photos are encrypted immediately using hybrid public-key encryption and never written as plaintext to the Gallery.
- **Encrypted Backups (Optional):** Exported `.pvault` v2 archives are created only when you tap **Export** and choose a destination via Android's Storage Access Framework (SAF). Backups are encrypted with your passphrase (minimum 12 characters, PBKDF2-HMAC-SHA256 with at least 600,000 iterations) and Tink `AesGcmHkdfStreaming`.

## 3. Permissions We Request (and Why)

| Permission | Why It Is Needed | Can You Deny It? |
| --- | --- | --- |
| `PACKAGE_USAGE_STATS` (Usage Access) | Lets App Lock detect when a selected app opens. No usage history is stored or sent anywhere. | Yes — only needed for App Lock |
| `SYSTEM_ALERT_WINDOW` (Display Over Other Apps) | Lets Call Lock display a privacy overlay over incoming calls. | Yes — only needed for Call Lock |
| `READ_PHONE_STATE` | Detects call state changes (`RINGING`, `OFFHOOK`, `IDLE`). VaultShield does **not** read call logs or phone numbers. | Yes — only needed for Call Lock |
| `CAMERA` | Captures an optional encrypted selfie after repeated failed unlock attempts. | Yes — only needed for Intruder Selfie |
| `POST_NOTIFICATIONS` | Shows discreet status notifications for background imports. | Yes |
| `USE_BIOMETRIC` | Enables optional Class 3 biometric unlock for App Lock and Call Lock. Biometric data stays in Android's hardware keystore. | Yes |
| Shizuku IPC (optional) | If you install Shizuku and grant permission inside the **Hide** tab, VaultShield asks Shizuku to disable/enable user-selected apps locally (`pm disable-user` / `pm enable --user 0`). VaultShield never reads app data or sends anything off-device. | Yes — only needed for Hide Apps |

VaultShield does **not** request `INTERNET`, `READ_CALL_LOG`, `READ_CONTACTS`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`, or `BIND_ACCESSIBILITY_SERVICE`.

## 4. Disguise & Security Limitations

- Launcher icon disguise changes only the launcher icon and label; Android Settings → Apps, package identifiers, and system prompts still disclose the app.
- Uninstalling the app, clearing app data, or losing both your Master PIN and offline Recovery Key permanently removes access to locally stored vault data unless you hold an external `.pvault` backup.
- VaultShield uses Android's `FLAG_SECURE` to block screenshots and Recents previews inside the app, and binds biometric unlock to a Keystore key invalidated when new biometrics are enrolled.

## 5. Data Deletion

Because all data lives locally on your device, you can delete individual items permanently via **Vault → Trash → Delete Forever**, clear intruder logs in **Settings → View Intruder Logs → Clear All**, or erase everything by clearing app data or uninstalling VaultShield.
