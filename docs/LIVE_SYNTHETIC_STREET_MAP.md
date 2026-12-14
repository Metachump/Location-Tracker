# Live synthetic street map

## Alexandria receipt overlay

Use **Show Alexandria receipt map** for the durable outbox experiment. **Show live synthetic street map** still uses the earlier sharing controls. Only one street map is open at a time. Selecting the other closes the previous MapLibre view. Opening either map starts no additional Firebase listener. The receipt view combines the confirmed sender and verified peer lists already used by the receipt panel.

1. Follow [the two virtual Pixel setup](ANDROID_SYNTHETIC_RECEIPTS.md#two-virtual-pixels). Install the verified Alexandria15 archive on each emulator. Leave device Location and legacy sharing off.
2. Start both receipt sessions and open **Show Alexandria receipt map** on both. Expect an empty overlay. On both devices request, queue, send and then show the peer answer, completing each step on both before moving on. Expect A and B current on both. The owner is at fictional point 3 and the guest at point 2. A always denotes the local publisher.
3. Follow [network interruption and recovery](ANDROID_SYNTHETIC_RECEIPTS.md#network-interruption-and-recovery) with the map open. Check both overlay descriptions and receipt panel labels after each transition. Reconnecting must not restore old markers. Request fresh answers to resume. Revoke the pairing while one client is offline and verify both stay empty after reconnect.
4. In a fresh pairing, keep the maps open without further reports. Check both markers become stale after 90 seconds and disappear at their respective 120-second deadlines. The viewer timer starts before requesting and the sender timer starts at capture. They can expire at different times.
5. In another fresh pairing, revoke the owner's receipt session. Expect only B on the owner and only A on the guest. Revoke the guest session and verify both maps clear. Confirm peer reads fail after each revocation.

The signed-in lab keeps Android screenshot protection enabled. Use accessibility descriptions beginning with `Synthetic markers` on the MapLibre container. They report the drawn member list and freshness after a complete base-map render and the overlay draw callback. These checks do not prove pixel appearance, color, placement or legibility. An offscreen marker can still be in the draw list.

## Lifecycle regression test

Use a fresh disposable Tracker35 at emulator-5554 with Location off, the debug lab installed and signed out, English labels, and only local demo Auth and Firestore running. Use Node 22 and adb on PATH. The script creates two disposable accounts and an accepted pairing, then drives the owner UI. Run from the repository root. The tall display keeps the controls visible. Use these commands only on the disposable AVD after checking its name and Location setting.

```powershell
adb -s emulator-5554 shell wm size 1080x6400
adb -s emulator-5554 shell wm density 240
# Start without the Alexandria archive.
node scripts/test-map-lifecycle.mjs --missing
./scripts/install-monaco.ps1 -Region Alexandria15 -Serial emulator-5554
adb -s emulator-5554 shell am force-stop family.tracker.lab
node scripts/test-map-lifecycle.mjs
```

The first run requires an installation prompt alongside the confirmed geographic receipt. The second checks a current receipt, an empty live overlay while the receipt remains authorized, the return to receipts, and no replay after Home and resume. A fresh receipt must display before rapidly opening the map and signing out. Both maps must stay closed and both panels empty after a further 5.5 seconds. The timing of native callbacks varies. RegionalSelectionTest separately checks rejection of obsolete requests after close, source switch and same-source reopen.

### Two-client repeat

Start with two fresh Tracker35 devices without the archive. Use the receipt exchange above and leave legacy sharing off. After each layout change, locate controls again. Confirm both geographic receipts remain visible alongside the install prompt for each street map. Install the pinned Alexandria15 archive on both and switch to receipts. Verify both current markers, switch to live and expect an empty overlay with both geographic receipts intact, then switch back and expect both markers again.

Press Home on both, return and check both maps are closed and the panels clear. Reopen receipts and verify no replay. Exchange fresh answers in both directions, confirm both markers again, then close the receipt maps. Rapidly open receipts and sign out on each device. Verify signed-out summaries, empty panels and closed maps immediately and again after 5.5 seconds. Both devices passed on a453c60 using local demo services with Location off.

## Original sharing stream

The debug lab can render the authorized Phase 5.3 marker list on the verified Alexandria zoom 15 archive. The view stays in the foreground lab beside the sharing controls. It renders memory-only samples from the existing listener and acknowledgment path. Opening the map adds no listener, reads, writes or publication retries. The renderer uses a local PMTiles source. A missing or invalid archive leaves the existing geographic map available.

The overlay represents a fictional slot as a fraction of the public archive bounds. Two members at the same slot are drawn next to each other. Stale marks use a darker amber color. Closing or backgrounding releases the MapLibre view. The lab continues to apply its existing foreground and lease policy.

## Repeat the two-client test

1. Start the local demo Auth and Firestore emulators. Install the debug lab and the verified Alexandria zoom 15 archive on both isolated Tracker35 virtual devices. Leave device location off.
2. Sign in with distinct synthetic accounts and open an accepted test group. Turn on sharing independently on both. Tap **Show live synthetic street map**. Confirm both maps receive A and B after the respective reports are acknowledged.
3. Pause one client. Confirm its own sample clears locally and that only B clears on its peer. Revoke from the other client. Confirm both maps clear.
4. Background the lab and return. Confirm the regional view stays closed and opening it shows only currently authorized samples.
5. For follow-up testing, exercise a full lease, network loss and reconnection, and a delayed notification after sign-out. Measure cold start, memory and battery on physical Pixels in a separate consented session.

## Results

The final debug APK passed 15 checks on two Android 15 Tracker35 instances against local Auth and Firestore. The test used separate generated synthetic accounts and a prearranged accepted group. Both regional maps received A and B, pause cleared B on the peer, revocation cleared both maps, and backgrounding closed the regional view. Device location was off. The test read the map's accessibility status after the renderer initialized. It did not attempt to capture the protected signed-in screen.

Both debug builds, 156 core checks, eight lab unit tests, 27 offline Node tests and both lint tasks passed. Lint reported eight app warnings and nine lab warnings with zero errors. APK inspection confirmed the lab has no location permission and the main app has no Internet permission. The standalone Firebase integration suite, packet capture and physical Pixel comparisons were not run.

## Paired family cards

Use the two virtual Pixel setup in ANDROID_SYNTHETIC_RECEIPTS.md with Location off and only demo Auth and Firestore. Open an accepted pairing on both. Choose Driving on one and Walking on the other. Explicitly enable synthetic sharing on each. Scroll below Pause synthetic sharing. A is always local and B is the other phone. Initial peer access may wait for the existing listener retry. No street archive is needed.

Select B's card and Follow selected. Check for changing points, drag to stop follow and use Fit route to restore the overview. Test overlapping markers using the cards. Pause A and check that its peer loses B while retaining its own point. Check stale follow stops at 90 seconds and expired markers disappear at 120 seconds if no new confirmation arrives. Background and sign out on both phones. Keep real device tracking off. The workflow asserts the displayed point summaries rather than screenshot pixels.

## Connected Places, History and Alerts

In the paired demo above, enable sharing on both virtual phones. Under the family cards, choose Places. Home starts at point 1 and Work at point 3. Move a center, adjust a radius or add Park. Each change resets the observation window. With default boundaries and Driving cadence, watch B enter and leave places. Times are seconds since observation began on the viewing phone, not GPS capture times. No crossing is inferred on the first sample.

In History select a report or replay the session. Confirm the diagram returns to the latest point when the peer sends a new report. The route connects observed endpoints only. Confirm replay adds no activity. Disable history and verify alerts still work. Mute departures, verify prior departure notices disappear and check the next arrival. Check labels with TalkBack. Pause the sender and confirm the receiver loses its peer activity. Resume explicitly. The first new point starts fresh.

This lab keeps at most 24 reports and 12 alerts per phone in foreground memory. Place selections and filters are local. Nothing here writes activity to Firebase or sends Android notifications. A sequence gap, lost confirmation, stale report or background transition discards the previous activity.
