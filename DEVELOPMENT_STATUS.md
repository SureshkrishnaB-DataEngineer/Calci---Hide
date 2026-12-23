# DEVELOPMENT_STATUS.md

**Current Version:** `1.2.0` (`versionCode = 4`, verified on branch `feat/shizuku-app-hiding` → PR #4)  
**Previous Release:** `1.1.0` (`versionCode = 3`, PR #3 @ `64c561d`, `release-artifacts/v1.1.0`)

## Completed Modules
- **v1.0.0** (PR #1 @ `10ebe83`): Core app, Calculator Gate, Encrypted Vault, App Lock, Call Lock, `.pvault` v1 backup.
- **v1.0.1** (PR #2 @ `16003e8`): Audit fixes, 39/39 tests passing, `lintDebug`/`lintVitalRelease` 0 errors.
- **v1.1.0** (PR #3 @ `64c561d`): All P0/P1/P2 findings from `VaultShield_Review.pdf` (`S1`–`S9`, `F1`–`F4`, `U1`–`U7`, `README.md`, `PRIVACY_POLICY.md`). 50/50 tests passing, 0 lint errors.
- **v1.2.0** (PR #4, `release-artifacts/v1.2.0`): Shizuku-based real app hiding inside the Calculator Vault (`dev.rikka.shizuku` 13.1.5, AIDL `UserService`, Room `v2` `MIGRATION_1_2`, Real-vault-only `HideAppsScreen`, auto-rehide on app-leave / screen-off / lock, emergency ADB recovery command, tracking docs). **56/56 tests passing, `lintDebug` 0 errors, `lintVitalRelease` passed, signed APK/AAB verified.**

## Physical-Device Checks Still Pending (Not Runnable in Linux VM)
- Live Shizuku Wireless Debugging pairing, `UserService` binding, and `pm disable-user` / `pm enable` behavior on Android 10–16 OEM ROMs.
- Auto-rehide timing when switching away from a temporarily open hidden app and on `ACTION_SCREEN_OFF`.
- Call Lock overlay over OEM dialers and status bar.
- StrongBox keystore & biometric re-enrollment invalidation.
- R8 runtime reflection / Shizuku AIDL IPC smoke check on real device.
- Multi-GB `.pvault` v2 streaming backup memory profiling.
