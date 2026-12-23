# VaultShield (Calculator Hide)

**100% offline Android privacy vault** disguised as a working scientific calculator. Built with Kotlin, Jetpack Compose, Material 3, Room + SQLCipher, and Google Tink (`AES256_GCM_HKDF_4KB` & `ECIES_P256`).

> **Zero Network Permission:** VaultShield does **not** request `INTERNET`. Nothing ever leaves your device unless you explicitly export an encrypted `.pvault` backup or unhide a file.

- **Package / Application ID:** `io.github.sureshkrishnab.vaultshield` (debug suffix: `.debug`)
- **Current Version:** `1.3.0` (`versionCode = 5`)
- **Platform:** Native Android 10–16 (`minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`)
- **Repository:** `https://github.com/SureshkrishnaB-DataEngineer/Calci---Hide`

## Main Features (v1.3.0)

- **Real App Hiding Inside Calculator — Easy Guided Setup (Shizuku, No Root, 100% Offline)**
  - **Guided 3-Step Setup Wizard** inside the **Hide** tab with progress bar & auto-checkmarks: **1. Install Shizuku** (1-tap Play Store / official page shortcut), **2. Start Shizuku** (1-tap **Developer Options**, **About Phone**, and **Open Shizuku** shortcuts), **3. Allow Hide Apps** (1-tap permission prompt).
  - **Post-Reboot Quick Restart Card:** Remembers completed setup (`shizukuSetupCompletedOnce`) and shows a compact 10-second restart card after a phone reboot.
  - **Android 15+ Zero-App Option:** Shows a built-in **Private Space** shortcut (`Settings → Security`) on API 35+ devices for users who want zero extra downloads.
  - Uses Shizuku (`dev.rikka.shizuku:api/provider:13.1.5`) via an AIDL `UserService` (`IAppHideService.aidl`) running `pm disable-user --user 0` / `pm enable --user 0` with strict package-name regex validation and argument arrays.
  - Genuinely removes selected apps from the home screen & app drawer while preserving 100% of app data and logins; includes a **1-tap Unhide All** dialog and copyable emergency recovery command (`adb shell pm enable --user 0 <package>`).
  - Auto re-hides temporarily opened apps when leaving them (after a 5 s launch grace), on `ACTION_SCREEN_OFF`, or when tapping **Lock Vault**.
  - **Hide** tab is Real vault only — completely absent in **Decoy** mode.
- **Working Calculator Disguise (`DEG` / `RAD` + Landscape)**
  - Evaluates arithmetic, powers, factorials, logarithms, percentages, and trig in both degrees and radians.
  - Enter your 6–12 digit **Master PIN** + `=` to unlock the real vault; enter an optional **Decoy PIN** + `=` to open an isolated decoy vault.
  - Long-press `=` to enter your 16-character offline Recovery Key (automatically rotated after each use).
  - Quiet lockout enforced via a monotonic reboot-aware clock (`elapsedRealtime()` + `BOOT_COUNT`).
- **Two-Factor Cryptographic Key Hierarchy**
  - Vault keys (SQLCipher DB passphrase, per-vault media key, and Real-vault Tink ECIES private key) are wrapped first with a PBKDF2-HMAC-SHA256 (`600,000` iterations) key derived from your PIN and second with an Android Keystore key (`StrongBox` preferred, TEE fallback).
  - Locked-state background imports (`MediaImportWorker`) and intruder selfies seal per-file keys to the Real vault's ECIES public key and are unsealed on the next Real vault unlock.
- **Strict Real vs. Decoy Isolation**
  - Separate SQLCipher databases (`vault_real.db` / `vault_decoy.db`), separate blob directories (`vault_blobs_real/` / `vault_blobs_decoy/`), and independent media encryption keys.
  - In Decoy mode, Hide Apps, App Lock, Call Lock, Disguise, Biometrics, Intruder Logs, Backup/Restore, and Permissions controls are hidden.
- **Zero-Temp-File Vault**
  - Photos, videos, audio, and documents stream directly through Tink `StreamingAead`.
  - In-memory Coil 3 image viewer (disk cache disabled) and Media3 ExoPlayer with custom Tink `SeekableByteChannel` `DataSource`.
  - In-app PDF viewer (`PdfRenderer` + `StorageManager.openProxyFileDescriptor`) renders encrypted PDFs without writing plaintext to disk.
  - Encrypted Secret Notes, custom folders, 30-day Recycle Bin, long-press multi-select (Move to Folder / bulk Trash), and safe unhide back to `MediaStore`.
  - Leftover-originals warning and 1-tap Gallery shortcut whenever Android's Photo Picker cannot auto-delete original copies.
- **Real-Time App Lock & Incoming Call Lock**
  - `UsageStatsManager` polling (`500 ms`) while screen is ON, paused immediately on `ACTION_SCREEN_OFF`.
  - Class 3 Biometric authentication bound to a Keystore key with `setInvalidatedByBiometricEnrollment(true)`.
  - Interactive 3×3 drag-pattern setup for App Lock; configurable re-lock policies (`Immediate`, `On Screen Off`, `After 1 min`, `After 5 min`).
  - Incoming call overlay hides caller ID during `RINGING` and clears immediately on `OFFHOOK`/`IDLE` (includes Live Preview simulator).
- **Streaming Encrypted Backup (`.pvault` v2)**
  - Constant 4 KB segment memory via Tink `AesGcmHkdfStreaming` (`AES256_GCM_HKDF_4KB`).
  - Minimum 12-character passphrase and `600,000` PBKDF2 iterations.
  - Includes **Verify Backup**, last-backup timestamp, duplicate skipping for media items, atomic Room transactions with blob rollback, and automatic orphan `.enc` cleanup.
- **Corrupted Settings & Database Safe Recovery**
  - Redundant shadow backup of wrapped key envelopes (`vault_keys_shadow.pb`) and an explicit recovery screen if `vault_prefs.pb` cannot be decrypted (never silently wipes keys).
  - Non-destructive `v1.0.x → v1.1.0` settings migration preserves existing SQLCipher database keys across upgrades.
  - Eager SQLCipher open verification with `DatabaseErrorRecoveryScreen` and verified backups under `recovery_backups/` prevents data loss or crashes if a database key mismatch (`SQLiteNotADatabaseException` code 26) or stale sidecar file occurs.
- **Launcher Icon Disguise**
  - Switch between VaultShield, Calculator, Notes, and Weather `<activity-alias>` launcher icons.
  - *Disguise limit:* Android Settings → Apps, package name, app info, and system permission dialogs can still reveal the app's true identity.

See [REQUIREMENTS.md](REQUIREMENTS.md) for the full feature-by-feature specification and status.

## Technology Stack

| Layer | Technology | Version |
| --- | --- | --- |
| Language & Build | Kotlin, AGP, KSP, Gradle | `2.1.21`, `8.9.3`, `2.1.21-2.0.2`, `8.11.1` |
| UI | Jetpack Compose + Material 3 | Compose BOM `2025.05.00` |
| Encrypted DB | Room + SQLCipher | `2.7.1` / `4.20.0` |
| Crypto & Settings | Google Tink + Jetpack DataStore | `1.21.0` / `1.1.7` |
| Biometrics | AndroidX Biometric (`BIOMETRIC_STRONG`) | `1.1.0` |
| Media Viewers | Media3 ExoPlayer, Coil 3, Android `PdfRenderer` | `1.6.1`, `3.1.0`, Platform API |
| Background Work | WorkManager | `2.10.2` |
| Intruder Selfie | CameraX (`core`, `camera2`, `lifecycle`) | `1.5.0` |
| Serialization | `kotlinx-serialization-json` | `1.8.1` |
| App Hiding IPC (optional) | Shizuku (`dev.rikka.shizuku:api` / `provider`) | `13.1.5` |
| Testing | JUnit 4, Robolectric, Roborazzi, Android Lint | `4.13.2`, `4.14.1`, `1.39.0` |

## Important Data-Loss Warning

Because VaultShield has no cloud accounts or servers:
1. **Uninstalling the app or clearing app data permanently deletes your encrypted vault** unless you keep an exported `.pvault` backup.
2. **Losing both your Master PIN and offline Recovery Key permanently locks you out of your vault.**

## Permissions Used (Minimum Needed)

VaultShield intentionally avoids `INTERNET`, `READ_CALL_LOG`, `READ_CONTACTS`, `READ_MEDIA_*`, `MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`, `BIND_ACCESSIBILITY_SERVICE`, and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

| Permission | Purpose (Optional unless noted) |
| --- | --- |
| `PACKAGE_USAGE_STATS` | App Lock foreground detection & auto-rehide on app leave |
| `SYSTEM_ALERT_WINDOW` | Incoming Call Lock overlay |
| `READ_PHONE_STATE` | Detecting `RINGING` / `OFFHOOK` / `IDLE` for Call Lock |
| `CAMERA` | Optional intruder selfie after 3 failed PIN attempts |
| `POST_NOTIFICATIONS` | Discreet background import and protection notifications |
| `USE_BIOMETRIC` | Optional Class 3 biometric unlock |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | Keeps `AppLockMonitorService` active when apps are locked or auto-rehide is active |
| `RECEIVE_BOOT_COMPLETED` | Re-arms App Lock after reboot or app update |
| `moe.shizuku.manager.permission.API_V23` | Optional Shizuku IPC for real app hiding inside the **Hide** tab |

## Installation & Environment Setup

1. **Prerequisites:**
   - JDK 17 (e.g. Temurin 17)
   - Android SDK with `compileSdk = 36` and `build-tools;35.0.0` (accept SDK licenses via `sdkmanager --licenses`)
   - Gradle `8.11.1` (note: this repository does **not** include a `gradlew` wrapper; install Gradle `8.11.1` directly — see `.agents/environment.json` for automated setup)
2. **Clone the repository:**
   ```bash
   git clone https://github.com/SureshkrishnaB-DataEngineer/Calci---Hide.git
   cd Calci---Hide
   ```
3. **Environment variables:**
   - `ANDROID_HOME` / `ANDROID_SDK_ROOT` pointing to your Android SDK
   - Optional for signed release builds only: `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (never commit keystores or secrets)

## Running, Testing & Building

```bash
# Run unit tests, Robolectric/SQLCipher tests, Lint, and Roborazzi screenshot recording
gradle testDebugUnitTest lintDebug recordRoborazziDebug

# Build debug APK (output: app/build/outputs/apk/debug/app-debug.apk)
gradle assembleDebug

# Install debug build onto a connected device or emulator
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Signed release APK & Play App Bundle (.aab)
KEYSTORE_PATH=/path/to/release.jks \
KEYSTORE_PASSWORD=[HIDDEN] \
KEY_ALIAS=vaultshield \
KEY_PASSWORD=[HIDDEN] \
gradle assembleRelease bundleRelease
```

See [TESTING_DOCUMENTATION.md](TESTING_DOCUMENTATION.md) for the test suite inventory and physical-device QA matrix, and [DEPLOYMENT_GUIDE.md](DEPLOYMENT_GUIDE.md) for full CI/CD and Play Store deployment steps.

## Project Documentation (Source of Truth)

This repository uses a documentation-first workflow so any developer or AI agent can resume work without conversation history. Start with [AGENTS.md](AGENTS.md) and [SESSION_HANDOFF.md](SESSION_HANDOFF.md).

| Document | Purpose |
| --- | --- |
| [AGENTS.md](AGENTS.md) | Permanent workflow, coding, testing, security & Git rules for AI agents |
| [SESSION_HANDOFF.md](SESSION_HANDOFF.md) | Live session state, last completed work, blockers & next recommended action |
| [PROJECT_CONTEXT.md](PROJECT_CONTEXT.md) | Original requirements, objectives, architecture summary & conventions |
| [REQUIREMENTS.md](REQUIREMENTS.md) | Full feature requirement list with acceptance criteria & statuses |
| [DEVELOPMENT_STATUS.md](DEVELOPMENT_STATUS.md) | Live status dashboard across modules, phases & verification |
| [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md) | Phased roadmap (historical MVP, v1.1.0 hardening, pending QA/V2) |
| [TASK_TRACKER.md](TASK_TRACKER.md) | Granular task backlog with priorities, dependencies & statuses |
| [TECHNICAL_ARCHITECTURE.md](TECHNICAL_ARCHITECTURE.md) | Package layout, crypto hierarchy, data flows & technical decisions |
| [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md) | Room + SQLCipher tables, indexes, FKs & DataStore encrypted schemas |
| [API_DOCUMENTATION.md](API_DOCUMENTATION.md) | Android OS system contracts, manifest components & `.pvault` v2 format |
| [DECISION_LOG.md](DECISION_LOG.md) | Architectural Decision Records (ADRs) |
| [CHANGELOG.md](CHANGELOG.md) | Chronological version & change history |
| [TESTING_DOCUMENTATION.md](TESTING_DOCUMENTATION.md) | Automated tests, CI results, known issues & physical-device test matrix |
| [DEPLOYMENT_GUIDE.md](DEPLOYMENT_GUIDE.md) | Build, signing, GitHub Actions CI/CD, Play Store & rollback procedures |
| [PRIVACY_POLICY.md](PRIVACY_POLICY.md) | Offline privacy policy and permissions disclosure |
| [Application Bio Data — VaultShield.pdf](Application%20Bio%20Data%20%E2%80%94%20VaultShield.pdf) | Original v1.0.0 technical & product blueprint |

## Verification Scope Notes

Automated unit, Robolectric, Roborazzi screenshot, Lint, and debug build checks run in GitHub Actions CI. Hardware-dependent behaviors — Call Lock over OEM dialers/status bars, StrongBox & biometric re-enrollment invalidation, R8 runtime reflection, `<500 ms` App Lock response, 100 MB video scrubbing, and multi-GB backup memory usage — are **not yet verified on physical devices** and are tracked in [TESTING_DOCUMENTATION.md](TESTING_DOCUMENTATION.md).
