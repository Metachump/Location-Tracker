# Adaptive tracking policy
| Mode | Balanced sample/upload | Responsive sample/upload |
|---|---|---|
| Acquiring/unknown | 15s / 30s | same |
| Stationary | 10m / 10m | 60s / 60s |
| Stationary at saved place | 15m / 15m | 60s / 60s |
| Quiet window + 2h still | 30m / 30m | same |
| Walking | 15s / 30s | 10s / 10s |
| Running/cycling | 5s / 15s | same |
| Driving | 5s / 15s | 5s / 5s |
| Local opt-in live boost | 5s / 5s, max 5min | same |

Three minutes continuous STILL before downgrading; UNKNOWN never establishes stillness. Motion and geofence exit wake policy immediately, subject to OS event delivery. Geofence does not override movement. GPS speed fallback if accurate and recent. Low battery <=15% (unless charging): moving floor 60s, stationary floor 15m; reject new boost at low battery. Filter invalid/stale/future/inaccurate coordinates; while waiting for fresh fixes use 15s capture age max; normal max 60s. Heartbeat without coordinates must never update last captured location. History deduplication uses distance >= max(25m, both accuracies), min 15s active/30s walking. Motion changes may cause additional uploads. Pause clears in-memory state. Actual scheduling, timeout/backoff, transition receiver, persistent queue, cloud revoke, and local state lifetime are adapter work, not implemented. Current policy relies on adapter supplying last known activity on periodic ticks; unknown while moving conservatively retains moving mode. Real devices may require tuning activity confidence, displacement fallback, location freshness and dwell thresholds.
