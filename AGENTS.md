# AGENTS.md — Repository Working Rules

## Source of Truth
- Repository: `SureshkrishnaB-DataEngineer/Calci---Hide`
- Package: `io.github.sureshkrishnab.vaultshield`
- Android SDK: `minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`
- Toolchain: OpenJDK 21 (`jvmTarget = 17`), Gradle `8.11.1`, Android SDK `build-tools;35.0.0`

## Hard Constraints
1. **Zero Restricted Permissions:** Never add `INTERNET`, `READ_CALL_LOG`, `READ_CONTACTS`, `READ_MEDIA_*`, `MANAGE_EXTERNAL_STORAGE`, `QUERY_ALL_PACKAGES`, `BIND_ACCESSIBILITY_SERVICE`, or `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
2. **Keep `main` Binary-Free:** Publish signed APKs/AABs only on orphan branches (`release-artifacts/vX.Y.Z`).
3. **Never Commit or Print Secrets:** Keystores, passwords, tokens, and keys stay strictly outside git (always write `[HIDDEN]` in docs).
4. **Decoy Vault Plausible Deniability:** Decoy mode must NEVER expose Real vault blobs, `Hide Apps`, `App Lock`, `Call Lock`, Shizuku status, Disguise switcher, Biometrics, Intruder Logs, Backup/Restore, or Permissions.
5. **Shizuku Safety Rules:** Always validate package names through `AppHideDecisionEngine.isValidPackageName` and block protected packages via `canHidePackage`. Always use argument arrays in `ProcessBuilder`, never shell string interpolation.
6. **Honest Reporting:** Never claim tests or builds passed unless actually executed and verified. Explicitly flag hardware-only checks (physical Android device, Shizuku runtime IPC, OEM dialer overlay, StrongBox/biometrics, multi-GB backup memory).

## Build & Verification Command
```bash
KEYSTORE_PATH="$KS" KEYSTORE_PASSWORD="$PW" KEY_ALIAS="vaultshield" KEY_PASSWORD="$PW" \
  PATH="$HOME/.local/bin:$PATH" \
  gradle --no-daemon testDebugUnitTest lintDebug recordRoborazziDebug assembleDebug assembleRelease bundleRelease --stacktrace
```
Always use the Google Maven Central mirror (`https://maven-central.storage-download.googleapis.com/maven2/`) configured in `settings.gradle.kts` and `app/build.gradle.kts` to avoid HTTP 429 rate limits.
