# 8A · Single-Pixel-first field checks

**Policy approved by user after PR #75:** one available consenting physical Pixel (A) is the primary acceptance device for independent local behavior. Do not wait for B for these checks, 8B baseline/tuning or backend development. No new physical tracking results reported yet. Prior Alexandria map benchmark on one Pixel is not sensor acceptance. No app change or permission weakening.

## What evidence needs which device?

| Gate | Pixel A alone | Pixel B / genuine two-phone gate |
|---|---|---|
| Offline installation, preview/UI, settings, permission denial, visible consent and Start, foreground notification and both Stop controls | Full initial test | Brief independent install/consent/Stop compatibility check before B uses tracking; repeat failures/model-specific behavior |
| Local sensor acquisition, motion/cadence, stale samples, quiet/boost, screen-off, low battery, reboot/force-stop, permission loss | Full initial test | Repeat only model/OS-specific issues or a failed basic compatibility check |
| Battery and offline map measurements | Matched baseline/trial repetitions and seven-day windows on A can guide initial tuning | Do not extrapolate A's battery/latency to B; B-specific measurement if needed for B claims |
| Physical Android key generation, own-account auth, enrollment, own start/stop and local recovery | One device once a separately reviewed synthetic connected build exists | B independently authenticates, verifies its key and consents before enrollment; no proxy consent |
| Two-role protocol, access denial, concurrency, replay, expiry and loss scenarios | CI two-emulator/host fixtures continue | No replacement of real two-device acceptance |
| Mutual fingerprint/key confirmation, encrypted bidirectional delivery, A→B/B→A latency, peer map freshness, independent Stop/unpair and offline/reconnect/revocation observed by the other phone | Partial/synthetic evidence only | Both distinct physical phones and independently consenting owners required before shared use |

The available Pixel can satisfy independent functional acceptance; it cannot establish behavior for another hardware/OS configuration or end-to-end two-phone acceptance. Device B is not required to duplicate the entire development matrix.

## First session: offline Pixel Trial

1. Follow the [installation and permission guide](PIXEL_LOCAL_TRIAL.md) on A. Use the verified isolated trial APK from a successful Build and test run. Keep private notes outside Git. No addresses, coordinates, routes, screenshots, identifiers or exact times in reports.
2. **Safety controls before sensor testing:** with access missing, check no start, deny a permission and verify tracking remains stopped. Grant precise location while using, physical activity and notifications only if opting in. Verify permissions alone start nothing. Test notification Stop and in-app Stop in separate short sessions. Confirm notification removal, cleared diagnostics and no restart on reopen. If a stop control fails or notification disappears during tracking, stop/revoke access and investigate before continuing.
3. With the trial stopped, measure a baseline using the same phone, screen use, duration and motion pattern as the trial. Record battery percentage before/after. Unplug throughout. Keep normal device power settings; no battery bypass. Alternate baseline and trial order for the repeat.
4. Start Balanced outside, only with on-device consent. Record first accepted fix time (seconds) and estimated accuracy (meters). After acquisition, spend ten minutes stationary with screen off. While stationary, check effective mode, target interval, fix age and accepted/rejected counters. Walk for five minutes with screen off. Before reviewing the display stop walking; record the same values immediately before Stop. Mark unobserved transitions unknown. A target interval alone cannot prove real callback cadence. A local report count is not a transmitted report.
5. Repeat on A under similar conditions, alternating order. Discard charging runs. Use the cleanup guide; don't share actual location or raw device logs. B is not a prerequisite for investigating results or extending A's testing.

## Follow-on checks on A (separate sessions)

- Offline/airplane mode: check safe behavior if a fused fix is unavailable; no false fresh fix. Restore original connectivity/Location settings after the run. Google Play services may independently manage its own network/location behavior; this APK has no direct Internet permission and sends no app reports.
- Revoke a required permission while a session is active; check collection stops/blocked. Force-stop from system settings and reboot in separate runs; confirm no silent restart on reopening. Restore settings and explicitly consent to each new session.
- Preset and custom cadence changes/saved preferences, quiet window/exit and boost expiry/cancel; low battery only when observed naturally. Verify boost does not restart collection; check the reported target under the selected preset. Do not induce unsafe driving or battery depletion. Driving test is optional until safely available; only a passenger or parked user reviews any readings.
- Seven-day matched baseline/tracking windows on A for 8B; record time-to-first-fix, missed transitions, battery percentage-point drop/hour and aggregate counts. No extrapolated whole-day or B-specific claims from short trials.

## Private worksheet

Use one row per matched baseline/trial and `not run` or `unknown` for missing values. Label A and optionally B. Keep local, not in Git. The app clears diagnostics when stopped; record aggregate values before Stop.

| Phone / run | Android / APK build | Denial + both stops + reopen | First fix s / accuracy m | Still mode / target s / age s / accepted / rejected | Walk mode / target s / age s / accepted / rejected | Baseline % start → end | Trial % start → end | Trial µAh / minutes |
|---|---|---|---|---|---|---|---|---|
| A1 | | | | | | | | |
| A2 | | | | | | | | |
| B (optional separate compatibility/measurement) | | | | | | | | |

For each control and follow-on test report PASS, FAIL, INCONCLUSIVE or NOT RUN. A required control failure blocks that device; unknown sensors or timing are not a pass. Compare accepted sample increases, age and mode, repeat missing fixes/stale samples/unchanged modes before changing policy. Whole-device charge measurements may be coarse; zero change is not zero use.

## Decision gates

After A passes local consent/Stop/no-auto-restart and demonstrates fresh screen-off samples, accept initial independent local behavior in its tested configuration and proceed with longer A trials and backend work. Do not mark physical pair or B-specific acceptance complete. B must independently install the intended build, opt in, verify its own permission and notification/Stop/no-auto-start behavior and enroll its own key before participating. Genuine two-phone acceptance must pass on both before real sharing. No current field test authorizes new cloud deployment, billing or real-location transmission.
