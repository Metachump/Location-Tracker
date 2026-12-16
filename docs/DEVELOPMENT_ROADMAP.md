# Roadmap and acceptance gates
| Phase | Scope | Gate |
|---|---|---|
| 0 | Requirements + repo | User reviews defaults; private repo synced |
| 1 | Build + offline demo | Core checks + Android assemble/lint + Pixel demo pass |
| 2 | Local Android location adapters | Consent/permissions, notification, start/stop, activity/geofence events, stale data tests |
| 3 | Adaptive integration | Screen-off/movement/traffic/quiet/low battery tests; core integrated |
| 4 | Secure backend | Emulator rules denial tests, pairing, revocation, atomic offline retry; no real data until approved |
| 5 | Live map | Both opt-in, freshness/accuracy, peer status, no stale-as-live display |
| 6 | Geofence alerts | Arrival/departure deduplication and late/missed event behavior |
| 7 | History | Query/pagination, trip summaries, retention/delete, privacy tests |
| 8 | Reliability | Two Pixels, seven-day battery and latency comparison, offline/reboot/force-stop tests |
| 9 | Private deployment | Signed APK, secure signing key backup, update procedure and rollback plan |

Phase 3 pure policy component was implemented early; phases not yet accepted. Do not confuse simulator with a functioning location app.


## Reliability preparation

Start [8A physical checks](PIXEL_FIELD_CHECK.md) alongside [8C backend planning](PRIVATE_BACKEND_PLAN.md). Use the measurements for 8B battery tuning. These workstreams leave the earlier acceptance gates open.
