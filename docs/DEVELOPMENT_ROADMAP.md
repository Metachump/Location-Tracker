# Development roadmap and acceptance gates

Use sequential major phases and descriptive PR titles. Historical nested identifiers in old commits and documents remain traceable but are not used for new work. Implementation of a synthetic feature is not physical or production acceptance.

| Phase | Milestone | Status and remaining gates |
|---|---|---|
| 1 | Project foundation and architecture | Implemented; public source approved, private operation required |
| 2 | Native Android application | Offline implementation exists; physical preview checks open |
| 3 | Adaptive location tracking | Policy and local Android implementation exist; physical cadence and battery evidence open |
| 4 | Family interface and map prototype | Offline and synthetic maps implemented; actual peer map acceptance open |
| 5 | Geofence and location history prototypes | Fictional interfaces and policy implemented; no persistent real history or OS geofences |
| 6 | Secure backend and encrypted communication | Synthetic gateway and encrypted relay implemented; no live data |
| 7 | Identity, device authorization and retirement contracts | Implemented through PR #80, six PR and four post-merge checks passed |
| 8 | Backend integration and security | Current: bundled replacement/retirement integration and scoped local operator issuance merged; offline identity presentation contract merged; synthetic Android Keystore adapter merged; isolated sign-in, simulated owner review/provisioning and signed metadata authored (CI pending); remaining private provisioning and security/rollback/recovery validation |
| 9 | Physical device testing and battery optimization | Parallel: Pixel A first; independent permission, Stop, cadence, reboot and matched seven-day battery evidence |
| 10 | Cloud hosting and security validation | Upcoming: public-repo review, free-tier configuration, access and quota gates, explicit deployment approval and hosted fictional test |
| 11 | Connected Android application | Upcoming: identity, enrollment, keys, encrypted communication and revocation-first reconnect; synthetic APK |
| 12 | Two-device acceptance | Upcoming: B essential compatibility and own consent; both-device verification, delivery, latency, Stop/unpair and reconnect; explicit separate approval before real data |
| 13 | Private production release | Upcoming: signing, private installation/update/rollback, security/privacy acceptance and verified cost |
| 14 | Advanced features and optimization | Proposed after initial working release: actual geofences, persistent history/trips, battery and UI refinements; review retention and user preferences first |

## Acceptance and sequencing

Phase 8 and 9 can proceed in parallel. A's independent test results do not establish B's hardware performance. B completes essential installation, permission, consent, Stop and own-key checks, then both phones perform genuinely paired tests. See [physical checks](PIXEL_FIELD_CHECK.md) and [local trial](PIXEL_LOCAL_TRIAL.md). Preserve all six PR suites.

Phase 8: bundled runtime integration merged in PR #80; Pixel Trial diagnostic control merged in PR #82. Scoped operator issuance merged in PR #83; PR #84 dependency upgrade merged; both passed all ten associated workflows. Offline [Android identity presentation contract](ANDROID_IDENTITY_PRESENTATION.md) merged in PR #85, all six PR and four main workflows passed. Synthetic Android Keystore adapter merged in PR #86, all six PR and four main workflows passed. [Offline synthetic sign-in, owner review and signed metadata](ANDROID_SIGN_IN_PROVISIONING.md) authored; paired emulator CI must verify screen lifecycle, enrollment/renewal, restart, tamper and missing-key denial. Next: private independent provisioning configuration and trusted registry receipt/inspection review, security/rollback/recovery/retention validation. Real owner authentication and registry commitment are not accepted by the same-app fixture. PR numbers are not reservations. Historical Phase 8C documents, including [connected-alpha architecture](CONNECTED_ALPHA_ARCHITECTURE.md), [replacement](DEVICE_REPLACEMENT.md) and [retirement](EMERGENCY_RETIREMENT.md), retain technical detail. See [runtime integration](DEVICE_RUNTIME_INTEGRATION.md).

Phase 10 must verify secret scanning/push protection, dependency alerts, outside-contributor workflow approval, least-privilege permissions, action pinning, history/artifact audit and temporary deployment credential cleanup. Public source and fictional CI accepted 2026-12-18; private provisioning and operation mandatory. Settings and cleanup not yet verified. No provider deployment, paid billing or real location transmission without explicit authorization. A previously uploaded disabled Worker version does not establish hosted activation.

Do not confuse the simulator or emulator lab with a functioning two-phone location application. Do not erase or roll back registry to recover access. Real lost-device recovery requires a separately reviewed design; retirement is denial-only. Current report lease, consent and privacy guarantees remain mandatory.
