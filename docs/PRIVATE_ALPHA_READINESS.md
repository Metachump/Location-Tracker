# 8C.11A · Android recovery and private alpha readiness

Update after PR #75: user has one physical Pixel available and approved [single-device-first acceptance](PIXEL_FIELD_CHECK.md). Independent local functional and performance checks need not wait for B. Both phones are still required for actual peer acceptance; neither phone's results establish the other's hardware-specific performance. No physical tracking results yet.

Update: [8C.11D.2C.2A hosted runtime readiness](HOSTED_RUNTIME_READINESS.md) adds local bundle/workerd checks and lockfile review artifact. Hosted deployment, actual Google login, privacy/retention and connected APK/physical acceptance remain pending.

Update: [8C.11D.2C.1 hosted synthetic preflight](HOSTED_SYNTHETIC_PREFLIGHT.md) adds a closed-by-default hosted candidate, identity verifier and trial quotas. Real Google/Cloudflare account setup, bundled workerd verification, provider privacy/recovery and actual deployment are pending.

Update: [8C.11D.2B local identity lifecycle](LOCAL_IDENTITY_LIFECYCLE.md) implements mock identity/device grants; real Google verification and fresh reauthentication, abuse controls and hosted synthetic trial remain outstanding.

Update: [8C.11D.2A local Cloudflare backend](CLOUDFLARE_LOCAL_BACKEND.md) implements the local SQLite adapter and encrypted-only gateway. Cloudflare Free is selected; production authentication, privacy review, hosted synthetic testing and connected APK gates remain open. No deployment authorization.

Update: [8C.11D.1 hosting, retention and offline APK readiness](HOSTING_RETENTION_APK_READINESS.md) records PR #66 green CI and the next implementation gates. Provider selection, production persistence and auth, connected APK and real-data approvals are still open.

Update: [8C.11C.2 Android encrypted sharing](ANDROID_ENCRYPTED_SHARING.md) upgrades the interactive emulator path to encrypted-only operation. PR #65 corrected CI passed. Production encryption review, secure persistent recovery and physical acceptance remain open.

Status: implementation increment; **not approved to deploy**. PR #62 merged at 774c04c; all five workflows passed at 3425632. This increment strengthens the new signed gateway path before introducing real location data.

Implementation update: [8C.11B interactive synthetic mode](INTERACTIVE_SYNTHETIC_GATEWAY.md) adds a user-facing debug-emulator screen and paired UI acceptance exercise. PR #63's corrected head passed all five workflows. The production readiness gates below remain open.

Implementation update: [8C.11C encrypted synthetic sharing proof](ENCRYPTED_SYNTHETIC_SHARING.md) adds a host-side encrypted pairing and publication path. PR #64 passed all five workflows. Android encryption and independently verified peer-key UI remain open; no deployment authorization.

## Android recovery exercise

The paired Android test now creates disposable P-256 signing keys using AndroidKeyStore rather than exportable Java software private keys. Each run uses a unique alias; the test checks that the private key cannot be exported and reloads the same alias in a fresh process. This is evidence for the emulator Keystore API, not hardware-backed attestation or a production enrollment/recovery policy.

The new GatewayRecoveryJournal stores a synthetic pair ID, device generation, anticipated server session and local outbox UUID in an AtomicFile under noBackupFilesDir, before Start is requested. It is a retirement fence, not saved consent. The outbox atomically discards pending data and persists revocation; the scope is cleared only after matching confirmed remote Stop and local retirement. These are separate files with conservative ordering. This test exercises recovery after both writes complete; crash between writes, ambiguous Start, corruption, missing key, and already-revoked/replaced remote scopes need a generalized production coordinator and further tests.

The CI script still exercises two distinct reports in both directions and exact signed retries. It then queues a third fictional report on Alice, injects a 503 for her requests before gateway execution, confirms the queued sample remains unacknowledged, performs local Stop, clears the map, and persists revocation. The host force-stops the live instrumentation process while the fault remains active. With transport restored, the new process must reload the same key and retirement scope, see a blank map, confirm sequence 2 (the queued third report never committed), send Stop before any capture/publication, and verify capture is denied in the closed session. Bob must observe the peer disappear. Location is off throughout. Keys and synthetic journal data are removed on successful cleanup.

This is one role order and a deterministic service-side transport fault, **not** a measured radio outage, power-loss test, or proof of automatic production reconnect. The new recovery phase is explicitly invoked by instrumentation, not an Android background task. Existing UI and offline application are unchanged. No new permissions or real GPS. Both-role fault runs, actual network/radio interruption, reboot, active-process death before local Stop, and unattended lifecycle integration remain open.

## Usage evidence

The disposable loopback bridge records only aggregate request count, request/response JSON body bytes, successful executions, injected unavailable responses and maximum server handler duration. No payloads, keys, credentials, exact user timestamps, coordinates or account identifiers are logged. The paired script prints gateway_metrics after successful recovery. This omits HTTP headers, TLS, transport retransmission, device scheduling, hosted storage/compute and maps. Handler time is not end-to-end peer latency. No extrapolation to monthly billing or production throughput from this short test.

## Readiness gate register

| Gate | Evidence or decision required | Status at PR submission |
|---|---|---|
| Signed gateway lifecycle | PR #62 five green workflows, 60 expected offline and 95 emulator tests | Previous CI green; rerun required |
| Android key continuity | Non-exportable P-256 key and same enrolled key after force-stop | New instrumentation awaiting CI |
| Durable Stop recovery | Pending report discarded, old sequence unchanged, confirmed Stop, peer cleared | New instrumentation awaiting CI; generalized recovery open |
| User-facing connected mode | Visible opt-in/start/stop, permission loss and no automatic resume | Not implemented |
| End-to-end privacy | Reviewed authenticated key agreement and AEAD, peer verification, rotation, tamper and replay tests, no plaintext fallback | Proposed; not implemented |
| Retention | Current-only encrypted reports, expiry independent of physical deletion, backup/log exclusions, deletion and failure tests | Proposed; not implemented |
| Production identity and storage | Verified real identity provider, secure credential lifecycle, persistent transactional generation and revocation fences, deny direct storage access | Not implemented |
| Provider and budget | Compare hosting, quota, region, availability, security, compute/storage/egress costs; measured traffic; tested revocation capacity on quota failure | No provider selected or billing authorized |
| Private build and rollback | Permanent app ID, release-only configuration, offline signing key backup, reproducible build, signed update and rollback exercise; no secrets in repo | Not complete |
| Physical 8A | A passes consent, Stop, no automatic restart and fresh screen-off local tracking; B essential independent compatibility and consent checks before joining | A available; results pending |
| 8B / connected reliability | Seven-day matched battery windows, actual latency, real radio interruption, reboot, force-stop and permission loss | Pending authorized connected build |
| Deployment approval | Review all security and privacy gates; explicit approval for production infrastructure/billing if required and each user's real sharing consent | Not granted |

Proposed defaults from 8C.7 stay proposals: two users, one device and pair per account, 15-minute invitation, explicit reacceptance on replacement, end-to-end encryption, one current report, expired ciphertext cleanup target within 24 hours, $0 normal hosting target and $5/month contingency. Do not treat these as a signed-off cost cap or change the existing cadence. No production configuration, account, project, endpoint, rule deployment, billing, release signing or real sharing is created by this PR.

## Next increments

1. Generalize Android recovery into a serialized, user-facing synthetic coordinator. Cover ambiguous Start, process death while active, lost key/backup recovery and both device roles. Do not expose real location or reuse demo credentials in a connected release.
2. Implement and review an encryption proof-of-concept with standard vetted primitives, key verification, rotation, tampering and replay tests, and no plaintext fallback. Resolve privacy and recovery choices before real-data use.
3. Evaluate hosting and quotas with measured request patterns, harden transactional persistence, implement deletion/retention, and review security. Prepare signed private build and rollback procedures, independent of deployment.
4. Complete A local field tests first, without waiting for B. Require B's own essential controls and both-phone peer checks before shared use; request explicit approval before any authorized connected alpha.

## Verification

All five required workflows must pass at the final PR head. No new offline Node or Firebase emulator tests; expected counts remain 60 and 95. Paired family exchange must include gateway_offline=PASS durable Stop before force-stop, gateway_metrics with a nonzero unavailable count, and connected_gateway=PASS both Android emulators. No local Android build or instrumentation execution at submission. See [integrated sharing](INTEGRATED_SYNTHETIC_SHARING.md), [architecture](CONNECTED_ALPHA_ARCHITECTURE.md), [physical checks](PIXEL_FIELD_CHECK.md) and [deployment](DEPLOYMENT.md).
