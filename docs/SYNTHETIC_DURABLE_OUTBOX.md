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

## Android process restart

Build the debug lab and test APK with `gradle :emulatorlab:assembleDebug :emulatorlab:assembleDebugAndroidTest`. Install both on a disposable Tracker35 emulator with Location off, airplane mode on, Wi-Fi and mobile data off. Run `./scripts/test-outbox-android.ps1` with platform-tools on PATH.

All four instrumentation phases passed on Android 15. The script force-stopped the lab between phases so that each used a fresh process. It verified report recovery with the original ID, acknowledgment and sequence advance, an ignored abandoned temporary file, and revocation recovery with retry blocked. The test creates its files in a unique cache directory and deletes that directory's contents after the last successful phase.

This test interrupted the application between committed operations. It did not kill the process during the atomic replacement or simulate storage loss. CI compiles the instrumentation APK. The four device phases were run locally.
