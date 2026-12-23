# VaultShield (Calculator Hide)

**100% offline Android privacy vault** disguised as a working scientific calculator. Built with Kotlin, Jetpack Compose, Material 3, Room + SQLCipher, and Google Tink (`AES256_GCM_HKDF_4KB` & `ECIES_P256`).

> **Zero Network Permission:** VaultShield does **not** request `INTERNET`. Nothing ever leaves your device unless you explicitly export an encrypted `.pvault` backup or unhide a file.

## Features (v1.2.0)

- **Real App Hiding Inside Calculator (Shizuku, No Root, 100% Offline)**
  - Uses Shizuku (`dev.rikka.shizuku` 13.1.5) via an AIDL `UserService` running `pm disable-user --user 0` / `pm enable --user 0` with strict package-name validation and zero shell interpolation.
  - Genuinely removes selected apps from the home screen and app drawer while keeping 100% of app data and logins.
  - Open hidden apps directly from the **Hide** tab (Real vault only — completely absent in **Decoy** mode).
  - Auto re-hides temporarily opened apps when you leave them (after a 5 s launch grace), turn the screen off, or tap **Lock Vault**.
  - Protects VaultShield, Shizuku, the default launcher, and critical Android packages from being hidden, and provides a copyable emergency recovery command (`adb shell pm enable --user 0 <package>`).
  - *Note:* Requires one-time Shizuku setup via Wireless Debugging (Android 11+); on non-rooted phones Shizuku must be restarted after reboot.
- **Working Calculator Disguise (`DEG` / `RAD` + Landscape)**
  - Evaluates arithmetic, powers, factorials, logarithms, percentages, and trig in both degrees and radians.
  - Enter your 6–12 digit **Master PIN** + `=` to unlock the real vault; enter an optional **Decoy PIN** + `=` to open an isolated decoy vault.
  - Long-press `=` to enter your 16-character offline Recovery Key (automatically rotated after each use).
  - Quiet lockout: failed-attempt cooldowns are enforced via a monotonic reboot-aware clock (`elapsedRealtime()` + `BOOT_COUNT`) without flashing warnings on the calculator screen.
- **Two-Factor Cryptographic Key Hierarchy**
  - Vault keys (SQLCipher DB passphrase, per-vault media key, and Real-vault Tink ECIES private key) are wrapped first with a PBKDF2-HMAC-SHA256 (`600,000` iterations) key derived from your PIN and second with an Android Keystore key (`StrongBox` preferred, TEE fallback).
  - Neither the PIN alone nor Android Keystore alone can unlock the vault.
  - Locked-state background imports (`MediaImportWorker`) and intruder selfies seal per-file keys to the Real vault's ECIES public key and are unsealed on the next Real vault unlock.
- **Strict Real vs. Decoy Isolation**
  - Separate SQLCipher databases (`vault_real.db` / `vault_decoy.db`), separate blob directories (`vault_blobs_real/` / `vault_blobs_decoy/`), and independent media encryption keys.
  - In Decoy mode, Hide Apps, App Lock, Call Lock, Disguise, Biometrics, Intruder Logs, Backup/Restore, and Permissions controls are hidden.
- **Zero-Temp-File Vault**
  - Photos, videos, audio, and documents stream directly through Tink `StreamingAead`.
  - In-app PDF viewer (`PdfRenderer` + `StorageManager.openProxyFileDescriptor`) renders encrypted PDFs without writing plaintext to disk.
  - Long-press multi-select to move items between folders or send multiple items to the 30-day Recycle Bin.
  - Clear warning and 1-tap Gallery shortcut whenever Android's Photo Picker cannot auto-delete original copies.
- **App Lock & Incoming Call Lock**
  - Class 3 Biometric authentication bound to a Keystore key with `setInvalidatedByBiometricEnrollment(true)` (auto-disables if a new fingerprint/face is added on a shared device).
  - Interactive 3×3 drag-pattern setup for App Lock.
  - Incoming call overlay hides caller ID during `RINGING` and clears immediately on `OFFHOOK`/`IDLE`.
- **Streaming Encrypted Backup (`.pvault` v2)**
  - Constant 4 KB segment memory via Tink `AesGcmHkdfStreaming` (`AES256_GCM_HKDF_4KB`).
  - Minimum 12-character passphrase and `600,000` PBKDF2 iterations.
  - Includes **Verify Backup**, last-backup timestamp, duplicate skipping, atomic Room transactions with blob rollback, and automatic orphan `.enc` cleanup.
- **Corrupted Settings Safe Recovery**
  - Redundant shadow backup of wrapped key envelopes (`vault_keys_shadow.pb`) and an explicit recovery screen if `vault_prefs.pb` cannot be decrypted (never silently wipes keys).
- **Launcher Icon Disguise**
  - Switch between VaultShield, Calculator, Notes, and Weather icons.
  - *Disguise limit:* Android Settings → Apps, package name, app info, and system permission dialogs can still reveal the app's true identity.

## Important Data-Loss Warning

Because VaultShield has no cloud accounts or servers:
1. **Uninstalling the app or clearing app data permanently deletes your encrypted vault** unless you keep an exported `.pvault` backup.
2. **Losing both your Master PIN and offline Recovery Key permanently locks you out of your vault.**

## Permissions Used (Minimum Needed)

VaultShield intentionally avoids `INTERNET`, `READ_CALL_LOG`, `READ_CONTACTS`, `READ_MEDIA_*`, `MANAGE_EXTERNAL_STORAGE`, `BIND_ACCESSIBILITY_SERVICE`, and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

| Permission | Purpose (Optional unless noted) |
| --- | --- |
| `PACKAGE_USAGE_STATS` | App Lock foreground detection |
| `SYSTEM_ALERT_WINDOW` | Incoming Call Lock overlay |
| `READ_PHONE_STATE` | Detecting `RINGING` / `OFFHOOK` / `IDLE` for Call Lock |
| `CAMERA` | Optional intruder selfie after 3 failed PIN attempts |
| `POST_NOTIFICATIONS` | Discreet background import status notifications |
| `USE_BIOMETRIC` | Optional Class 3 biometric unlock |

## Building from Source

Requires JDK 17+, Android SDK (`compileSdk = 36`, `build-tools;35.0.0`), and Gradle 8.11.1+.

```bash
gradle testDebugUnitTest lintDebug assembleDebug
```

For a signed release build, provide `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` via environment variables (never commit keystores or secrets):

```bash
KEYSTORE_PATH=/path/to/release.jks \
KEYSTORE_PASSWORD=[HIDDEN] \
KEY_ALIAS=vaultshield \
KEY_PASSWORD=[HIDDEN] \
gradle assembleRelease bundleRelease
```

## Privacy & Security

See [PRIVACY_POLICY.md](PRIVACY_POLICY.md) for full details on offline data handling and permissions.

## Verification Scope Notes

Automated unit, Robolectric, Roborazzi screenshot, Lint, and signed build checks run in CI. Hardware-dependent behaviors—such as Call Lock over OEM dialers/status bars, StrongBox & biometric re-enrollment invalidation, R8 runtime reflection, `<500 ms` App Lock response, and multi-GB backup memory usage—should be validated on physical Android devices.
