# Android synthetic receipt trial

The emulator-only lab connects the local synthetic journal to the demo receipt path. The existing cadence controls and family map still use their original publishing path. Receipt trials use a fixed fictional slot and never access location APIs.

## Run the trial

1. Start local Firebase Auth and Firestore for `demo-family-tracker`. Install the debug lab on an Android emulator with Location off. Sign in with a synthetic account and open an accepted test pairing.
2. Tap **Start receipt session**, **Queue synthetic report**, and **Send and simulate lost acknowledgment**. The server accepts the report, but the lab deliberately leaves its local acknowledgment unwritten.
3. Force-stop the lab, reopen it, sign in to the same synthetic account and open the same pairing. Verify the server receipt has not changed. Tap **Send or retry queued report**. An identical, still-valid receipt clears the local queue without any new commit.
4. Queue another report and disconnect the virtual device. Tap **Revoke receipt session**. The journal clears the report and retains the revocation. After restoring connectivity, tap the same control to confirm the remote tombstone. The peer can no longer read it. Reopening the lab must not restore the queued report.

The receipt trial runs only on explicit commands. Opening the app or authenticating never initiates a receipt send. The journal is indexed by an account-and-pairing digest in app-private storage. Writes use the existing serialized lab worker and the client checks the foreground generation before requests. Firestore independently checks the participant, pairing, session, sequence and lease. Group revocation blocks both receipt and legacy publications. An already-issued request may still complete while offline revocation is pending, so the UI distinguishes local clearing from server confirmation.

The server trial accepts one session per publisher and pairing. Use a fresh test pairing for a new trial after a terminal revocation. There is no automated background retry or production transport.

## Android verification

The final APK passed 18 assertions on a disposable Android 15 emulator against local Auth and Firestore. A scripted synthetic peer verified the server receipt before and after restart and retry. The version and server timestamp were identical. Offline revocation cleared the second local report and kept the revoke pending. Reconnecting confirmed the tombstone, blocked the peer's read and rejected a replay. A subsequent restart did not restore a sendable report. Four offline instrumentation phases also passed with process stops between them. Device Location was off throughout.

Both Android debug APKs and the instrumentation APK built. The 163 core checks, eight lab unit tests and 27 offline Node checks passed. Lab lint reported nine warnings and zero errors. The packaged lab requests no location permission.

All 63 Firebase emulator checks passed on a standalone rerun, including the full 120-second server lease. The preceding combined run completed its Android assertions before a long host interruption timed out two backend checks.
