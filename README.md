# Family Location Tracker
Private two-Pixel, mutually authorized location sharing project. Version 0.3.0 adaptive tracking candidate; not a functioning two-phone sharing app yet.

## What works
Pure Kotlin adaptive policy and local session adapter, 70 executable checks (tested with Kotlin 1.9/JDK 21). User reported Phase 1 CI green. Phase 2 adds native local-only tracking, explicit consent, foreground notification, motion recognition and diagnostics; Phase 2 Android CI passed per user; Pixel testing pending. Phase 3 adds confidence-aware motion fusion, saved cadence settings, optional quiet hours, local boost and non-coordinate diagnostics; Phase 3 CI pending. No accounts, Firebase, direct network calls or location-history persistence. See `docs/PHASE_2_LOCAL_TRACKING.md`.

## Start on another computer
1. Clone private GitHub repository (or extract this ZIP). Read `PROJECT_STATUS.md` and `AGENTS.md`.
2. Install Android Studio supporting AGP 8.9, Android SDK 35 and JDK 17. Open this directory, not the app subdirectory. The pinned build uses Gradle 8.11.1; no wrapper binary is included. Install Gradle 8.11.1 or generate the wrapper with that installation: `gradle wrapper --gradle-version 8.11.1`. Commit the generated wrapper after checking it. If using Android Studio first, configure Gradle to use an installed 8.11.1 distribution. Do not blindly upgrade versions.
3. Run `gradle :core:check :app:assembleDebug :app:lintDebug` or the equivalent wrapper command (`.\gradlew.bat` on Windows). The GitHub Actions workflow is configured to do the same, and the user reported a successful Phase 1 run. Phase 2 CI passed per user; Phase 3 CI pending.
4. Install the debug APK on a consenting Pixel only after build and lint succeed. The simulator uses synthetic data; local tracking requires consent and runtime permissions.
5. Read `docs/DEVELOPMENT_ROADMAP.md`. Next gate: Phase 3 CI + both Pixel acceptance checks. See `docs/PHASE_3_ADAPTIVE_TRACKING.md`.

Standalone core checks: `bash scripts/test-core.sh` or `powershell -File scripts/test-core.ps1` if Kotlin CLI and Java are installed. No Android SDK required for those checks.

## Repository safety
Keep repo private. Do not upload personal GPS, account credentials, signing keys or service account keys. No production Firebase project until security rules, emulator tests and explicit approval. See `docs/SECURITY.md`.

### Phase 4.1–4.2 emulator-only backend lab
See [backend lab documentation](docs/PHASE_4_1_2_EMULATOR_BACKEND.md). Run `cd firebase && npm test` for offline checks. Install the locked CLI with `npm ci --ignore-scripts` in `firebase`, then use `npm run test:emulator` for Auth and Firestore integration tests, and `npm run demo` for the synthetic pairing lifecycle. No production project or Android internet permission is required. The separate Firebase emulator security CI workflow must pass before merging.

### Phase 4.3 synthetic synchronization lab
Separate debug-only Android module `:emulatorlab` for two Android emulators on a trusted local host. No location permission or actual coordinates; original Android tracker remains offline. See [Phase 4.3 lab guide](docs/PHASE_4_3_SYNTHETIC_SYNC.md) for configuration, test gates and limitations.

### Phase 4.4A security and cost hardening
See [Phase 4.4A guide](docs/PHASE_4_4_SECURITY_COST.md). Emulator-only adaptive polling, session expiry, read backoff, per-share server publication limits and cost planning. Event listeners, secure token refresh and production gates remain open. No actual GPS transmission.

### Phase 4.4B candidate
Synthetic lab adds SDK Auth and foreground Firestore listeners while retaining conditional REST publication. See [Phase 4.4B design and runtime acceptance](docs/PHASE_4_4B_EVENT_SYNC.md). No real GPS transmission or production setup.

### Phase 5.1 family map preview (v0.5.0-alpha.1 candidate)
The default `:app` screen is a fictional offline Family Map with selectable member markers, accuracy rings, member status, controlled time/sample scenarios, fit/zoom and Map/History/Places/Settings navigation. Existing local GPS diagnostics and policy simulator remain accessible; no real locations are fed to the map. See [Phase 5.1 design and acceptance](docs/PHASE_5_1_FAMILY_MAP.md). Geographic map integration and live authorized synthetic data are deferred. All three CI workflows must pass for the actual new commit.

### Phase 5.2 geographic overview (candidate)
The default family map now uses bundled Natural Earth country outlines with fictional member samples. Drag/pinch or use zoom buttons, fit both, select a member, follow, or switch to the original fictional grid. No street-level tiles or external network requests are used. See [Phase 5.2](docs/PHASE_5_2_GEOGRAPHIC_MAP.md) for provenance and manual acceptance checks. Production Firebase and real GPS sharing remain disabled.

### Phase 5.3 synthetic family map
The debug-only Android emulator lab now renders server-confirmed synthetic reports on the shared offline map. The main app remains offline. See [setup, timing and acceptance checks](docs/PHASE_5_3_SYNTHETIC_MAP.md).
