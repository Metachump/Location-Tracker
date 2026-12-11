# Project status — 2026-12-11
Version 0.3.0 development candidate. User reported green GitHub Actions for Phase 1 (run 48849976397) and Phase 2 after the explicit SecurityException cleanup fix. No authenticated repo access to verify actual logs or merge state. Phase 1/2 build acceptance reported; physical Pixel acceptance remains open. Keep successful Gradle 8.11.1 baseline and root CI unchanged. Dependency modernization and official wrapper deferred.

## Phase 3 implementation (pending CI and device acceptance)
Native service uses confidence-aware motion fusion, expires stale activity evidence, and requires two fresh accurate speed observations to override inconsistent sensor evidence. Configurable saved cadence preferences (saver, balanced, responsive), configurable low-battery threshold, optional local-clock quiet hours after two hours still, explicit five-minute local boost, bounded coordinate-free transition diagnostics and estimated writes/day. Original simulator and Phase 2 permission fix preserved. Only preferences are persisted; consent/session/coordinates are never persisted. No direct internet, cloud, history, background permission or auto-start. See docs/PHASE_3_ADAPTIVE_TRACKING.md.

## Verified
70 standalone Kotlin checks passed (49 regression + 21 Phase 3) with Kotlin CLI 1.9.0/JDK 21. See docs/PHASE_3_CORE_TEST_RESULTS.txt. Full Android compile/lint and real Pixel behavior not verified here. No Firebase resources or charges. Phase 2 lint warning review remains open.

## Next steps
1. Ensure Phase 2 PR merged and remote main green; apply Phase 3 patch on a feature branch. Run CI, verify 70 checks, assemble, lint and artifact. Do not overwrite successful root CI or permission fix.
2. Run Phase 1/2/3 device acceptance checks on both consenting Pixels. Test settings, permission changes, movement, screen-off, quiet/boost, battery, stop/clear and no restart. Review lint warnings and measure battery with baseline. Do not upload personal sensor/location data.
3. Phase 4: design local emulator backend, authorization and mutual pairing, replay prevention, revocation and durable queue semantics. No real location transmission, production Firebase deployment or paid billing without explicit approval and security tests.

## Open decisions
Pixel models/OS, final app ID, history retention 30 vs 90 days, final quiet hours and cadence settings, geofencing, map billing, notifications, production signing. Quiet hours off by default; balanced default; saver and responsive optional. Geofences and saved places not native yet. No automatic restart or battery bypass. Movement confidence thresholds are proposed and must be field-tested. GPS fix acceptance ceiling remains 100 m; stricter accuracy applies to speed inference only.

## Phase 4.1–4.2 candidate — emulator foundation (2026-12-11)
User reported Phase 3 recovery/merge and CI successful; remote repository not independently verified. Reconstructed Phase 3 regression: 70 Kotlin checks passed. New separate Firebase emulator lab: 10 offline Node checks passed; 27 Auth/Firestore integration checks authored, NOT run here (npm DNS unavailable). CI workflow `Firebase emulator security` pending. Android code, Gradle and prior CI unchanged. No Firebase production resources, actual location data or billing. Pairing requires separate synthetic Auth identities; invitee accepts within 24 h, either can revoke. See docs/PHASE_4_1_2_EMULATOR_BACKEND.md. Next: validate both workflows, merge, then Phase 4.3 emulator-only Android adapter/account UI and synthetic synchronization. Physical testing remains open.
