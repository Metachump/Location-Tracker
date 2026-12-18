# Family Location Tracker

Private two-Pixel, mutually authorized location sharing project. The family app is a 0.5.0-alpha.2 offline preview and the debug emulator lab is 0.5.0-alpha.4. This is not yet a functioning two-phone sharing app. No real locations are shared, and no production backend, billing or deployed rules exist.

## Development roadmap

The full gates live in [docs/DEVELOPMENT_ROADMAP.md](docs/DEVELOPMENT_ROADMAP.md). No phase has been formally accepted yet. Much of the work runs early on fictional data, while the physical Pixel and production gates stay open. [PROJECT_STATUS.md](PROJECT_STATUS.md) has the latest results and [CHANGELOG.md](CHANGELOG.md) lists the changes.

| Phase | Scope | Acceptance gate | Current state |
|---|---|---|---|
| 0 | Requirements and repository | User reviews defaults; source repo synced | Public source repository; private operation required. See [requirements](docs/REQUIREMENTS.md), [architecture](docs/ARCHITECTURE.md) and [AGENTS.md](AGENTS.md). |
| 1 | Build and offline demo | Core checks, Android assemble/lint and a Pixel demo pass | CI builds, lints and runs the standalone core checks on every change. Pixel demo acceptance is open. |
| 2 | Local Android location adapters | Consent and permissions, notification, start/stop, activity/geofence events, stale data tests | Local-only tracking with explicit consent, a foreground notification and motion recognition ([Phase 2](docs/PHASE_2_LOCAL_TRACKING.md)). A separate [Pixel local trial](docs/PIXEL_LOCAL_TRIAL.md) APK is built in CI. Physical results are pending. |
| 3 | Adaptive integration | Screen-off, movement, traffic, quiet hours and low battery tests; core integrated | Confidence-aware motion fusion, saved cadence, quiet hours and local boost ([Phase 3](docs/PHASE_3_ADAPTIVE_TRACKING.md), [tracking engine](docs/TRACKING_ENGINE.md)). Walking and driving target five seconds. Stationary uses 60/75 seconds, with a five-second minimum. Physical tests are pending. |
| 4 | Secure backend | Emulator rules denial tests, pairing, revocation, atomic offline retry; no real data until approved | Emulator-only Firebase Auth and Firestore lab with rules tests ([4.1–4.2](docs/PHASE_4_1_2_EMULATOR_BACKEND.md)), synthetic sync ([4.3](docs/PHASE_4_3_SYNTHETIC_SYNC.md)), security and cost hardening ([4.4A](docs/PHASE_4_4_SECURITY_COST.md)), event listeners ([4.4B](docs/PHASE_4_4B_EVENT_SYNC.md)), a [durable synthetic outbox](docs/SYNTHETIC_DURABLE_OUTBOX.md) and [synthetic receipts](docs/ANDROID_SYNTHETIC_RECEIPTS.md). No production project. |
| 5 | Live map | Both opt in; freshness/accuracy, peer status, no stale-as-live display | Offline family map preview ([5.1](docs/PHASE_5_1_FAMILY_MAP.md)), geographic overview ([5.2](docs/PHASE_5_2_GEOGRAPHIC_MAP.md)), paired synthetic map in the emulator lab ([5.3](docs/PHASE_5_3_SYNTHETIC_MAP.md)), and offline street-map trials ([5.4](docs/PHASE_5_4_STREET_MAPS.md), [Monaco](docs/PHASE_5_4B_MONACO.md), [Alexandria](docs/PHASE_5_4C_ALEXANDRIA.md), [live synthetic street map](docs/LIVE_SYNTHETIC_STREET_MAP.md)). Freshness labels mark reports as last known at 90 seconds and hides them at 120. |
| 6 | Geofence alerts | Arrival/departure deduplication and late/missed event behavior | Core [geofence alert policy](docs/GEOFENCE_ALERTS.md), plus fictional Places and alerts in the preview and paired lab. No OS geofences or system notifications yet. |
| 7 | History | Query/pagination, trip summaries, retention/delete, privacy tests | Fictional, session-only trip history and replay in the preview and paired lab. No stored history, queries or retention yet. |
| 8 | Reliability | One Pixel for initial independent controls, seven-day battery and offline/reboot/force-stop; both for genuine peer acceptance | In progress as independent workstreams. **8A** [physical Pixel checks](docs/PIXEL_FIELD_CHECK.md) can start on one available Pixel now; both-phone peer acceptance remains pending. **8B** battery tuning will use the 8A measurements. **8C** [private backend design](docs/PRIVATE_BACKEND_PLAN.md) is planning only, backed by paired emulator tests, including forced process interruption and restart. See also the [Alexandria Pixel benchmark](docs/ALEXANDRIA_PIXEL_BENCHMARK.md). |
| 9 | Private deployment | Signed APK, secure signing key backup, update procedure and rollback plan | Not started. See [deployment notes](docs/DEPLOYMENT.md) and [cost model](docs/COST_MODEL.md). |

The six initial 8C security-transition evidence increments have merged. The [connected-alpha integration blueprint](docs/CONNECTED_ALPHA_ARCHITECTURE.md) proposes the next increments, 8C.7–8C.11. Device-specific backend enforcement, durable integration, physical acceptance and explicit deployment approval remain open.

The [integrated synthetic sharing increment](docs/INTEGRATED_SYNTHETIC_SHARING.md) adds a durable signed gateway lifecycle, host-side source-to-map prototype and a separate two-emulator Android smoke exercise. New-path Android recovery, physical acceptance, privacy and deployment remain open.

Do not confuse the simulator, preview or emulator lab with a working location-sharing app.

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
