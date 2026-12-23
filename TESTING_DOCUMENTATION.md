# Testing Documentation — VaultShield

> Authoritative record of automated test coverage, CI results, known testing gaps, and mandatory physical-device verification matrix.

## 1. Automated Test Suite Inventory (62 `@Test` Cases)

All tests live under `app/src/test/java/io/github/sureshkrishnab/vaultshield/`.

| Test File | Tests | Type | What It Covers |
| --- | --- | --- | --- |
| `applock/AppLockDecisionEngineTest.kt` | 5 | JUnit 4 | Own-package/disabled exemptions, unauthenticated lock, 1-min grace window, `SCREEN_OFF` relock, `IMMEDIATE` relock on switch. |
| `calllock/CallLockDecisionEngineTest.kt` | 4 | JUnit 4 | `RINGING` show/no-op logic, missing overlay permission, `IDLE`/`OFFHOOK` auto-dismiss, safe fallback parsing. |
| `disguise/CalculatorEngineTest.kt` | 6 | JUnit 4 | Operator precedence, parentheses & implicit multiplication, `DEG`/`RAD` trig & logs, percentages, division by zero, 6–12 digit `extractCandidatePin`. |
| `security/LockoutClockTest.kt` | 3 | JUnit 4 | Monotonic countdown, reboot-aware full penalty enforcement, zero-duration behavior. |
| `security/PinHasherTest.kt` | 8 | JUnit 4 | Hash/verify round-trip, unique salts, null/corrupt handling, recovery key format/normalization, exponential backoff, 3rd-failure intruder trigger, 6–12 digit PIN rule, 600k & 12-char backup constants. |
| `security/VaultKeyEnvelopeTest.kt` | 3 | JUnit 4 | Wrap/unwrap requiring exact PIN key + AAD, Tink `ECIES_P256` hybrid seal/open per-file DEK, `VaultStreamCipher.fromRawKey()` isolation. |
| `data/backup/EncryptedBackupManagerTest.kt` | 7 | JUnit 4 | v2 streaming export/verify/import & duplicate skipping, short passphrase rejection, `<600k` iteration rejection, invalid magic header, wrong passphrase staging cleanup, >5 MB manifest rejection, Tink `StreamingAead` round-trip. |
| `data/local/PrefsMigrationAndRecoveryTest.kt` | 4 | JUnit 4 + Tink | Dual-AAD `v2→v1` prefs decryption preserving legacy DB keys, `v2` round-trip, wrong-key rejection, `publicKeysetFromPrivate` hybrid round-trip. |
| `data/local/VaultDatabaseDiagnosticsTest.kt` | 5 | JUnit 4 | Missing/empty/plain/encrypted header detection, sidecar reporting & hex key redaction, failure classification, non-destructive `createSafetyBackup`, backup-first `archiveDatabaseAndSidecars`. |
| `data/local/VaultDatabaseRobolectricTest.kt` | 5 | Robolectric | Real vs. Decoy DB isolation, folders/items/trash lifecycle, locked apps & intruder logs, empty-key refusal without deleting file, plain-SQLite header refusal without deleting file. |
| `ui/VaultShieldScreenshotTest.kt` | 12 | Roborazzi + Robolectric | Calculator Gate, Initial Setup, App Lock Overlay, Call Lock Screen, App Lock Screen, Settings Screen, Calculator Gate (`1.3×`), Call Lock (`1.3×`), Vault Screen, Corrupted Prefs Recovery Screen, Decoy Settings Screen, Database Error Recovery Screen. |
| **Total** | **62** | | **0 failures, 0 skipped** |

## 2. Latest Verified Test Executions

### Local Gradle Verification (2026-12-23, SQLCipher fix)
- **Command:** `gradle testDebugUnitTest lintDebug recordRoborazziDebug assembleDebug --stacktrace`
- **Result:** **BUILD SUCCESSFUL** in `3m 25s`
- **Tests:** **62 tests, 0 failures, 0 skipped** (all 11 XML reports verified)
- **Lint:** `lintDebug` passed (0 errors)
- **Screenshot:** `databaseErrorRecovery_screenshot.png` recorded and visually inspected
- **APK:** `app/build/outputs/apk/debug/app-debug.apk` built cleanly

### GitHub Actions CI (`51277158938` on `1f12393`)
- **Workflow:** `.github/workflows/android-ci.yml` (*Android CI*) — **SUCCESS** (`4m 37s`)
- **Checks passed:** `testDebugUnitTest` (62/62), `lintDebug`, `recordRoborazziDebug`, `assembleDebug`, **signed `assembleRelease` & `bundleRelease`** (R8 enabled).
- **Artifacts:** `vaultshield-release-apk`, `vaultshield-release-aab`, `vaultshield-debug-apk`, `vaultshield-screenshots`.

*Note:* Robolectric unit tests cannot execute Android native `libsqlcipher.so` directly on the JVM, so real SQLCipher `nativeKey` / `SELECT COUNT(*) FROM sqlite_schema;` verification against an encrypted DB file must be performed on a physical Android device or emulator (`TASK-012` / `TASK-015`).

## 3. Running Tests Locally

```bash
gradle testDebugUnitTest lintDebug recordRoborazziDebug --stacktrace
```

To verify screenshots against baselines (once baselines are committed under `TASK-007`):
```bash
gradle verifyRoborazziDebug
```

## 4. Known Testing Gaps & Issues

1. **No Roborazzi Baseline Verification in CI:** CI runs `recordRoborazziDebug` instead of `verifyRoborazziDebug`, so visual regressions will not fail CI (`TASK-007`).
2. **Missing Landscape Screenshot Test:** Calculator Gate landscape layout is implemented but has no Roborazzi test.
3. **Corrupted DataStore Recovery Path Untested:** `EncryptedPrefsStore.recoverFromShadowOrThrow()` deletes `vault_prefs.pb` and calls `dataStore.updateData(...)` on the same `DataStore` instance; needs an automated Robolectric test (`TASK-004`).
4. **No `androidTest/` Instrumentation Tests:** No on-device Espresso/Compose/WorkManager instrumentation tests exist yet.
5. **No Database Migration Test Yet:** Only schema `1.json` exists; add migration tests before bumping DB version to `2`.
6. **Zero Physical Device Testing Executed:** See mandatory pre-launch matrix below.

## 5. Mandatory Physical-Device QA Matrix (`TASK-012`)

Run on **at least 1 Pixel (stock Android 14–16) + 1 OEM device (Xiaomi HyperOS, Samsung One UI, Oppo ColorOS, or Vivo)**:

| # | Test Scenario | Pass Criteria | Status |
| --- | --- | --- | --- |
| 1 | StrongBox / TEE Keystore creation & unlock | Master KEK generated; fallback to TEE works smoothly if StrongBox absent. | `NOT STARTED` |
| 2 | Biometric enrollment invalidation (S7) | Enrolling a new fingerprint disables biometrics, shows notice, and forces PIN. | `NOT STARTED` |
| 3 | 100 MB encrypted video import, scrub & unhide | Smooth seeking, zero OOM, unhidden file matches original SHA-256. | `NOT STARTED` |
| 4 | Zero-plaintext leak audit (`adb shell`) | Inspect app `cache/`, `files/`, external storage while viewing photo, video, and PDF — zero plaintext files. | `NOT STARTED` |
| 5 | In-app `EncryptedPdfViewer` multi-page PDF | Renders crisp pages, navigates cleanly, handles large PDFs without OOM or crash. | `NOT STARTED` |
| 6 | Locked-state `MediaImportWorker` + Intruder Selfie | Hybrid-sealed files queue while locked, show discreet notification, flush cleanly on Real unlock, never appear in Decoy. | `NOT STARTED` |
| 7 | App Lock latency & Back bypass | `<500 ms` lock shield appearance; Back routes to Home; 0% idle polling when screen is OFF. | `NOT STARTED` |
| 8 | App Lock reboot recovery | Reboot phone → `VaultBootReceiver` re-arms `AppLockMonitorService`. | `NOT STARTED` |
| 9 | Incoming Call Lock (locked, unlocked, missed, answered) | Overlay covers caller ID on `RINGING`, unlocks via PIN/Biometric, auto-dismisses on `OFFHOOK`/`IDLE` with zero stuck overlay; emergency calls unaffected. | `NOT STARTED` |
| 10 | OEM Photo Picker leftover-originals warning | Non-deletable Photo Picker URI shows leftover warning + 1-tap Gallery shortcut. | `NOT STARTED` |
| 11 | Multi-GB `.pvault` v2 backup, verify & atomic restore | Constant low heap usage, **Verify Backup** passes, simulated error rolls back cleanly. | `NOT STARTED` |
| 12 | Signed Release APK with R8 (`isMinifyEnabled = true`) | No `ClassNotFoundException` / reflection crashes in SQLCipher, Tink, Room, Media3, Coil 3, CameraX, or `kotlinx-serialization`. | `NOT STARTED` |
| 13 | Launcher Icon Disguise switch | Switching between Default/Calculator/Notes/Weather leaves exactly 1 launcher icon. | `NOT STARTED` |
| 14 | TalkBack & `1.3×` font scale | Keypad digits and controls readable/navigable with TalkBack; no clipped text. | `NOT STARTED` |
