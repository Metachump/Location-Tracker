# Synthetic receipt receiver

This trial exercises the server half of durable retries against the local demo Auth and Firestore emulators. It uses fixed fictional slots and a separate receipt path. The Android outbox and existing Android publishing path are separate from this trial.

Each publisher can create one receipt document per accepted pairing. The document starts enabled with sequence zero and an empty slot. A report advances the sequence by exactly one and replaces the previous sample. The payload includes a synthetic wall capture value, and Firestore sets its own receipt timestamp. The server enforces a 120-second lease and the existing five-second minimum between actual reports.

The client first reads the current receipt. It confirms an identical retry without writing or extending the lease. A different payload under the same ID is rejected. A new report uses a Firestore update-time precondition. After a failed commit, the client can check the same ID and payload once to resolve an acknowledgment that might have been lost. The receiver retains the latest receipt only, which matches the local outbox's one-pending-report policy.

Revocation writes a terminal tombstone, clearing both the slot and capture value. It can occur after expiry. A repeat request for a confirmed tombstone succeeds without writing again. The pairing-level revocation blocks the whole receipt path. This prototype intentionally does not reopen tombstoned documents in the same pairing.

## Viewer challenges in the local emulator

The Node trial uses one testChallenges document per publisher in an active pairing. Only the other member can issue a fresh random request. Replacing it requires a different nonce and a five-second wait. A viewer must start its own elapsed timer before sending the request and discard the timer on authorization loss or backgrounding.

The publisher reads the request and its active session before invoking the fictional capture callback. The answer commits the next receipt and the matching challenge proof together, with version preconditions on both. Firestore checks the receipt sequence before and after the commit. The proof retains the original request time and references the session and sequence without copying the slot. A viewer reads the receipt then the proof and checks the expected nonce and receipt identity. Both must still be authorized and fresh. A changed receipt or revoked session invalidates the proof.

This proves a new commit followed the challenge. Firestore cannot prove when a client captured a sample. The Android adapter must persist the original nonce with a newly captured report, never relabel a queued report, and enforce the viewer's elapsed deadline even after a retry. The legacy receipt read path remains available for existing tests. No challenge responses are connected to the Android map yet.

## Acceptance

Run `npm run test:emulator` from `firebase`. The receipt tests cover exact retry, unchanged timestamp, concurrent duplicate attempts, changed and skipped sequences, schema boundaries, unrelated users, peer read-only access, revocation racing with a write, and real-time expiry. The normal offline Node checks and the earlier emulator tests remain in the suite.

Locally, all 63 Auth and Firestore emulator tests passed, including 11 new receipt tests. All 27 offline Node checks passed. The first test run observed an `ALREADY_EXISTS` response for a create-only session on a tombstoned path. The corrected test expects that response and verifies the tombstone is unchanged.

The debug lab now has a separate [Android receipt trial](ANDROID_SYNTHETIC_RECEIPTS.md) that connects this protocol to the local outbox.
