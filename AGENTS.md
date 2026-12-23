# AI Agent Instructions — VaultShield (`Calci---Hide`)

> **READ THIS FILE FIRST** at the start of every development session, regardless of AI model, account, IDE, or environment.

## 1. Mandatory Session Startup Protocol

Before writing any code, read these files in order:
1. `AGENTS.md` (this file)
2. `SESSION_HANDOFF.md`
3. `PROJECT_CONTEXT.md`
4. `DEVELOPMENT_STATUS.md`
5. `DEVELOPMENT_PLAN.md`
6. `TASK_TRACKER.md`
7. Relevant technical docs (`TECHNICAL_ARCHITECTURE.md`, `DATABASE_SCHEMA.md`, `API_DOCUMENTATION.md`, `REQUIREMENTS.md`)

Then:
1. Check current branch (`git branch`), uncommitted changes (`git status`), and recent commits (`git log -n 10 --oneline`).
2. Compare docs against actual source code — never blindly trust prior claims without verifying in code/tests.
3. Present a brief summary of your understanding, the last completed task, and the next pending task before making edits.

## 2. Project-Specific Coding Conventions

- **Package root:** `io.github.sureshkrishnab.vaultshield`
- **Language / Toolchain:** Kotlin `2.1.21`, JVM 17, Gradle `8.11.1` (no `gradlew` wrapper — invoke `gradle` directly), AGP `8.9.3`, `compileSdk = 36`, `targetSdk = 36`, `minSdk = 29`.
- **UI:** Jetpack Compose + Material 3 *Calm Focus* palette (`ui/theme/Theme.kt`), tabular numerals (`tnum`), `contentDescription` on interactive icons/keypad buttons.
- **Keep pure logic testable:** Keep decision engines, math, crypto envelopes, hashing, and backup serialization free of Android UI imports so they run in fast JVM unit tests.
- **No unnecessary rewrites:** Do not rewrite working code unless fixing a verified bug or executing a documented task (e.g., `TASK-009` refactor).

## 3. Architectural & Security Restrictions (NON-NEGOTIABLE)

- **ZERO `INTERNET` permission.** Never add network permissions, cloud SDKs, analytics, ads, telemetry, or crash reporters.
- **Play-Store-safe permissions only.** Never add `READ_CALL_LOG`, `READ_CONTACTS`, `READ_MEDIA_*`, `MANAGE_EXTERNAL_STORAGE`, `BIND_ACCESSIBILITY_SERVICE`, or `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
- **Zero plaintext temp files.** Media, PDFs, intruder selfies, and backups must stream through Tink `StreamingAead` / `SeekableByteChannel` / RAM buffers — never write decrypted files to `cacheDir` or external storage.
- **Crypto isolation.** Keep cryptographic primitives inside `security/` with zero UI imports. Do not store standalone vault PIN hashes. Maintain two-factor `VaultKeyEnvelope` wrapping and Real vs. Decoy isolation (`vault_real.db` / `vault_decoy.db`, `vault_blobs_real/` / `vault_blobs_decoy/`, independent media keys).
- **Zero secrets in Git.** Never commit keystores, passwords, tokens, PINs, or private keys. Represent secrets as `[HIDDEN]` in docs.
- **Room schema discipline.** Any entity change requires incrementing `@Database(version = ...)`, committing the exported schema JSON under `app/schemas/`, writing an explicit `Migration`, and adding a migration test.
- **Backup safety.** Never silently overwrite corrupted `vault_prefs.pb`; preserve non-destructive recovery (`CorruptedPrefsRecoveryScreen` + `vault_keys_shadow.pb`).
- **Screen protection.** Keep `FLAG_SECURE` on `MainActivity`, `AppLockOverlayActivity`, `CallLockBiometricActivity`, and `CallLockOverlayManager`.

## 4. Development & Phase Workflow

1. Document phase/task objective, dependencies, affected files, and acceptance criteria before coding.
2. Implement changes cleanly in small, logical, reviewable units.
3. Run verification:
   ```bash
   gradle testDebugUnitTest lintDebug recordRoborazziDebug assembleDebug --stacktrace
   ```
   (Use `verifyRoborazziDebug` once `TASK-007` commits golden baselines.)
4. Never mark a task/phase `COMPLETED` or `VERIFIED` unless acceptance criteria pass and tests actually ran and succeeded. Use `NEEDS TESTING` if hardware or environment limits prevented full verification.
5. Update **all** affected docs in the same commit as code changes (one authoritative home per fact, cross-link instead of duplicating):
   - `DEVELOPMENT_STATUS.md`
   - `TASK_TRACKER.md`
   - `CHANGELOG.md`
   - `SESSION_HANDOFF.md`
   - Relevant specs (`REQUIREMENTS.md`, `TECHNICAL_ARCHITECTURE.md`, `DATABASE_SCHEMA.md`, `API_DOCUMENTATION.md`, `DECISION_LOG.md`, `TESTING_DOCUMENTATION.md`, `DEPLOYMENT_GUIDE.md`, `README.md`).

## 5. Git Commit & Push Workflow

- Use Conventional Commits with scope:
  - `feat(vault): ...`, `fix(calllock): ...`, `refactor(main): ...`, `test(prefs): ...`, `docs(handoff): ...`, `docs(project): ...`
- Verify `git status` and `git diff` before every commit.
- Never commit unrelated changes, generated build output, or secrets.
- Never force-push or delete branches without explicit user permission.
- Push completed commits to the active GitHub branch and record commit hashes in `SESSION_HANDOFF.md` / `CHANGELOG.md` / `TASK_TRACKER.md`.
- Never claim a commit or push succeeded unless the command returned exit code 0. If auth fails, preserve local changes and report the exact error.

## 6. Interruption Protection & Session Ending Protocol

Because sessions can end unexpectedly (credit limits, disconnects, crashes, account changes):
- Update `SESSION_HANDOFF.md` after every meaningful milestone, not just at the end.
- Commit and push small independently verifiable checkpoints frequently.
- When the user says *"Stop here"*, *"End the session"*, *"Save progress"*, or *"Pause development"*:
  1. Stop starting new features.
  2. Run relevant tests for changed files.
  3. Update `SESSION_HANDOFF.md`, `DEVELOPMENT_STATUS.md`, `TASK_TRACKER.md`, `CHANGELOG.md`, and affected technical docs.
  4. Commit and push to GitHub (if access is available).
  5. Output a concise final session report (completed, pending, files changed, test results, commit hash, push status, exact next step).
