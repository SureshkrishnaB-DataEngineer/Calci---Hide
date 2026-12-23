# Deployment Guide — VaultShield

> Build, signing, CI/CD, Google Play Store compliance, and rollback procedures. **Never store real keystores, passwords, or tokens in this repository.**

## 1. Environment & Toolchain Requirements

- **JDK:** Temurin JDK 17 (`sourceCompatibility = 17`, `targetCompatibility = 17`)
- **Gradle:** `8.11.1` (no `gradlew` wrapper committed; see `.agents/environment.json`)
- **Android SDK:** `compileSdk = 36`, `targetSdk = 36`, `minSdk = 29`, `build-tools;35.0.0`
- **Environment Variable:** `ANDROID_HOME` / `ANDROID_SDK_ROOT`

## 2. Local Build Commands

### Debug Build
```bash
gradle testDebugUnitTest lintDebug recordRoborazziDebug --stacktrace
gradle assembleDebug --stacktrace
# Output: app/build/outputs/apk/debug/app-debug.apk
```
Application ID for debug: `io.github.sureshkrishnab.vaultshield.debug` (suffix `-debug`).

### Signed Release Build (APK & Play App Bundle)
R8 minification (`isMinifyEnabled = true`) and resource shrinking (`isShrinkResources = true`) are enabled automatically for `release` builds using [app/proguard-rules.pro](app/proguard-rules.pro).

```bash
KEYSTORE_PATH=/path/to/vaultshield-release.jks \
KEYSTORE_PASSWORD=[HIDDEN] \
KEY_ALIAS=vaultshield \
KEY_PASSWORD=[HIDDEN] \
gradle assembleRelease bundleRelease --stacktrace
# Outputs:
#   app/build/outputs/apk/release/app-release.apk
#   app/build/outputs/bundle/release/app-release.aab
```

## 3. GitHub Actions CI/CD Configuration

Workflow: [.github/workflows/android-ci.yml](.github/workflows/android-ci.yml).
Triggers: push to `main`, pull requests to `main`, and `workflow_dispatch`.

### Required GitHub Repository Secrets (for Signed Releases)
**Configured and verified** on 2026-12-23 (CI run `51277158938` succeeded with `assembleRelease` + `bundleRelease`):

| Secret Name | Value |
| --- | --- |
| `KEYSTORE_BASE64` | `[HIDDEN]` Base64-encoded 4096-bit RSA PKCS12 release keystore |
| `KEYSTORE_PASSWORD` | `[HIDDEN]` Keystore password |
| `KEY_ALIAS` | `[HIDDEN]` Key alias |
| `KEY_PASSWORD` | `[HIDDEN]` Private key password |

CI decodes the keystore only on non-PR events (`github.event_name != 'pull_request'`) into `$RUNNER_TEMP/vaultshield-release.jks` and unconditionally deletes it in the `Clean up temporary keystore` step (`if: always()`).

### CI Artifacts Produced
- `vaultshield-screenshots` — Roborazzi rendered PNGs
- `vaultshield-debug-apk` — Debug APK
- `vaultshield-release-apk` — Signed release APK *(verified in run `51277158938`)*
- `vaultshield-release-aab` — Signed Play App Bundle *(verified in run `51277158938`)*
- `gradle-test-report` — Uploaded on failure only

## 4. Google Play Store Submission Checklist (2026 API 36 Mandate)

- [x] `targetSdk = 36`, `compileSdk = 36`
- [x] Restricted permissions excluded (`INTERNET`, `READ_CALL_LOG`, `READ_CONTACTS`, `READ_MEDIA_*`, `MANAGE_EXTERNAL_STORAGE`, `BIND_ACCESSIBILITY_SERVICE`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)
- [x] `PRIVACY_POLICY.md` created (host publicly on GitHub/Pages URL for Play Console)
- [x] Configure release signing GitHub Secrets and produce signed `.aab` (`TASK-011` — run `51277158938`)
- [ ] Complete mandatory physical-device QA matrix, especially R8 release build verification (`TASK-012`)
- [ ] Submit Play Console **Foreground Service (`specialUse`)** declaration + short demo video showing App Lock in action
- [ ] Use transparent Play Store metadata disclosing Calculator Vault, App Lock, and Call Lock (avoid deceptive Google Calculator mimicry)
- [ ] Complete Data Safety form (declare **zero data collected / zero data shared**)
- [ ] Run Google Play Closed Testing track before production rollout

## 5. Versioning Convention

Update both `versionCode` (strictly monotonically increasing integer) and `versionName` (`MAJOR.MINOR.PATCH`) in [app/build.gradle.kts](app/build.gradle.kts) before tagging a release. Current: `versionCode = 3`, `versionName = "1.1.0"`.

## 6. Rollback Procedure

### Code / Repository Rollback
1. Never force-push `main`.
2. Revert the offending merge commit via `git revert -m 1 <merge-sha>` on a branch and open a PR.
3. Verify CI passes before merging.

### Play Store Rollback
1. Halt staged rollout immediately in Play Console.
2. Promote the last known good `.aab` or ship a hotfix with an incremented `versionCode`.
3. **Database / Key Compatibility Warning:** Because VaultShield is offline-only, never ship a rollback that breaks decryption of an already-migrated Room schema or changes Tink AAD labels / `VaultKeyEnvelope` formats without backward-compatible reading. Keep a changelog note in [CHANGELOG.md](CHANGELOG.md) and test upgrades from previous releases before rollout.
