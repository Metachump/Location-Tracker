# 8C.7 · Connected two-phone alpha: integration blueprint

Status: **proposed, ready for synthetic implementation review**. PR #59 merged at a8c20c1; all five required workflows passed on 67fe95f. The six security-transition evidence increments are merged. They do not establish production security acceptance. This document does not authorize a cloud project, paid billing, real accounts, real location transmission or a deployment.

Implementation update: [8C.8 local trusted device gateway](TRUSTED_DEVICE_GATEWAY.md) implements the first synthetic device-proof boundary; pairing and durable lifecycle integration remain next. No real-data approval is implied.

Implementation update: [8C.9–8C.10 integrated synthetic sharing](INTEGRATED_SYNTHETIC_SHARING.md) describes the durable gateway, host coordinator and new Android smoke path. Full new-path Android recovery and production acceptance remain open.

Readiness update: [8C.11A Android recovery and deployment gates](PRIVATE_ALPHA_READINESS.md) records the next implementation increment and outstanding privacy, operational and physical acceptance criteria.

Implementation update: [8C.11B interactive connected synthetic mode](INTERACTIVE_SYNTHETIC_GATEWAY.md) exposes signed foreground exchange and independent controls in the debug emulator lab. No production or real-data approval is implied.

Implementation update: [8C.11C encrypted synthetic sharing proof](ENCRYPTED_SYNTHETIC_SHARING.md) adds client-only key agreement, authenticated encryption and opaque signed relay for fictional host reports. The interactive Android mode is still a separate synthetic plaintext path. Real-data and production security gates remain open.

## 1. First useful product

Two consenting Google Pixel owners, one active device per account, one mutually accepted pairing. Each person can independently start and stop sharing. A current report from either publisher can appear in the other's family map, with capture age, accuracy, reported motion and explicit connection/authorization status. Sharing starts off after enrollment, replacement, reboot, process recreation or permission loss; never resume from a saved queue or approval. No automatic remote activation.

First connected alpha excludes persistent history, places, background peer alerts, third participants, remote boost, continuous device telemetry and crash/emergency services. Those existing preview features remain fictional or local. No coordinates in notification text, CI, diagnostics or Git. Both phones work independently without an owner's computer running in the eventual private deployment; the synthetic development service may run locally.

## 2. Architecture decision proposed

Use a trusted application gateway as the only connected data boundary. Evaluate Firebase Auth for account identity and Firestore for service-side storage, behind the gateway, not as direct client data APIs. Do not choose a hosted service or enable its billing in this increment. A local-only synthetic gateway and fake storage are the next implementation target.

```mermaid
flowchart LR
  A[Pixel A local tracking] --> B[Serialized session coordinator]
  B --> C[Durable one-report journal]
  C --> D[Device-bound transport]
  D --> E[Trusted authorization gateway]
  E --> F[(Current encrypted report and authorization state)]
  F --> E
  E --> G[Authorized peer subscription]
  G --> H[Pixel B freshness and replay guard]
  H --> I[Family map]
```

Both phones have the same components. The gateway validates authorization for every operation, including reads and subscriptions, and atomically checks the current device, pair and sharing generations with the write. It is the sole privileged writer/reader of connected storage. Client access to connected storage paths must be denied, including with a valid account token. If server credentials bypass database rules, the gateway itself must enforce all checks; keep those credentials server-side and least-privileged. Do not repoint the legacy emulator lab or expose its paths as production endpoints.

| Candidate | Assessment |
|---|---|
| Direct Firebase SDK with UID rules | Existing proof of concept; rejected for connected alpha unless a reviewed device-bound mechanism closes every read/write bypass. PR #59 demonstrates the same-UID gap. |
| Trusted gateway + managed auth/storage | Proposed synthetic architecture. Centralizes proof, authorization, atomic changes and quota checks. Requires hosting, cost and operational review. |
| Self-hosted service on a home computer | Not the intended production option: depends on a computer remaining available and adds network/security maintenance. Local simulation only. |

## 3. Component boundaries

| Component | Existing foundation | Integration work |
|---|---|---|
| Acquisition and adaptive policy | :app local tracking, :core motion/cadence and permissions, pixelTrial APK | Feed only accepted fixes to the coordinator in a separately gated connected variant. Keep offline app and trial manifests unchanged. |
| Session coordinator | SyntheticShareGate, DeviceReplacementPolicy, local session logic | Single serialized owner of consent, generation, permissions, connectivity, clock and publish/revoke intent. Only explicit current-device approval starts collection. |
| Durable journal | SyntheticOutbox, Android receipt trial | Persist scope, sequence, immutable payload, capture boot/elapsed time and revocation intent atomically. One pending report, no accumulating offline history. Evaluate Room or equivalent after crash tests; no implicit storage choice. |
| Authorization transport | Local Firebase lab, account identity baseline | Gateway-bound operations, proof of device-key possession, replay protection, bounded authenticated delivery. Fake transport first; no public endpoint. |
| Receiver and UI | LabMap, LabReplayCheckpoint, ReportFreshness, shared-map family cards | Validate scope, confirmation, report age and highest sequence before display; keep selection/follow separate from authorization. Remove marker and derived activity on loss of authorization. |
| Diagnostics | Existing test counters and usage models | Counts, relative durations, error classes and estimated usage only. No IDs, credentials, plaintext/ciphertext location payload or exact capture times in logs. |

Keep :core platform-independent and use deterministic clocks, fictional slots and fault injection in tests. The existing :app is offline and :emulatorlab is debug-only, uses the demo project and no GPS. For the first integrated exercise, use a separate debug-only synthetic adapter/build or an explicitly isolated lab screen with no location permission. A later connected Android variant must not change the offline trial or inherit lab credentials/endpoints.

## 4. Authorization and pairing contract

All operations use verified account identity plus proof of the current enrolled device. Server state contains the account's current device key reference and monotonic generation. A plain installation ID, account token or client-provided generation is not device proof. Proposed key: non-exportable Android Keystore signing key (hardware-backed where available, with supported-device behavior tested). Enrollment and replacement require recent account reauthentication, an explicit action, a fresh server challenge and proof of possession. Synthetic service tests use generated disposable keys; production cryptographic protocol and recovery need review.

For subsequent operations, authenticate a short-lived, audience-bound service credential plus proof bound to the canonical operation, body digest, nonce, scope and credential. Nonces must be server-issued or otherwise replay-protected, single-use, and bounded in lifetime; do not invent cryptography or accept unsigned caller-supplied IDs. Establish an unambiguous encoding and use reviewed libraries. Idempotent retry uses a fresh transport proof for the same immutable logical operation ID, not a reused nonce. Validate authorization again before returning a previous result. Reject malformed fields, stale proofs, unknown keys and wrong operation/audience.

The proposed pairing is two explicitly named, distinct accounts and their current device generations. Proposed invitation duration: 15 minutes; one pending or active pairing per account for this alpha. Both are product defaults for review, not changes to existing 24-hour lab rules. A single-use invitation requires explicit acceptance by the intended partner; sharing remains off for both. Pair replacement or device replacement invalidates old invitation and pair generations, both publishers' previous approvals and queued reports. Require the partner to explicitly reaccept the replacement before either can share again. This is the proposed conservative recovery path when the previous phone is unavailable; no dependence on that phone to approve recovery. Deny old device reads/writes even while its account token remains valid. Only the trusted service rotates generations; check expected generation in the same transaction to prevent concurrent replacements from both succeeding. Do not let an old authenticated phone bypass recovery via an ordinary enroll call.

## 5. Operation contract (transport-neutral)

Names below are logical operations, not a deployed API. Every normal operation needs current verified device identity. Enrollment/replacement is the narrowly scoped exception with fresh account reauthentication and verified new-key possession; it cannot read/publish reports. The peer never supplies another publisher's identity as a writable target.

| Operation | Request intent | Required server effect |
|---|---|---|
| Enroll / replace | Proof, reauthentication, expected device generation | Register or rotate atomically; revoke old device, invalidate pair/session/invite scope. Return only confirmed current generation. |
| Invite / accept | Intended account, one-time invitation reference, expected pair state | Enforce two distinct current devices and one active pair; explicit accept; both publishers off. |
| Start | Pair generation, device generation, new logical operation ID | Create fresh publisher session and authorization lease; no sample visible yet. Old approvals invalid. |
| Publish | Current scope, session, next sequence, immutable report ID and payload | Validate exact next sequence, freshness, rate floor and current consent; atomically replace current report. Exact retry returns same receipt without renewing timestamps. Different payload under same ID or wrong generation is rejected. |
| Read / subscribe | Current pair and viewer device scope, last observed sequence | Authorize at delivery, never expose revoked, expired, mismatched or unconfirmed data; return current report or explicit unavailable status. |
| Stop | Current publisher scope and revocation operation ID | Disable and remove current report from authorized visibility; terminal for that session; idempotent confirmation. |
| Unpair | Expected current pair generation | Revoke both directions and invalidate pending invites, sessions and current reports; no future read or publish. |
| Reconcile | Current scope and pending operation IDs | Return authoritative state; pending local revocation is sent before any other report operation. Never convert recovery into consent. |

Use separate monotonic device generation, pair generation and publisher session ID, plus sequence per session. Logical report identity is (device generation, pair generation, publisher session, sequence); include account/publisher scope in authentication and storage. No rebasing queued reports onto a newer sequence or session. Expected generation and transition preconditions are checked transactionally. A previous result cannot be used to read a report once authorization is lost.

Connected storage needs only device registry, pairing/invite state, current session state, one report per publisher and bounded idempotency/revocation metadata. Do not store historical samples in the alpha. Retain a minimum replay/tombstone fence as long as old credentials/operations could be replayed; cleanup must not reopen old scopes. Initial schema and transaction emulator tests belong to 8C.8/8C.9, not this document.

## 6. Location and freshness contract

Keep the established five-second moving targets. In the synthetic integrated path use the established 60/75-second stationary experiment and 90-second stale / 120-second hidden boundaries. These are not measured physical guarantees or a decision to override local battery, permission, quiet-hours or adaptive safety policy. The real local policy and publication schedule must be reconciled against the field trial; never manufacture or repeatedly label an old fix as new to keep the map live.

A report separates original sensor capture wall timestamp (metadata), local boot and monotonic capture age, original report identity, and server acceptance timestamp. Check boot and elapsed freshness before queueing and again immediately before dispatch. A retry does not reset capture age, server receipt time or viewer deadline. A heartbeat is not a new location. Use a server challenge or bounded server-issued capture window for fresh synthetic publication proof; a client's declared wall time alone cannot prove a recent physical fix. Record the conservative remaining display lifetime at acceptance, and account for time before receipt and in transit. Test clock drift, missing timestamps, reboot, delays and expired queue. Do not claim that proof of possession or a signed payload proves real GPS accuracy.

The viewer uses a monotonic local deadline bounded by original report age, server authorization and current report lease. A cached or pending snapshot is not current. At observed disconnect or lost authorization, hide in the first alpha rather than extend a location lease. Connected and authorized but aging reports may show last known at 90 seconds, without follow or motion; hide by 120 seconds or earlier authorization expiry. A new confirmed sequence may recover display; an old duplicate cannot revive it. Neither network detection nor five-second delivery is instantaneous or guaranteed.

Evaluate a bounded foreground subscription/long-poll with authorization on each delivery and lease expiry, rather than an always-on five-second polling loop or direct unrestricted database listener. Use finite request lifetimes, cancellation, backoff/jitter and request budgets; verify both directions and motion wake. A streaming transport must terminate or revalidate on rotation/revocation, including in-flight responses. Delivery that was authorized before revocation cannot be recalled; the client must clear on invalidation and original expiry. No background viewer polling or push payload coordinates in this milestone.

## 7. Stop, disconnect, restart

One serialized coordinator owns local sensor stop, consent and publication dispatch. Immediately stop acquisition and cancel scheduled/in-flight work when the user stops; persist revocation intent and discard unsent data in one transaction before retry. If persistence fails, stop anyway, fail closed, show storage/revocation error and prohibit publishing until repaired. A remote request already in flight may commit before revocation is observed; server revocation must be terminal and invalidate later writes. Stop is per publisher; unpair invalidates both. Distinguish local Stop, pending remote revocation and confirmed remote Stop. Never promise immediate remote revocation when offline.

Reconnect: authenticate current device and verify pairing; if revocation pending, dispatch only revocation or authorized reconciliation until confirmed, even after process recreation. Do not retry old publication when state is ambiguous, expired or revoked. No auto-start from persisted ACTIVE, restored backup, old approval or a service restart. Foreground location service requires the user's action, permission and visible notification Stop. Physical controls, Android restrictions and reboot behavior need field tests, not workarounds.

## 8. Privacy and retention decision proposed

Recommend end-to-end encryption of location payloads before enabling real sharing. Device signing keys authenticate requests, but are not automatically encryption keys. Use a reviewed authenticated key agreement and AEAD implementation/library, distinct keys and nonces, bind report scope and sequence as authenticated data, verify the partner key out of band (e.g. QR/fingerprint confirmation), and rotate/reconfirm keys on replacement or re-pair. No plaintext fallback. Keep keys and sensitive state app-private/no-backup; lost keys require re-pair rather than recovering old locations. Document which metadata the service can see (account/device/pair references, sequence, receipt time, encrypted length, connection activity); encryption does not hide all metadata. Synthetic slots need no real-location encryption until cryptographic test vectors are ready. If service-readable coordinates are explicitly chosen instead, document the privacy tradeoff and review before any real-data approval.

One encrypted current report per publisher, replace on update; no stored history. On Stop/unpair/replacement invalidate reads immediately at server commit and schedule deletion. On expiry deny reads independently of deletion timing. Propose removing expired ciphertext within 24 hours as a cleanup target, not a verified deletion guarantee; choose and test provider cleanup, backup exclusions, retention, error handling and monitoring before real-data use. No sensitive payloads in logs, analytics, crash reports, CI artifacts, notifications or backups. Retain only minimal necessary authorization/replay metadata. No guarantee of erasing data already received or captured by a peer.

## 9. Cost and operations

Requirements target normal hosting $0 and $5/month contingency, not permission to enable billing or a hard spending cap. Earlier direct-Firestore usage estimates are baselines, not forecasts for a gateway. Measure full gateway requests (enrollment, proof, read/subscribe, publish, retries, revocation, storage transactions, cleanup, auth, network) in the synthetic two-phone run. Avoid assuming the same free tier applies to hosted compute or cleanup. Evaluate actual provider pricing, region, availability, quota enforcement and deployment requirements separately before a decision. Keep paid services disabled; propose 70%/90% usage alerts and stop admission of new report traffic at tested limits while preserving capacity for revocation/reconciliation. Local Stop remains available regardless of quota or outage. No automatic production provisioning.

## 10. Implementation increments and exit gates

| Increment | Deliverable | Acceptance evidence |
|---|---|---|
| 8C.7 (this PR) | Integration blueprint, proposed decisions, interfaces and dependencies | Review consistency with existing roadmap and safety gates; all existing CI remains green. No production authorization. |
| 8C.8 | Local trusted gateway and verified device registry, initially synthetic accounts/keys | Wrong key, stale generation, replay, unauthorized enrollment/replacement, concurrent rotation, direct-path bypass and old-device read/write denial. No public endpoint. |
| 8C.9 | Shared serialized coordinator, durable queue and gateway lifecycle | Pair/start/publish/stop/unpair transactions, idempotent receipts, stale queue/reboot, offline Stop/reconnect race, failed writes, restart and wrong acknowledgments. |
| 8C.10 | Integrated synthetic source-to-map exercise in both directions | Two disposable Android emulators, Location off, explicit consent, adaptive synthetic cadence, correct age, outage and recovery, force-stop/restart, device replacement, no auto-start; measure latency and usage. |
| 8C.11 | Private alpha deployment readiness | Reviewed provider/quotas, real-data privacy choice and encryption/recovery tests, retention and deletion, signing/rollback, dependency/security review, physical 8A control and fresh screen-off sample evidence. Request explicit approval before real data/cloud deployment. |
| Connected private alpha | Two real consenting phones, only approved features | Verified controls, actual peer latency, disconnect/expiry, revoked/old device access denied, signed private build, no unexpected cost or data disclosure. |
| 8B / 9 | Seven-day matched battery/reliability and private deployment | Physical evidence, measured cadence, signing-key backup/update/rollback and user acceptance. No claim that earlier phase gates are accepted. |

8A independent Pixel trial remains available now, without connectivity or real sharing. 8B tuning uses those measurements and the authorized connected alpha. Keep history, geofences and other secondary feature gates separate. The milestones above are proposed subincrements of 8C, not a redefinition of the ten-phase roadmap.

## 11. Decisions to review before implementation/deployment

Synthetic implementation may proceed on the proposed gateway design without activating cloud services. Decisions still requiring explicit review before real deployment: hosted provider and cost, one device and one pair per account, 15-minute invitation, partner reacceptance on replacement, end-to-end encryption and key verification/recovery, deletion deadline and retention, actual connected cadence and physical acceptance. No assumption of consent to any of those changes from merging a planning PR. No real location collection/transmission without each owner's explicit opt-in and tested authorization.

References in the repository: [private backend plan](PRIVATE_BACKEND_PLAN.md), [security gates](SECURITY.md), [requirements](REQUIREMENTS.md), [durable outbox](SYNTHETIC_DURABLE_OUTBOX.md), [Android receipts](ANDROID_SYNTHETIC_RECEIPTS.md), [physical Pixel checks](PIXEL_FIELD_CHECK.md), [roadmap](DEVELOPMENT_ROADMAP.md).
