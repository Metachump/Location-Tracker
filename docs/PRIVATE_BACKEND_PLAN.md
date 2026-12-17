# 8C · Proposed private sharing design

**Planning only.** Keep the trial offline and the lab fictional. No provider selection, real accounts, billing, rule deployment or sharing is authorized by this plan.

The [connected-alpha integration blueprint](CONNECTED_ALPHA_ARCHITECTURE.md) proposes the next implementation sequence and addresses the account-only authorization gap. The existing lab remains unchanged.

## First connected milestone

Evaluate Firebase Auth and Firestore against the existing emulator tests. Start with one current report per participant and no history. Keep the lab's testShares, testOutbox and testChallenges isolated. Never switch the lab endpoint to production.

| Transition | Proposed behavior | Required synthetic evidence |
|---|---|---|
| Pair | Authenticate two distinct identities. Bind a short-lived single-use invitation to the intended recipient. Require explicit acceptance. Sharing starts off. | Reject expired, replayed, self and third-party invitations, including concurrent claims. |
| Start | Require separate opt-in per publisher and a visible stop control. Bind each session to its authenticated owner and current pair generation. | Deny impersonation, access before acceptance and writes by a stopped session. |
| Publish | Serialize policy events using elapsed time. Persist session changes and queued report atomically. Keep capture and server receipt times distinct. | Duplicate retries have one effect. Reject reordered reports and old generations after reconnect. |
| Lose connectivity | Mark disconnected immediately. Show last update age while permitted. Hide expired data. | A cached or delayed report cannot become live just because it arrived late. |
| Stop or unpair | Stop local collection and discard pending positions immediately. Persist revocation ahead of retries. Show pending until server confirmation. Invalidate old sessions and clear peer state on confirmation. | Race offline Stop against reconnect. Verify no queued position uploads, no further authorized reads after revocation and bounded visibility while disconnected. |
| Replace phone | Require reauthentication, invalidate previous device access and obtain fresh consent. | A replaced phone cannot resume using an old queue or invitation. |

### Pair evidence in the emulator rules

`firebase/test/emulator.test.mjs` maps each Pair requirement to a demo-project test. They use fictional accounts only and make no rules changes.

| Requirement | Tests |
|---|---|
| Two distinct identities, server-side owner | 11 forged owner, 12 self invitation, 16 missing invitee, 27 unauthenticated create |
| Bound to the intended recipient | 08 owner cannot accept, 09 stranger cannot accept, 17 invitee cannot be replaced, 30 overwrite by a stranger |
| Explicit acceptance, sharing starts off | 13 create active denied, 10 invitee accepts; sync test "pending pairing cannot enable synthetic sharing" |
| Expired | 25 acceptance denied after 24 hours, revocation still allowed |
| Replayed | 28 second acceptance has no effect, 29 replayed creation cannot reset an active or revoked pairing, 21 and 22 no reopening |
| Concurrent claims | 31 parallel acceptances take effect once, 32 parallel third-party claims fail, 33 revocation racing acceptance always ends revoked |

Under contention the emulator can reject a concurrent write with 409 ABORTED instead of 403. Neither has any effect. The tests check the final server state and that no unauthorized write succeeded.

Open decisions: the invitation lifetime is 24 hours, which may be longer than "short-lived" should mean. An owner can also hold several pending or active pairings. Both are left unchanged pending review.

### Start evidence in the emulator rules

The Start tests live in `firebase/test/sync-emulator.test.mjs`. A pairing's ID serves as its generation: re-pairing creates a new group with a new random ID and no share.

| Requirement | Tests |
|---|---|
| Separate opt-in per publisher | "start: one publisher opting in does not expose or enable the other" |
| Bound to the authenticated owner | "peer cannot impersonate publisher", "stranger cannot create share", "start: peer cannot pause, re-enable or advance the publisher session" |
| Bound to the current pairing | "start: a new pairing starts off and cannot reuse the revoked session", "start: sessions in two pairings of one account stay independent", "group revocation blocks reads and writes" |
| No access before acceptance | "pending pairing cannot enable synthetic sharing", "start: invitee cannot enable and neither member can read before acceptance" |
| No writes by a stopped session | "pause hides sample and old pending write fails", "paused account must explicitly enable before publishing", "expired sample denied and cannot silently renew with point" |

The visible stop control is an Android responsibility. Paired family exchange covers it, including pause after a forced process stop. These rules tests do not.


### Publish evidence in the emulator and offline trials

The legacy map stream (`testShares`) and durable receipt trial (`testOutbox`, `testChallenges`) remain separate. The legacy stream uses an increasing sequence and document version within a pairing; it has no explicit per-enable session ID or sensor capture timestamp. The receipt trial uses a session UUID and capture wall time, and its terminal revocation requires a fresh pairing. Neither is the production publisher.

| Requirement | Existing and new synthetic evidence |
|---|---|
| Serialize events and persist queued report with sequence atomically | [Durable outbox](SYNTHETIC_DURABLE_OUTBOX.md), [Android receipt trial](ANDROID_SYNTHETIC_RECEIPTS.md), four offline storage phases across forced stops |
| Duplicate retries have one effect | Existing outbox exact retry, concurrent identical attempts, and atomic answer tests; new concurrent map write and atomic answer rollback tests verify unchanged versions and timestamps on retry |
| Reject reordered reports | Existing skipped/replayed sequence tests; new map gap and stale prepared write test, and older receipt test using current document version |
| Reject old generations | Start evidence, existing wrong-session and revoked-pairing tests; new pause/re-enable stale write and replacement pairing/receipt session tests |
| Keep capture time distinct from server receipt time | Existing receipt schema and elapsed-time freshness checks; atomic rollback test verifies separate fictional capture wall time and server timestamp |
| Atomic receipt and challenge confirmation | Existing forged nonce/standalone answer tests; new invalid-receipt and invalid-proof batch checks assert neither document changes |

The new tests run in the existing emulator suites; no rule or runtime changes. CI must validate them. Do not infer production durability from these tests: the Android journal is single-process, the forced-stop tests interrupt between committed operations, and storage loss or interruption during replacement is not covered. The legacy map is not wired to the durable receipt outbox. Production must integrate a serialized publisher with immutable queued identity, elapsed-time expiry, explicit session generation and authorized retries; a stale legacy write must not be rebased to a new sequence. Physical GPS, reboot, real network latency and production integration remain open.



### Lose connectivity evidence

The synthetic legacy map fails closed on cache-only group authorization, unconfirmed snapshots and listener loss; it clears rather than showing an offline point as current. This is deliberately more conservative than the proposed last-known-while-permitted production design. Network detection is not instantaneous: the current lab reacts to SDK events and failed requests, and no maximum real-world detection latency has been established.

| Requirement | Existing and new synthetic evidence |
|---|---|
| Clear current display on observed loss of connection or authorization | Group listener rejects cached/pending authorization; map hides cached/pending reports; existing ReportFreshnessChecks and new cache/pending recovery test |
| Preserve original report age, disable following and hide at expiry | Existing 90/120-second boundary tests; new delayed first delivery, expired unseen report and elapsed deadline tests |
| Reconnect only to a newer confirmed point | Existing sequence checkpoint and paired restart evidence; new unconfirmed high-sequence and expired map replay tests |
| No automatic restart of a stopped publishing session | Existing gate and restart tests; new interruption/late-approval test; explicit enable after expiry in Firebase test |
| Offline queued receipt cannot be made fresh by arrival alone | [Android receipt trial](ANDROID_SYNTHETIC_RECEIPTS.md) documents one/both-emulator outages, retry freshness and offline expiry; original monotonic capture age is enforced in the client |

New tests are deterministic policy and emulator-rule tests, not a new radio-disconnection instrumentation run. Existing physical-network simulations were on disposable Android emulators for the separate receipt path; the paired restart workflow exercises process interruption, not actual radio loss. The legacy map's full two-emulator radio-loss exercise, timing of disconnect detection, server-independent capture time for the legacy stream, device reboot and physical two-Pixel checks remain outstanding. Do not change the 90-second stale or 120-second hide threshold, five-second moving cadence, permissions, or authorization to compensate for network interruptions.



### Stop or unpair evidence

Local Stop and remote revocation are distinct. The receipt journal atomically discards pending reports and persists revocation before any subsequent journal operation. A remote receipt may remain readable until confirmation or original lease expiry; an already-issued request can complete before the server observes revocation. The legacy map and receipt path are still separate.

| Requirement | Existing and new synthetic evidence |
|---|---|
| Stop local work and discard pending reports | Consent gate Stop, durable outbox revoke, new concurrent enqueue/acknowledge/revoke check |
| Persist revocation ahead of retries and require matching confirmation | Offline Android storage phases, manual receipt network trial, new stale acknowledgment and replacement-session check |
| Reject late or competing publications | Existing report/revocation race; new challenge-answer/revocation race verifies terminal tombstone and unchanged version after repeat revocation |
| Unpair prevents both members' future access | Existing group revocation tests; new bidirectional legacy map, receipt and proof denial test, with either participant revoking |
| Do not publish in a batch that also revokes the pairing | Existing legacy test; new cross-path atomic batch rollback test |
| Bound visibility while offline | Existing 90/120-second policy and receipt expiry tests; documented offline receipt experiment |

The new tests are core and emulator-rule checks, not a new physical or radio-interruption run. Production must stop actual GPS collection immediately, serialize dispatch with Stop, persist group-level unpair intent, prioritize remote revocation on reconnect, and distinguish pending from confirmed. The existing receipt trial requires an explicit retry of pending revocation; automatic revocation-first recovery across both streams is not implemented or established by these tests. No remote deletion guarantee is inferred from denied reads; retention and deletion are separate requirements.



### Replace phone evidence and deployment blocker

The current emulator rules authenticate a Firebase account UID, not an individual phone. A fresh sign-in with the same account can use the same pairing and publisher paths as the old sign-in. Revoking a pairing blocks both sign-ins on that pairing but does not prevent the old phone using a new pairing for the same UID. The new account-only baseline regression intentionally demonstrates this limitation; it is **not** evidence of device-level isolation. A separate test confirms that a different account cannot inherit an invitation.

An offline `DeviceReplacementPolicy` models one current device per account, a monotonic authorization generation, compare-and-set replacement, and fresh, single-use consent bound to a confirmed pairing. Four deterministic checks cover fresh reauthentication, competing replacements, invalidation of queued publication and pending consent, and restored older generations. It accepts already-verified device identity and pairing as inputs; it does not implement authentication, a trusted registry, token issuance, cryptographic proof, persistence or transport.

Proposed design for review (not approved):
- A trusted service enrolls one device per account after recent reauthentication and an explicit replacement action; use a device-held non-exportable key and a server challenge to prove possession, not a client-supplied installation identifier. Decide recovery and whether partner confirmation is necessary before activating a replacement.
- The service atomically rotates the authorized device generation, disables the old sharing session, and invalidates old device credentials and pending invitations. The old generation must be rejected on every read, publication, challenge, and retry, even with an unexpired account token. Do not trust a generation asserted in an ordinary client request; verify a device-bound credential or proof, and protect every data path against bypass. Account-wide custom claims or token refresh/revocation alone are not device proof.
- Bind new pairing or reauthorization and explicit publisher consent to the current device generation. Never resume from restored consent, a queue, a cached marker, or an old invitation. Use app-private no-backup storage for sensitive state, and verify Android backup/restore, key loss, reinstall and lost-phone recovery.
- Keep old and new devices off until the replacement is confirmed. Remote cleanup and invalidation need atomic or fail-closed semantics; already-disclosed data cannot be recalled. Test simultaneous replacement, offline old-device retries, stale credentials, cached authorization, in-flight transactions, partner access, expiry and denial of all direct backend bypasses.

Device-specific server enforcement, credential design, recovery approval, real Android key/storage integration and physical tests remain outstanding. The six-transition synthetic evidence sequence can be reviewed after CI, but the Replace phone production acceptance gate must remain open. No rule or existing app runtime changes, real account use, provider selection, deployment or billing.


Before live testing, decide whether the service may read coordinates or needs end-to-end encryption. Document key storage, recovery, rotation, deletion and device loss. Define server expiry, actual deletion timing and cache cleanup separately. Exclude sensitive payloads from logs, analytics and backups. Review access rules and deletion tests before requesting deployment approval.

## Usage and freshness

Run `node firebase/usage-report.mjs` from the repository root with Node 24. The mixed day assumes each phone walks 60 minutes and drives 60 minutes at five-second intervals and stays still for 22 hours. Each phone receives every peer update and starts its listener four times unless indicated.

| Scenario | Daily reads | Daily writes |
|---|---:|---:|
| Mixed, stationary every minute | 27,616 | 5,520 |
| Mixed, stationary every 75 seconds | 24,976 | 4,992 |
| Mixed, every 10 minutes while still | 15,736 | 3,144 |
| Mixed, every 15 minutes while still | 15,296 | 3,056 |
| Mixed, 10 minutes while still, 100 starts each | 16,120 | 3,144 |
| Driving cadence all day | 172,816 | 34,560 |

The [Firestore pricing table](https://firebase.google.com/docs/firestore/pricing) lists 50,000 daily reads and 20,000 daily writes for an eligible free database. Continuous driving exceeds both read and write allowances in this model. These estimates omit other account activity, denied requests, group changes, storage, deletes, transfer, authentication and maps. Measure bytes in both directions and actual reconnect and rule reads before projecting cost. Keep billing off. Propose usage warnings at 70% and 90% and test graceful degradation on quota failure. Preserve local Stop and prioritize revocation.

**Resolve freshness first.** The lab marks reports stale at 90 seconds and expires them at 120 seconds. A ten-minute stationary cadence leaves eight minutes with no visible point under that policy. Test a clearly labeled last-known stationary state with an explicit age and bounded expiry against the existing behavior. Never extend live status solely because the last report said stationary. Simulate movement immediately after a still report, missed wakeup, lost connection and offline revocation before choosing a cadence.

### Offline policy experiment

The map uses the standard window. The two stationary options below are test scenarios only. Their two-minute grace period is a proposal. All durations run from the report age origin, including time in transit.

| Window | Current | Last known, without follow | Hidden |
|---|---|---|---|
| Standard | Under 90 s | 90 to under 120 s | 120 s onward |
| Stationary every 10 min | Under 90 s | 90 to under 720 s | 720 s onward |
| Stationary every 15 min | Under 90 s | 90 to under 1,020 s | 1,020 s onward |

The earlier authorization deadline always wins. The lab shows lease age because its synthetic slot has no independent sensor capture timestamp. It cannot establish stationary status. Never infer stillness from silence. A future caller must provide verified cadence, connection and authorization state, invalidate old generations, and use monotonic elapsed time to advance age without resetting on duplicate deliveries. On movement, replace the stationary sample with the new standard report. Review [physical trials](PIXEL_FIELD_CHECK.md) and test revocation before changing server behavior.

## Fictional motion contract

Only the authenticated publisher may include optional motion on an enabled testShares point. STILL, WALKING and DRIVING reflect the selected lab cadence. Enable and pause carry no motion. Legacy reports omit the label. The listener accepts confirmed snapshots only. A clock-skew recheck must match motion as well as slot, sequence and timestamp.

On two emulators, select each mode on A and wait for the next confirmed point on B. Verify the reported label changes even if the point stays fixed. Stop publications without refreshing the lease. If the point remains authorized, its motion label should disappear at 90 seconds and the point at 120 seconds. Verify a confirmed pause clears the point sooner. Repeat with roles reversed. No motion claim changes the lease or demonstrates physical movement.

## Adaptive check-in trial

The foreground lab starts a new clock on successful enable. The first point is due after five seconds. With Stationary selected, the next point is due 60 seconds after acknowledgment. Two consecutive acknowledged stationary points allow 75 seconds between subsequent attempts. This leaves a nominal 15 seconds before stale status. Network delays and Android scheduling can consume that margin. The 10- and 15-minute windows remain offline experiments.

| Paired emulator check | Expected result |
|---|---|
| Hold Stationary on A | Watch the acknowledged report count. Expect approximately 5, 65 and 140 seconds from enable, plus latency. |
| Switch to walking or driving during the longer wait | Publish on the next available tick once five seconds have passed since acknowledgment. Both modes target five seconds after each acknowledgment. Verify that the motion label changes when switching between them. |
| Return to Stationary | Rebuild the two-report streak. Selecting the same mode again cannot reset the timer. |
| Delay a tick while the lease remains valid | Send one current point. Skip missed intervals. The server can still reject an expired write. |
| Lose confirmation or receive cached data | Clear the affected peer display. After a stopped session require explicit enable. No automatic replay. |
| Suppress new reports while the viewer retains the confirmed point | Drop follow and motion at 90 seconds. Hide at 120 seconds. Earlier loss of authorization takes precedence. |

Repeat with roles reversed. Record timing and counts only. A settled 75-second interval targets 48 reports per hour compared with 60 at one minute. This estimates publication frequency only. Measure battery on the physical phones separately.

## Reconnect exercise

With two paired emulators, select stationary mode on A. After B receives a confirmed point, interrupt B's connection to the local emulator host. When a cached snapshot or listener loss clears the point, restore the connection before A sends another report.

1. Verify the old point stays hidden even if the server confirms the same sequence again.
2. Change A to Walking. Verify B displays the next confirmed report and can follow it again. Allow for listener retry delay. If sharing stopped, explicitly enable it again.
3. Repeat with roles reversed. Pause the sender during the outage and verify no point returns after recovery until sharing is enabled and a new point is published.

## Restart recovery

The paired lab records a SHA-256 hash of the fictional group and publisher, the highest confirmed sequence and an integrity checksum. The single file lives in app-private no-backup storage. It contains no point, motion, timestamp, credentials or permission to share. A different stream replaces it on its first valid report. Clearing lab data removes it.

The serialized worker commits the counter before display. An interruption after commit can skip a point. The next newer confirmed report can appear. A damaged checkpoint or write error hides the peer. If this persists, clear only the disposable emulator lab data and set up a fresh fictional pair. A never-seen, still-authorized report can appear within its original lease.

After a process stop, confirm local sharing is off. Authenticate and reopen the same fictional group. Verify a previously displayed sequence stays hidden until the sender supplies a newer point. Verify publishing requires a new enable action and acknowledgment. An interrupted sender cannot guarantee a server pause. The prior report can remain visible to the other emulator until its existing lease expires.

Paired family exchange automates this exercise with `scripts/paired-restart.sh` in both role orders, using forced process stops and read-only checks in `firebase/restart-oracle.mjs`. A restarted publisher with an unexpired lease must pause before re-enabling, and enable is still limited to once every five seconds after the last write. A pause is reported as confirmed only after the server acknowledges it or a read shows the newer disabled record.

The offline Android storage phases also exercise the counter across process boundaries. The separate synthetic receipt outbox retains its own retry and revocation behavior.
