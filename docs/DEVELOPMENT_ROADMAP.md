# Roadmap and acceptance gates
| Phase | Scope | Gate |
|---|---|---|
| 0 | Requirements + repo | User reviews defaults; public source repo synced, private operation |
| 1 | Build + offline demo | Core checks + Android assemble/lint + Pixel demo pass |
| 2 | Local Android location adapters | Consent/permissions, notification, start/stop, activity/geofence events, stale data tests |
| 3 | Adaptive integration | Screen-off/movement/traffic/quiet/low battery tests; core integrated |
| 4 | Secure backend | Emulator rules denial tests, pairing, revocation, atomic offline retry; no real data until approved |
| 5 | Live map | Both opt-in, freshness/accuracy, peer status, no stale-as-live display |
| 6 | Geofence alerts | Arrival/departure deduplication and late/missed event behavior |
| 7 | History | Query/pagination, trip summaries, retention/delete, privacy tests |
| 8 | Reliability | One Pixel first for independent controls, seven-day battery and offline/reboot/force-stop; both physical Pixels for bidirectional latency and peer acceptance |
| 9 | Private deployment | Signed APK, secure signing key backup, update procedure and rollback plan |

Phase 3 pure policy component was implemented early; phases not yet accepted. Do not confuse simulator with a functioning location app.


## Reliability preparation

Start [8A physical checks](PIXEL_FIELD_CHECK.md) alongside [8C backend planning](PRIVATE_BACKEND_PLAN.md). Use A's measurements for 8B battery tuning without waiting for B. A's success is not a measurement of B. B independently completes essential compatibility, permission, consent and enrollment controls before participation; two actual phones remain required for physical paired acceptance. These workstreams leave the earlier acceptance gates open.

### Connected alpha preparation (proposed 8C subincrements)

See [connected-alpha architecture](CONNECTED_ALPHA_ARCHITECTURE.md) for detailed gates: 8C.7 blueprint; 8C.8 trusted device authorization; 8C.9 durable lifecycle integration; 8C.10 integrated synthetic source-to-map trial; 8C.11 private deployment readiness review. No real data or cloud deployment before explicit approval and security/physical gates. These do not replace earlier phase acceptance or authorize provider, billing or new product defaults.


Public source development and fictional CI accepted 2026-12-18. Before hosted activation, verify secret scanning/push protection, dependency alerts, outside-contributor workflow approval, least-privilege workflow permissions, action pinning, history/artifact audit and temporary deployment credential cleanup. Settings and cleanup not yet verified.
