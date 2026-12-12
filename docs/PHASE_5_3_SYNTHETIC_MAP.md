# Phase 5.3 · Synthetic family map

## Scope

Only the debug emulator lab connects to the local Auth and Firestore emulators. The app and lab compile the same offline Compose canvas from `shared-map`. The main app keeps its fictional preview, separate tracking controls and no Internet permission. The lab requests no location permission. Its four route points are generated in memory from the preview route. The map adds no GPS, history, credentials, external tiles or Firebase deployments.

## Acceptance checks

1. Start the local demo Auth and Firestore emulators as described in Phase 4.4B. Use two distinct synthetic accounts and an accepted group. Leave device location off. Keep both clients foregrounded.
2. In the lab, open the group. Verify the empty state before any readable reports. Enable sharing separately for each publisher. The enable sentinel has no marker. A appears only after this client's first report is acknowledged. B represents the peer. A denied peer listener may take at least 30 seconds to retry.
3. Observe B change point number and position after a peer publication without manual refresh. Select Follow B, pan to cancel, and choose Fit route. When A and B overlap, check the shared point notice and both labels. The lab has no accuracy measurements.
4. Pause one publisher. Its marker must disappear on the peer when the server denies access. Pause stops local publication immediately. Reading an independently authorized peer may resume after a new confirmed snapshot. Revocation, sign-out and backgrounding clear both markers. Check that a delayed response cannot restore them.
5. With no newer event, check the stale label at 90 seconds and removal at 120 seconds on the next foreground tick. These thresholds apply to the lab. Run Kotlin checks for exact boundaries. Never exercise real tracking in an emulator.

## Timing and reads

The existing foreground listener drives B. No recurring map reads are scheduled. An uncached, committed event with a timestamp up to two seconds ahead of the emulator is hidden and gets one delayed REST recheck. This costs one additional read attempt per affected event. A later snapshot, detached listener or changed session invalidates it. Only the same enabled slot and timestamp can be rendered, after the clock catches up. Larger offsets stay hidden. Deadlines use elapsed time and are capped from the first observation for B and request start for A. The map never queues or retries publications.
