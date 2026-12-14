# Geofence alert policy (Phase 6, core only)
Pure Kotlin in core/GeofenceAlerts.kt. No OS geofences, storage, notifications, network or real locations. Adapter work is still open.

| Rule | Behavior |
|---|---|
| First sighting | Sets inside or outside silently. Never alerts. |
| Boundary | Confident inside needs distance <= radius - accuracy. Confident outside needs distance >= radius + accuracy. Between them nothing changes. |
| Confirmation | 2 consecutive confident fixes spanning at least 30 s. One outlier clears the candidate. |
| Cooldown | 120 s per place after any alert. A confirmed change waits, then emits once. |
| Rejected fixes | Non-finite, out of range, accuracy over 100 m, future, older than 120 s at arrival, repeated or out of order. |
| Missed time | A gap over 900 s between accepted fixes discards pending candidates. Known state is kept. |
| Places | Radius 25-5000 m, unique ids. Removing a place drops its state. |

Times are monotonic seconds, like TrackingEngine. The caller serializes steps and persists state. Real-device tuning of thresholds, OS transition delivery and delayed-event reconciliation remain open until physical acceptance.
