# Durable synthetic outbox

This offline prototype uses four fictional slots. It has no Android screen, GPS input, account data, network connection or Firebase rules. The production availability and sharing decisions remain outside this prototype.

## Acceptance

- Enqueue a synthetic slot and its sequence in one snapshot. Reopen the journal and verify the report and sequence recover together.
- Simulate a response lost after acceptance. Reopen and retry with exactly the same session and sequence. The test receiver deduplicates by that identity. Reject stale or mismatched acknowledgments.
- Revoke a session with a queued report. Reopen the journal, verify the report cannot be retrieved, and verify the pending revocation survived. Permit a fresh session only after matching revocation acknowledgment.
- Reject invalid samples, conflicting enqueues and unreadable snapshots. No transport is called from the outbox.

## Storage and policy

The outbox keeps one unacknowledged sample so it can exercise retry without growing a history. It serializes reads and writes within one process. Writes flush a temporary snapshot before atomic replacement. If atomic replacement is unavailable, write fails. Crash and power-loss behavior still needs validation on Android storage. No multi-process writer is supported.

The capture wall time is metadata only. A transport adapter must independently enforce current authorization and lease expiry with elapsed time. It must serialize attempt initiation with revocation, cancel where possible, and handle an already in-flight request. The remote receiver must reject revoked sessions and deduplicate by session and sequence. The local journal alone cannot enforce remote authorization. A new sign-in or launch must never resume sharing based solely on the stored state.

## Results

Seven new core checks passed, for 163 total. Both Android debug APKs assembled and all 27 offline Node checks passed. These tests use a local file, separate journal instances and a fake receiver. Android storage crash injection, a real emulator-backend transport, Firebase integration and physical-device tests were not run for this phase.
