# Project status — 2026-12-11
Version 0.2.0 development candidate. Phase 0 documentation drafted. User reports Phase 1 GitHub Actions green (run 48849976397); no authenticated repo access to verify logs. Keep successful Gradle 8.11.1 baseline; dependency modernization and official wrapper deferred. Pixel simulator smoke test still pending.

## Phase 2 implementation (pending CI and device acceptance)
Local Android Fused Location Provider, activity transition/periodic recognition, consent + precise location/activity/notification permission gate, user-started location foreground service, visible Stop action, in-memory session adapter, battery-aware policy and diagnostic UI. Original synthetic simulator preserved. No direct network permission, cloud, persistent GPS history, geofence, quiet hours or auto-start. No real data collected in authoring environment. Phase 3 policy integrated early; actual movement and battery behavior unverified.

## Verified
49 standalone Kotlin checks passed (37 original + 12 local session checks) with Kotlin CLI 1.9.0/JDK 21. See docs/PHASE_2_CORE_TEST_RESULTS.txt. Full Android compilation, merged manifest, lint and Pixel behavior not verified here; no SDK or Gradle. No Firebase resources or charges.

## Next steps
1. Apply Phase 2 overlay to feature branch in private repo. Keep successful root CI unchanged. Run CI, verify 49 checks, assemble, lint and artifact. Fix build issues before installing.
2. Test on both Pixels with each user's consent. Run docs/PHASE_2_LOCAL_TRACKING.md checklist. Confirm stop, permissions, movement, stationary cadence, screen-off, no persistence and no auto-start. Record safe diagnostics only. Finish Phase 1 smoke test and Phase 2 acceptance; then complete Phase 3 reliability gate.
3. Decide geofence/quiet hours, temporary local boost, battery targets and retention before implementing remaining Phase 3/6/7 features. Do not transmit real locations or provision/enable paid Firebase until explicitly approved and security gates pass.

## Open decisions
Pixel models/OS, final app ID, history retention 30 vs 90 days, quiet hours, pairing, map billing, notification behavior. Balanced default; responsive optional, not user-confirmed. No automatic restart or custom battery bypasses. No history/queue until persistence and revocation design accepted.
