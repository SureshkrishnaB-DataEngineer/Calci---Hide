# Project Context — VaultShield (Calculator Hide)

> Authoritative overview of the application's purpose, original requirements, architecture, conventions, and current reality. Keep in sync with [TECHNICAL_ARCHITECTURE.md](TECHNICAL_ARCHITECTURE.md) and [REQUIREMENTS.md](REQUIREMENTS.md).

## 1. Original Project Requirements

Derived from the repository's original blueprint, [Application Bio Data — VaultShield.pdf](Application%20Bio%20Data%20%E2%80%94%20VaultShield.pdf), plus subsequent hardening delivered in PR #2 (`v1.0.1`) and PR #3 (`v1.1.0`, referencing an external `VaultShield_Review.pdf` that is not committed to this repository).

- **App Name:** VaultShield (Play Store transparent title: *VaultShield: Calculator Vault & App Lock*; user-selectable launcher aliases: *Calculator*, *Notes*, *Weather*).
- **Application ID:** `io.github.sureshkrishnab.vaultshield` (debug suffix: `.debug`). The original PDF listed a placeholder `[com.yourpackage.vaultshield]`.
- **Platform:** Native Android 10–16 (`minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`) targeting Google Play's August 2026 API 36 mandate. No iOS, web, or desktop client.
- **Reference Baseline:** Reuses proven `UsageStatsManager` foreground detection, `SYSTEM_ALERT_WINDOW` interception, `FOREGROUND_SERVICE_SPECIAL_USE`, `<queries>` app discovery, Room/Compose MVVM, permissions UX, and Roborazzi/GitHub Actions CI patterns from *FocusShield v0.8.0*.

## 2. Application Objectives

Build a **100% offline-first, zero-backend** Android privacy suite combining:
1. A functional basic/scientific calculator disguise with Real and Decoy (plausible deniability) vaults.
2. An encrypted media, document, and secret-note vault with **zero plaintext temp files** written to disk.
3. A battery-smart real-time App Locker.
4. A Play-Store-safe Incoming Call Locker.
5. Encrypted offline backup/restore (`.pvault` v2) via SAF and optional Intruder Selfie capture.

## 3. Target Users

- Privacy-conscious Android users, students, and shared-device households who want zero-cloud, fast, ad-free local privacy protection without uploading personal files to servers or creating accounts.
- Single local device owner (no accounts, multi-user login, or remote admin).

## 4. Functional Requirements Summary

Detailed per-feature specs, acceptance criteria, and implementation statuses live in [REQUIREMENTS.md](REQUIREMENTS.md). High-level domains:
- Calculator Disguise (`DEG`/`RAD`, scientific ops, landscape layout) & `<activity-alias>` Icon Switcher
- Dual Real / Decoy Vault with strict key, database, and blob-directory isolation
- Encrypted Media, Audio, Document, PDF & Secret Notes Vault with custom folders and 30-day Recycle Bin
- Zero-leak in-app viewers (Coil RAM-only images, Media3 streaming video/audio, Proxy-FD `PdfRenderer`)
- Real-time App Locker (PIN, Pattern, Class 3 Biometric, re-lock policies, `LruCache` icons, search, locked filter)
- Incoming Call Locker (`RINGING` overlay, auto-dismiss on `OFFHOOK`/`IDLE`, Live Preview simulator)
- Optional CameraX Intruder Selfie & Encrypted Logs
- Streaming `.pvault` v2 offline backup, verify, and atomic restore
- Non-destructive corrupted settings recovery (`vault_keys_shadow.pb` + `CorruptedPrefsRecoveryScreen`)
- Permissions & OEM battery-killer setup guidance

**Explicitly Out of Scope / Not Planned:**
- Cloud sync, user accounts, servers, analytics, ads, telemetry, crash reporters.
- Per-Contact Call Lock via `CallScreeningService` + Contact Picker is scoped for **V2 Post-Launch**.

## 5. Non-Functional Requirements

| Area | Requirement | Current State |
| --- | --- | --- |
| Privacy / Offline | Zero `INTERNET` permission; no `READ_CALL_LOG`, `READ_CONTACTS`, `READ_MEDIA_*`, `MANAGE_EXTERNAL_STORAGE`, `BIND_ACCESSIBILITY_SERVICE`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`. | Verified in `AndroidManifest.xml`. |
| Cryptography | Two-factor PIN + Android Keystore key wrapping (`VaultKeyEnvelope`), PBKDF2-HMAC-SHA256 `600,000` iterations, Tink `AES256_GCM_HKDF_4KB`, SQLCipher AES-256, Tink `ECIES_P256` hybrid sealing. | Implemented in `v1.1.0`; unit tested. |
| Zero Plaintext Leaks | No decrypted temp files in cache/external storage; `FLAG_SECURE` on app/overlay windows; `android:allowBackup="false"` + `data_extraction_rules.xml`; RAM zeroization (`fill(0)`) on lock/background. | Code-implemented; physical-device `adb shell` cache audit pending. |
| Performance | `LruCache` for app icons; pause `AppLockMonitorService` polling on `ACTION_SCREEN_OFF`; 4 KB streaming I/O for media & `.pvault` v2; `<500 ms` App Lock response. | Code-implemented; physical-device benchmarks pending. |
| Reliability | Crash-safe `WorkManager` imports with retry; atomic Room restore tx with blob rollback; shadow key recovery; auto-dismiss Call Lock on `OFFHOOK`/`IDLE`. | Code-implemented; physical-device & corruption-recovery edge-case tests pending. |
| Accessibility | `contentDescription` on keypad/controls; `1.3×` font-scale screenshot coverage; PIN always available as fallback to Pattern/Biometric. | Verified via Roborazzi screenshot tests; TalkBack physical check pending. |
| Play Store Policy (Aug 2026) | `targetSdk = 36`, transparent store listing disclosing Vault/App Lock/Call Lock, FGS `specialUse` declaration video, `PRIVACY_POLICY.md`. | `targetSdk = 36` and `PRIVACY_POLICY.md` done; Play Console submission pending. |

## 6. Architecture Summary

Single-module Android Gradle project (`:app`) written in Kotlin with Jetpack Compose, Room + SQLCipher, Tink, DataStore, WorkManager, CameraX, Media3, and Coil 3.
- Full package breakdown, crypto hierarchy, and data flows are documented in [TECHNICAL_ARCHITECTURE.md](TECHNICAL_ARCHITECTURE.md).
- Database tables and encrypted DataStore structure are in [DATABASE_SCHEMA.md](DATABASE_SCHEMA.md).
- System contracts and `.pvault` v2 binary spec are in [API_DOCUMENTATION.md](API_DOCUMENTATION.md).

**Known Architectural Deviation from Blueprint:**
- `MainActivity.kt` (1,361 lines) currently acts as both the Compose navigation host and the coordinator for cryptographic operations, backup/restore transactions, and pending queue flushing rather than delegating to dedicated `ViewModel` / `Repository` classes.

## 7. Existing Implementation Details (Audit Snapshot — `v1.1.0`, commit `64c561d`)

- **Production code:** 45 Kotlin files under `app/src/main/java/io/github/sureshkrishnab/vaultshield/`.
- **Test code:** 11 test files, 62 `@Test` methods under `app/src/test/java/io/github/sureshkrishnab/vaultshield/`.
- **Git history:** Blueprint PDF, PR #1 `v1.0.0`, PR #2 `v1.0.1` audit fixes, PR #3 `v1.1.0` hardening, permanent documentation suite (`9cda3f4`), SQLCipher code-26 fix (`1f12393`), release signing docs (`9949b1b`).
- **CI status:** GitHub Actions `Android CI` run `51277158938` (on `1f12393`) **passed** (`testDebugUnitTest`, `lintDebug`, `recordRoborazziDebug`, `assembleDebug`, **signed `assembleRelease` & `bundleRelease`**). Release signing secrets are configured (`[HIDDEN]`).

## 8. Project-Wide Conventions

- **Package root:** `io.github.sureshkrishnab.vaultshield`
- **Crypto isolation:** All cryptographic primitives live in `security/` with **zero UI imports**.
- **Pure-Kotlin testable engines:** Decision engines (`AppLockDecisionEngine`, `CallLockDecisionEngine`), math (`CalculatorEngine`), crypto envelopes (`VaultKeyEnvelope`), hashing (`PinHasher`), and backup serialization (`EncryptedBackupManager`) avoid Android UI dependencies so they run on the JVM.
- **No Gradle wrapper:** Repository uses Gradle `8.11.1` directly (configured via `.agents/environment.json` and CI).
- **Secrets policy:** Never commit keystores, passwords, tokens, or PINs; represent signing secrets as `[HIDDEN]` in docs and read them from environment / GitHub Secrets.
- **Material 3 *Calm Focus* palette:** Deep Indigo primary (`#1E2B4D`), Soft Teal accent (`#26A69A` / `#4DB6AC`), tabular numerals (`tnum`), `SYSTEM` / `LIGHT` / `DARK` themes.
- **Documentation-first workflow:** Every change updates the relevant docs per [AGENTS.md](AGENTS.md).
