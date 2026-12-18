# Family Location Tracker

Private two-Pixel, mutually authorized location sharing project. The family app is a 0.5.0-alpha.2 offline preview and the debug emulator lab is 0.5.0-alpha.4. This is not yet a functioning two-phone sharing app. No real locations are shared, and no production backend, billing or deployed rules exist.

## Development roadmap

The [development roadmap](docs/DEVELOPMENT_ROADMAP.md) is the source of truth for the 14 sequential phases. [PROJECT_STATUS.md](PROJECT_STATUS.md) records verified results and [CHANGELOG.md](CHANGELOG.md) lists changes. Implemented offline or synthetic features do not imply physical or production acceptance.

| Phases | Milestone | Status |
|---|---|---|
| 1–5 | Foundation, native Android, adaptive tracking, family map, Places and History prototypes | Implemented offline/fictional; physical gates open |
| 6–7 | Signed encrypted backend, identity, device replacement and retirement contracts | Synthetic implementation; PR #80 green |
| 8 | Backend integration and security | Current: [device runtime integration](docs/DEVICE_RUNTIME_INTEGRATION.md) |
| 9 | Physical tests and battery tuning | Parallel: [Pixel A first](docs/PIXEL_FIELD_CHECK.md), [offline trial](docs/PIXEL_LOCAL_TRIAL.md) |
| 10–12 | Hosted synthetic validation, connected Android and paired acceptance | Upcoming; explicit authorization required |
| 13–14 | Private production release and advanced features | Upcoming; real-data gates, signing, retention and cost review |

Technical history remains in the linked roadmap and historical phase documents. Do not confuse the simulator, preview or emulator lab with a working location-sharing app. The closed Worker version is not hosted activation.

## Modules

- `:core` is pure Kotlin policy: adaptive cadence, freshness, map, geofence and history logic. Its standalone checks run as `:core:check`.
- `:app` is the offline family preview and local tracking diagnostics, plus the separate `pixelTrial` build. It has no Internet access.
- `:emulatorlab` is a debug-only synthetic sync lab for two Android emulators against the local Firebase emulators. Location stays off and all data is fictional.
- `:mapbenchmark` is the offline Alexandria map benchmark for physical Pixels.
- `firebase/` holds the emulator rules, offline checks and integration tests for the demo project `demo-family-tracker`.

## Continuous integration

Six GitHub Actions workflows must pass on the exact commit before merging:

- Build and test
- Android synthetic emulator lab
- Firebase emulator security
- Family preview UI
- Paired family exchange, which uses two disposable emulators and includes the process-interruption test
- Cloudflare local backend

## Start on another computer

1. Clone the GitHub source repository. Read `PROJECT_STATUS.md` and `AGENTS.md`.
2. Install Android Studio supporting AGP 8.9, Android SDK 35 and JDK 17. Open this directory, not the app subdirectory. The build is pinned to Gradle 8.11.1 and no wrapper binary is included. Install Gradle 8.11.1, or generate the wrapper with `gradle wrapper --gradle-version 8.11.1` and commit it after checking. Do not blindly upgrade versions.
3. Run `gradle :core:check :app:assembleDebug :app:lintDebug`, or `.\gradlew.bat` on Windows if you generated the wrapper.
4. Install the debug APK on a consenting Pixel only after build and lint succeed. The simulator uses synthetic data, and local tracking requires consent and runtime permissions.
5. For the Firebase emulator lab, run `npm ci --ignore-scripts` in `firebase`. Then use `npm test` for offline checks, `npm run test:emulator` for rules and integration tests, and `npm run demo` for the synthetic pairing lifecycle.

The standalone core checks run with `bash scripts/test-core.sh` or `powershell -File scripts/test-core.ps1` if the Kotlin CLI and Java are installed. No Android SDK is required for those checks.

## Repository safety

Public source and fictional CI are user-approved; application operation and provisioning remain private. Keep private operational configuration, real identity records and all secrets outside Git and CI. Review outside contributions and workflow permissions; audit history, artifacts and secret protections before live activation. Do not upload personal GPS, account credentials, signing keys or service account keys. Do not create a production Firebase project, deploy rules or enable billing until security rules, emulator tests and explicit approval are in place. See [docs/SECURITY.md](docs/SECURITY.md) and [docs/TEST_PLAN.md](docs/TEST_PLAN.md).
