# Android synthetic receipt trial

The emulator-only lab connects the local synthetic journal to the demo receipt path. The existing cadence controls and family map still use their original publishing path. Receipt trials use a fixed fictional slot and never access location APIs.

## Run the trial

1. Start local Firebase Auth and Firestore for `demo-family-tracker`. Install the debug lab on an Android emulator with Location off. Sign in with a synthetic account and open an accepted test pairing.
2. Tap **Start receipt session**, **Queue synthetic report**, and **Send and simulate lost acknowledgment**. The server accepts the report, but the lab deliberately leaves its local acknowledgment unwritten.
3. Force-stop the lab, reopen it, sign in to the same synthetic account and open the same pairing. Verify the server receipt has not changed. Tap **Send or retry queued report**. An identical, still-valid receipt clears the local queue without any new commit.
4. Queue another report and disconnect the virtual device. Tap **Revoke receipt session**. The journal clears the report and retains the revocation. After restoring connectivity, tap the same control to confirm the remote tombstone. The peer can no longer read it. Reopening the lab must not restore the queued report.

The receipt trial runs only on explicit commands. Opening the app or authenticating never initiates a receipt send. The journal is indexed by an account-and-pairing digest in app-private storage. Writes use the existing serialized lab worker and the client checks the foreground generation before requests. Firestore independently checks the participant, pairing, session, sequence and lease. Group revocation blocks both receipt and legacy publications. An already-issued request may still complete while offline revocation is pending, so the UI distinguishes local clearing from server confirmation.

The server trial accepts one session per publisher and pairing. Use a fresh test pairing for a new trial after a terminal revocation. There is no automated background retry or production transport.

## Sender map acceptance

Use **Confirmed synthetic receipt** below the manual controls. The separate family map and Alexandria overlay still show the original sharing stream. This panel adds no network calls.

1. Start a fresh session and queue a report. Verify the receipt panel stays empty after **Send and simulate lost acknowledgment**.
2. Retry before 120 seconds from capture. Expect A at point 3. At age 90 seconds it should read Stale. At 120 seconds it should disappear even if the retry just succeeded.
3. Use a fresh accepted pairing after expiry. Start a session, queue and send a report. Background and reopen the lab. The panel must stay empty. Repeat with receipt revocation, pairing revocation and sign-out, starting fresh pairings after terminal actions. Each must clear the panel. Starting any new receipt command also clears the previous preview.

The server also limits the interval between reports. Once the previous server receipt has expired, a newly queued report cannot renew it. The lab can show a generic unavailable message and retain the queue. Revoke the receipt session to clear it and use a fresh pairing. The JVM tests use a fake transport and the real local outbox.

### Peer freshness proposal

PeerReceiptTrial implements only the viewer's in-memory policy. It is disconnected from Firebase and the UI. Each challenge accepts one response identity and slot. An identical retry retains the original deadline. An invalid response clears the challenge. The transport must bind the expected pairing, publisher and session, and the publisher must never attach a new challenge to an existing queued sample.

Keep peer receipts hidden until capture age can be bounded. For a foreground trial, the viewer could start a monotonic timer before issuing a unique challenge. The publisher would read the challenge before queuing a new sample and bind its identifier to the immutable report. The viewer would accept only an authorized matching response within the original timer, with no extension on retries. Reject cached responses, expired or superseded challenges and any response after backgrounding or revocation. Test the rule changes on local emulators before connecting the peer map. Server write time alone cannot bound the time spent queued.

## Retry freshness

A queued report records Android's boot count and elapsed time in the same snapshot as its sequence and fictional slot. The wall capture value remains separate metadata. The lab requires the same boot and an elapsed age strictly below 120 seconds. It checks before the receipt request and again before the transport sends, so time spent renewing a token counts toward the limit.

If the report expires or its boot or elapsed time cannot be verified, the journal clears the report and saves pending revocation in one write. The lab uses the receipt revocation path to retire the session. A fresh pairing is required because the receiver accepts one session per pairing and would reject skipping a receipt sequence. Older journals still open. A pending legacy report without a boot stamp is retired instead of sent. An already-issued request may have completed before expiry, so the UI still distinguishes local clearing and server confirmation.

In the freshness run, the Android 15 lab queued one fictional report and waited 121 seconds before retry. All seven smoke assertions passed. The retry retired the session, the server remained at sequence zero, the peer read was denied, and another send had no active session. Four offline storage phases verified actual boot and elapsed values across process restarts. The 166 core checks covered exact expiry, unknown and changed boot, backward elapsed time and the legacy format. Both debug builds, the instrumentation APK, eight lab unit tests and 27 offline Node tests passed. Lab lint reported zero errors and nine warnings. The full Firebase suite and a device reboot were not rerun for this change.

## Android verification

The final APK passed 18 assertions on a disposable Android 15 emulator against local Auth and Firestore. A scripted synthetic peer verified the server receipt before and after restart and retry. The version and server timestamp were identical. Offline revocation cleared the second local report and kept the revoke pending. Reconnecting confirmed the tombstone, blocked the peer's read and rejected a replay. A subsequent restart did not restore a sendable report. Four offline instrumentation phases also passed with process stops between them. Device Location was off throughout.

Both Android debug APKs and the instrumentation APK built. The 163 core checks, eight lab unit tests and 27 offline Node checks passed. Lab lint reported nine warnings and zero errors. The packaged lab requests no location permission.

All 63 Firebase emulator checks passed on a standalone rerun, including the full 120-second server lease. The preceding combined run completed its Android assertions before a long host interruption timed out two backend checks.
