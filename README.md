# Family Location Tracker
Private two-Pixel, mutually authorized location sharing project. Version 0.2.0 local tracking candidate; not a functioning two-phone sharing app yet.

## What works
Pure Kotlin adaptive policy and local session adapter, 49 executable checks (tested with Kotlin 1.9/JDK 21). User reported Phase 1 CI green. Phase 2 adds native local-only tracking, explicit consent, foreground notification, motion recognition and diagnostics; Android compilation and Pixel testing pending. No accounts, Firebase, direct network calls or location-history persistence. See `docs/PHASE_2_LOCAL_TRACKING.md`.

## Start on another computer
1. Clone private GitHub repository (or extract this ZIP). Read `PROJECT_STATUS.md` and `AGENTS.md`.
2. Install Android Studio supporting AGP 8.9, Android SDK 35 and JDK 17. Open this directory, not the app subdirectory. The pinned build uses Gradle 8.11.1; no wrapper binary is included. Install Gradle 8.11.1 or generate the wrapper with that installation: `gradle wrapper --gradle-version 8.11.1`. Commit the generated wrapper after checking it. If using Android Studio first, configure Gradle to use an installed 8.11.1 distribution. Do not blindly upgrade versions.
3. Run `gradle :core:check :app:assembleDebug :app:lintDebug` or the equivalent wrapper command (`.\gradlew.bat` on Windows). The GitHub Actions workflow is configured to do the same, and the user reported a successful Phase 1 run. Phase 2 has not been run yet.
4. Install the debug APK on a consenting Pixel only after build and lint succeed. The simulator uses synthetic data; local tracking requires consent and runtime permissions.
5. Read `docs/DEVELOPMENT_ROADMAP.md`. Next gate: Phase 2 CI + both Pixel acceptance checks, before any cloud work.

Standalone core checks: `bash scripts/test-core.sh` or `powershell -File scripts/test-core.ps1` if Kotlin CLI and Java are installed. No Android SDK required for those checks.

## Repository safety
Keep repo private. Do not upload personal GPS, account credentials, signing keys or service account keys. No production Firebase project until security rules, emulator tests and explicit approval. See `docs/SECURITY.md`.
