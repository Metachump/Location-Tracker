# Phase 3 — Adaptive tracking refinement

Current physical acceptance: [single-Pixel-first field checks](PIXEL_FIELD_CHECK.md) supersede the historical both-devices-first wording below. A can satisfy initial independent functional checks; B must separately consent and pass its essential compatibility checks before joining. Historical cadence values below describe this earlier phase; use the current app's displayed targets.

## Scope and safety
Local-only prototype for two consenting Pixel users, tested independently. Same visible foreground service and permission requirements as Phase 2. No direct application network permission, external sharing, background location permission, persistent coordinates, auto-start, or changes to CI. Only preferences are stored in private SharedPreferences; the app requires consent every session. The existing synthetic simulator remains separate. No remote boost. Stop clears diagnostics, accepted fix and policy state.

## Defaults and validation
Report targets (seconds):

| Mode | Saver | Balanced | Responsive |
|---|---:|---:|---:|
| Driving | 30 | 15 | 5 |
| Walking | 60 | 30 | 10 |
| Running/cycling | 30 | 15 | 15 |
| Stationary | 900 | 600 | 60 |
| Quiet hours | 3600 | 1800 | 1800 |
| Local boost | 5 | 5 | 5 |

Custom moving reports 5–300s, stationary 60–3600s, quiet 60–7200s and at least stationary, battery threshold 5–50%. Sampling remains separate: moving samples can be faster than reports. Config applies to next session. Battery saver at or below chosen threshold, unless charging: at least 60s moving/900s stationary; cancels boost. Quiet hours disabled by default; configurable hour endpoints, local clock (supports midnight crossing), requires two hours of continuous still evidence. Not sleep detection. Movement exits quiet mode; quiet window ending restores ordinary stationary mode. Geofences/saved-place native mode deferred.

## Motion evidence
Transition ENTER is accepted immediately as a recognized sensor event. Periodic classifications require >=75 confidence. Accepted event timestamps are monotonic, in-session, ordered and <=120s old at receipt. Sensor evidence expires after 180s. GPS fallback requires positional accuracy <=30m, known speed uncertainty, <=15s capture age at receipt, and two matching speed observations within 30s. Driving lower-bound speed >=8m/s with uncertainty <=2m/s; walking >=1.5m/s with uncertainty <=0.75m/s. Confirmed GPS evidence expires after 45s. GPS may override STILL or conflicting walking with driving, but not credible cycling/running; low speed alone does not establish stillness. With no fresh credible evidence, reacquire instead of staying indefinitely stationary. Existing 180s still dwell prevents immediate traffic-stop downgrade. Overall GPS fix acceptance ceiling stays 100m, distinct from stricter motion inference threshold. These are heuristics, not guarantees of actual mode.

## Diagnostics
Raw and effective activity, cadence, explanation, last accepted fix age/accuracy, recent 12 mode changes (relative elapsed time, no coordinates), count of would-be reports/history points. Projected writes/day = (reports + would-be history points) * 86400 / session seconds, per device, after five minutes. Short sessions are not full-day forecasts. Actual cloud writes = 0. No diagnostics persist after stop. Polling/timers are best effort and Android can delay events, quiet/boost transitions or callbacks.

## CI gate
Run `gradle --no-daemon :core:check :app:assembleDebug :app:lintDebug`. Expect 70 checks, compile, lint and APK artifact. Preserve Phase 2 permission fix; review remaining warnings. CLI test output is in PHASE_3_CORE_TEST_RESULTS.txt. No Android compile or device test was performed in authoring environment.

## Device acceptance (both Pixels, independently consented)
- Install verified debug APK (a different CI signing key may require uninstalling old debug version; do not remove an app with needed data). Verify app never starts tracking by installation, launch, restart, force-stop recovery or preference save.
- Test all presets, custom intervals and invalid input. Save, restart UI and verify preferences persist; consent does not persist. Verify settings locked during tracking.
- With screen off, test sitting at desk >=5 min, walking, driving (passenger or parked review only), stop at traffic light, arrival and walking again. Confirm mode changes and target intervals; note delays, no personal coordinates. Test inconsistent classifications and stale evidence when possible. Confirm old fixes not treated as new.
- Enable a quiet window for a controlled test with two hours sustained still evidence; verify boundary behavior, movement exit and ordinary cadence after window closes. Quiet disabled by default.
- Request local boost; verify ~5 min expiration, early cancel, low battery cancel and normal cadence restoration while charging. Confirm boost cannot initiate collection after stop. Verify notification Stop and app Stop clear diagnostics; revoke permissions and check collection stops.
- Compare 24h baseline battery drain to 24h each preset with similar screen use/commute, repeat over several days. Log aggregate battery delta, counts, mode durations and errors only; no personal GPS, route or exact places in Git/CI. Unknown evidence fallback may increase battery use; tune only after data.
- Verify merged manifest does not include INTERNET or ACCESS_BACKGROUND_LOCATION and no location is persisted. Review lint warnings and validate both Pixel models/Android versions before accepting device phase.

## Deferred
Mode-specific report accuracy ceilings, stronger movement classifier, geofencing, durable queues, cloud auth, real-time map, sharing, history and production deployment. Need physical tests and explicit authorization before actual location sharing or paid billing.
