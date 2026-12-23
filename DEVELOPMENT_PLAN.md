# DEVELOPMENT_PLAN.md

## Roadmap

### Completed / In Final Verification
- **v1.0.0:** Environment setup, core VaultShield MVP, signed APK/AAB.
- **v1.0.1:** Security/feature/UI audit fixes.
- **v1.1.0:** `VaultShield_Review.pdf` hardening (`S1`–`S9`, `F1`–`F4`, `U1`–`U7`, docs).
- **v1.2.0:** Shizuku-based real app hiding inside the Calculator Vault (`pm disable-user --user 0`, AIDL `UserService`, Room `v2` migration, auto-rehide, Decoy isolation).

### Future / Deferred (P3)
1. **F5 — In-vault Camera Capture:** Take photos directly into `vault_blobs_real/` using CameraX without ever saving to Gallery.
2. **U8 — Paging 3 for Large Vaults:** Smooth pagination for vaults with thousands of photos/videos.
3. **Optional Device Owner (MDM) Backend:** Alternative `DevicePolicyManager.setApplicationHidden` backend for users who want app hiding that survives reboots without restarting Shizuku.
4. **Update `APP_BIODATA.md` to v1.2.0:** Currently untracked draft reflects v1.0.1.
5. **Physical-Device QA Pass:** Verify Shizuku IPC, Call Lock overlay, StrongBox/biometric invalidation, R8 runtime behavior, and large `.pvault` streaming on Android 12–16 hardware.
