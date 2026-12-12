# Android synthetic receipt trial

The emulator-only lab connects the local synthetic journal to the demo receipt path. The existing cadence controls and family map still use their original publishing path. Receipt trials use fictional slots and never access location APIs.

## Run the trial

1. Start local Firebase Auth and Firestore for `demo-family-tracker`. Install the debug lab on an Android emulator with Location off. Sign in with a synthetic account and open an accepted test pairing.
2. Tap **Start receipt session**, **Queue synthetic report**, and **Send and simulate lost acknowledgment**. The server accepts the report, but the lab deliberately leaves its local acknowledgment unwritten.
3. Force-stop the lab, reopen it, sign in to the same synthetic account and open the same pairing. Verify the server receipt has not changed. Tap **Send or retry queued report**. An identical, still-valid receipt clears the local queue without any new commit.
4. Queue another report and disconnect the virtual device. Tap **Revoke receipt session**. The journal clears the report and retains the revocation. After restoring connectivity, tap the same control to confirm the remote tombstone. The peer can no longer read it. Reopening the lab must not restore the queued report.

The receipt trial runs only on explicit commands. Opening the app or authenticating never initiates a receipt send. The journal is indexed by an account-and-pairing digest in app-private storage. Writes use the existing serialized lab worker and the client checks the foreground generation before requests. Firestore independently checks the participant, pairing, session, sequence and lease. Group revocation blocks both receipt and legacy publications. An already-issued request may still complete while offline revocation is pending, so the UI distinguishes local clearing from server confirmation.

The server trial accepts one session per publisher and pairing. Use a fresh test pairing for a new trial after a terminal revocation. There is no automated background retry or production transport.

## Sender map acceptance

Use **Confirmed synthetic receipt** below the manual controls. The separate family map and Alexandria overlay still show the original sharing stream. Only explicit peer actions initiate peer requests and receipt monitoring.

1. Start a fresh session and queue a report. Verify the receipt panel stays empty after **Send and simulate lost acknowledgment**.
2. Retry before 120 seconds from capture. Expect A at point 3. At age 90 seconds it should read Stale. At 120 seconds it should disappear even if the retry just succeeded.
3. Use a fresh accepted pairing after expiry. Start a session, queue and send a report. Background and reopen the lab. The panel must stay empty. Repeat with receipt revocation, pairing revocation and sign-out, starting fresh pairings after terminal actions. Each must clear the panel. Starting any new receipt command also clears the previous preview.

### Receipt status and recovery

| Message | What to do |
|---|---|
| Server revocation pending | The local queue is clear. A peer may still read the last sample until expiry. Reconnect, open the same account and pairing, and tap **Revoke receipt session** again. The account summary reads this warning from the saved journal. Reconnecting alone does not confirm revocation. |
| Queued report expired or its capture time could not be verified | The lab discards the queued report and attempts revocation. Follow the pending warning if the server has not confirmed it. |
| Receipt access denied | The server denied the publisher's own receipt read. Its lease may have expired or authorization may have changed. Check the pairing. If active, revoke the receipt session before starting a fresh pairing. |
| Receipt revoked or session ended | Use a new pairing. A server-confirmed terminal receipt cannot be restarted in the same pairing. |

To distinguish the expiry cases, start a receipt session on both emulators. Queue only on the first, wait 121 seconds, then try sending on the first. Queue and send a fresh report on the second. Expect local expiry on the first and access denial on the second. Revoke on the second. Attempt to restart both sessions and verify the ended-session guidance. Neither device should have a sendable report.

To check persistent warnings, use fresh active sessions. Send on both, disconnect both, revoke locally and reconnect. Force-stop and reopen each lab, sign in and open the same pairing. Confirm the pending warning in each account summary. Try queuing another report. The warning should remain until explicit server confirmation. Confirm both revocations and verify the warnings disappear and peer reads fail.

## Two virtual Pixels

1. With device Location off, open the same accepted demo pairing on two emulators using distinct synthetic accounts. On both, tap **Start receipt session** then **Request peer sample**. This starts each viewer's 120-second elapsed timer.
2. On both, tap **Queue peer answer** after both requests succeed. The publisher reads the request before capture. The journal stores the nonce, document version, boot and elapsed capture time together. A pending report cannot be reassigned. **Queue synthetic report** remains a separate sender-only test.
3. On the owner, tap **Send and simulate lost acknowledgment**. Its own panel stays empty. On the guest, tap **Send or retry queued report**. Retry on the owner before expiry. The publisher checks the existing receipt and proof on duplicate delivery.
4. After both sends succeed, tap **Show peer answer** on each. Expect A at point 3 and B at point 2 on the owner, with the points reversed on the guest. A is always the local emulator. The viewer verifies the proof and starts a budgeted foreground listener on the paired publisher's receipt. Only a server snapshot matching the session and sequence can display B.
5. Tap **Revoke receipt session** on the owner. Only point 2 should remain on both. Tap **Revoke pairing** on the guest. Both panels should clear.

For restart coverage, force-stop the owner after simulated loss. Sign in and reopen the pairing before retry. The owner's viewer challenge is intentionally gone, but the queued answer retains the guest's original challenge. The guest can still verify it until the original deadline. A failed proof check clears the viewer request. Superseded answers cannot be rebound. Revoke and use a fresh pairing if a stale queue blocks progress.

## Network interruption and recovery

Tested on merged commit `2b874ed` using two disposable Tracker35 Android 15 emulators and the local demo backend. Use a fresh accepted synthetic pairing for each scenario. Keep device Location off. Start receipt sessions on both. Use the **Confirmed synthetic receipt** panel and leave the legacy sharing stream off.

On each affected virtual device enable airplane mode and disable both Wi-Fi and mobile data. Verify a TCP connection from the guest to the local Firestore emulator at `10.0.2.2:8080` fails. Restore the radios and verify the connection succeeds before testing recovery. Wait for the group listener to confirm authorization. Keep the other emulator online unless testing a simultaneous outage. The tests sampled Compose labels and authorized Firestore reads. They did not measure exact disconnect latency or inspect rendered pixels.

### One publisher offline

1. Request a peer sample on the viewer. On the publisher queue a peer answer, disconnect and try sending. Verify the panel is empty, the publisher receipt stays at sequence zero and the viewer cannot read it.
2. Restore connectivity within the lease. Confirm the viewer still cannot read the receipt before tapping **Send or retry queued report**. Once accepted, tap **Show peer answer** on the viewer. Expect the same point as A on the publisher and B on the viewer.
3. Disconnect the publisher again. Check the local panel clears. Tap **Revoke receipt session** and verify the pending message. The online viewer can still read the unchanged prior receipt until remote revocation or expiry.
4. Reconnect and explicitly tap **Revoke receipt session** again. Verify a server confirmation, denied peer read, empty viewer panel and no active session on another send. Repeat with the roles reversed.

Both directions passed. The owner published fictional point 3 and the guest published point 2. **Local clearing does not confirm remote revocation.** The lab does not automatically submit a pending revocation when connectivity returns.

### Both devices offline with visible markers

Complete a two-way exchange. Record the two receipt versions in memory, disconnect both devices and verify empty panels. Reconnect both without touching the controls. Both panels stayed empty and neither server version changed. Fresh requests, answers and sends restored both points. Then disconnect the guest, revoke the pairing from the owner and reconnect the guest. The guest reported a revoked pairing. Both panels stayed empty and a further send did not restore peer access.

### Both devices offline beyond the lease

Request and queue a peer answer on each device. Disconnect both before sending, try to send and verify both panels are empty. Remain offline for 121 seconds. Restore both connections and explicitly retry each send. Both reported expiry. Each publisher's receipt was disabled at sequence zero and the opposite member's read was denied. Neither queued sample was published.

## Retry freshness

A queued report records Android's boot count and elapsed time in the same snapshot as its sequence and fictional slot. The wall capture value remains separate metadata. The lab requires the same boot and an elapsed age strictly below 120 seconds. It checks before the receipt request and again before the transport sends, so time spent renewing a token counts toward the limit.

If the report expires or its boot or elapsed time cannot be verified, the journal clears the report and saves pending revocation in one write. The lab uses the receipt revocation path to retire the session. A fresh pairing is required because the receiver accepts one session per pairing and would reject skipping a receipt sequence. Older journals still open. A pending legacy report without a boot stamp is retired instead of sent. An already-issued request may have completed before expiry, so the UI still distinguishes local clearing and server confirmation.

In the freshness run, the Android 15 lab queued one fictional report and waited 121 seconds before retry. All seven smoke assertions passed. The retry retired the session, the server remained at sequence zero, the peer read was denied, and another send had no active session. Four offline storage phases verified actual boot and elapsed values across process restarts. The 166 core checks covered exact expiry, unknown and changed boot, backward elapsed time and the legacy format. Both debug builds, the instrumentation APK, eight lab unit tests and 27 offline Node tests passed. Lab lint reported zero errors and nine warnings. The full Firebase suite and a device reboot were not rerun for this change.

## Android verification

The final APK passed 18 assertions on a disposable Android 15 emulator against local Auth and Firestore. A scripted synthetic peer verified the server receipt before and after restart and retry. The version and server timestamp were identical. Offline revocation cleared the second local report and kept the revoke pending. Reconnecting confirmed the tombstone, blocked the peer's read and rejected a replay. A subsequent restart did not restore a sendable report. Four offline instrumentation phases also passed with process stops between them. Device Location was off throughout.

Both Android debug APKs and the instrumentation APK built. The 163 core checks, eight lab unit tests and 27 offline Node checks passed. Lab lint reported nine warnings and zero errors. The packaged lab requests no location permission.

All 63 Firebase emulator checks passed on a standalone rerun, including the full 120-second server lease. The preceding combined run completed its Android assertions before a long host interruption timed out two backend checks.
