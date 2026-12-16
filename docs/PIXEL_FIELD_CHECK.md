# 8A · Independent Pixel checks

**Pending on both phones.** This first check measures local behavior. It cannot measure peer latency or prove seven-day reliability.

1. Follow the [installation and permission guide](PIXEL_LOCAL_TRIAL.md) on each consenting phone. Use the same verified trial APK. Label results A and B. Keep notes outside Git. Omit addresses, coordinates, routes, screenshots, identifiers and exact times.
2. Check denial, then grant access only if willing. Confirm no automatic start. In separate short sessions test notification Stop and in-app Stop. Check notification removal, cleared diagnostics and no restart on reopen. If a control fails or the ongoing notification disappears during tracking, stop, revoke access and investigate before continuing.
3. With the trial stopped, measure a baseline using the same phone, screen use, duration and movement pattern as the trial. Record battery percent before and after. Alternate baseline and trial order on the repeat. Keep normal power settings and disconnect charging throughout.
4. Start Balanced outdoors. Record first accepted fix time and accuracy. After acquisition, spend ten minutes stationary with screen off. Check mode, target interval, fix age and counters. Walk for five minutes with screen off. Stop walking before looking at the display. Record the same measurements immediately, **before pressing Stop**. Mark an unobserved transition unknown. A target interval alone cannot confirm actual delivery.
5. Repeat once per phone under similar conditions. Discard charging runs. Finish with the cleanup steps in the guide.

## Private worksheet

Copy one row per paired baseline and trial. Use unknown for missing values.

| Phone / run | Android / build | Denial + both stops + reopen | First fix s / accuracy m | Still mode / target s / age s / accepted / rejected | Walk mode / target s / age s / accepted / rejected | Baseline % start → end | Trial % start → end | Trial µAh / minutes |
|---|---|---|---|---|---|---|---|---|
| A1 | | | | | | | | |
| A2 | | | | | | | | |
| B1 | | | | | | | | |
| B2 | | | | | | | | |

Compare the increase in accepted samples and changes in mode on each phone. Repeat missing fixes, old samples or unchanged modes before changing policy. Report recurring failures separately by phone. Whole-device percentage drops can be too coarse for short runs. Never treat a zero change as proof of zero usage or extrapolate to a day.

## Decision after the short trial

Require both phones to pass the control checks and demonstrate fresh screen-off samples before proceeding to longer trials. Investigate discrepancies first. For 8B, plan seven days of matched baseline and tracking windows per phone, recording duration, battery percentage-point drop per hour, time to first fix and missed motion changes. Compare each phone against its own baseline. Separately test permission loss, offline use, reboot and force-stop with no silent restart. Peer latency needs a future authorized connected build.
