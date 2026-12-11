# Test plan
Current: standalone core test runner (70 checks; see PHASE_3_CORE_TEST_RESULTS.txt). CI must run core:check explicitly because the harness is a main function rather than JUnit. Phase 1 CI green per user; Phase 2 CI passed per user; Phase 3 CI and all physical device testing pending. See PHASE_2_LOCAL_TRACKING.md and PHASE_3_ADAPTIVE_TRACKING.md.

Next: activity adapter unit tests with fake clock, out-of-order callbacks, reboot reset, duplicate transition events, missing GPS, expired boost, permission downgrade, request cancellation, rate limits. Queue tests for crash between state/report persistence, atomic enqueue, retry/idempotency, network loss, pause/revoke while offline, stale report rejection. Firebase emulator rules allow/deny matrix for two members and unrelated users, wrong owner, replay, malformed data, denied membership edits. Device tests: screen off, Doze, battery saver, permissions revoked, airplane mode, tunnel/poor GPS, process death, force-stop, reboot, foreground notification and pause. Geofence tests at boundary/accuracy radius. Report capture age and upload delay separately; compare battery against baseline for seven days on both Pixels. Use synthetic or separately consented location data only. No claim of emergency reliability.

## Phase 4.3 synthetic sync
See PHASE_4_3_SYNTHETIC_SYNC.md. CI gate: 76 Kotlin, 16 offline Node, 46 emulator integration checks, original Android and separate synthetic lab compile/lint/APKs. Two Android emulator smoke test and failure/pause/expiry/revocation scenarios remain required; no real data.

## Phase 4.4A candidate
See `docs/PHASE_4_4_SECURITY_COST.md`. Require 87 core checks, 22 offline backend checks and 52 actual emulator integration checks; both Android builds/lint and APK generation. Run emulator smoke tests and inspect APK permission isolation before considering production. Prior physical device tests remain pending.
