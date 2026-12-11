# Family Location Tracker
Private two-Pixel, mutually authorized location sharing project. Version 0.1.0 development starter; NOT a functioning tracker yet.

## What works
Pure Kotlin adaptive policy engine and 37 executable checks (tested with Kotlin 1.9/JDK 21 in the authoring environment). No live location, personal data, accounts, Firebase or network calls. Android Compose simulator and Gradle/CI scaffold are drafted but unbuilt.

## Start on another computer
1. Clone private GitHub repository (or extract this ZIP). Read `PROJECT_STATUS.md` and `AGENTS.md`.
2. Install Android Studio supporting AGP 8.9, Android SDK 35 and JDK 17. Open this directory, not the app subdirectory. The pinned build uses Gradle 8.11.1; no wrapper binary is included. Install Gradle 8.11.1 or generate the wrapper with that installation: `gradle wrapper --gradle-version 8.11.1`. Commit the generated wrapper after checking it. If using Android Studio first, configure Gradle to use an installed 8.11.1 distribution. Do not blindly upgrade versions.
3. Run `gradle :core:check :app:assembleDebug :app:lintDebug` or the equivalent wrapper command (`.\gradlew.bat` on Windows). The GitHub Actions workflow is configured to do the same, but has not been run yet.
4. Install the debug simulator on a Pixel/emulator only after build succeeds. It uses synthetic data and intentionally requests no permissions.
5. Read `docs/DEVELOPMENT_ROADMAP.md`. Next gate: successful Android/CI build; then implement local, consent-gated Android adapters.

Standalone core checks: `bash scripts/test-core.sh` or `powershell -File scripts/test-core.ps1` if Kotlin CLI and Java are installed. No Android SDK required for those checks.

## Repository safety
Keep repo private. Do not upload personal GPS, account credentials, signing keys or service account keys. No production Firebase project until security rules, emulator tests and explicit approval. See `docs/SECURITY.md`.
