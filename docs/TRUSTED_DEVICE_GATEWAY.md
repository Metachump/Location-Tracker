# 8C.8 · Local synthetic trusted device gateway

**Implementation evidence, not production acceptance.** This increment implements a local, synchronous, in-process authorization boundary in `firebase/gateway/device-gateway.mjs`. No HTTP listener, Android integration, Firebase Admin SDK, real identity provider, cloud service or location data. The existing offline app, debug emulator lab and rules remain unchanged.

Implementation update: [8C.9–8C.10](INTEGRATED_SYNTHETIC_SHARING.md) extends the gateway with optional durable state and signed pairing/publication operations. The original 8C.8 description below remains historical evidence for its scope and tests.

## Boundary and operation contract

`SyntheticDeviceGateway` is constructed by trusted service code with exactly two synthetic account names and a server-side credential verifier. The verifier must independently validate opaque credentials and supply authenticated claims, including account, audience, authentication time, issue time and expiry, on the same elapsed clock. The test fixture issues random opaque tokens and holds claims privately. It is not a production account verifier, an enrollment endpoint, or a source of real tokens. Never expose the constructor/verifier to an untrusted client. A real service must verify the identity provider's credentials, map trusted time to a bounded local elapsed deadline, and implement revocation and persistent storage.

Only two request methods are client-facing: issueChallenge(credential, request), then execute(credential, request, nonce, signature). No direct store access, arbitrary callbacks, coordinates, location report schema, peer data or sharing sessions. Request fields are strictly allowlisted:

| Operation | Request | Result |
|---|---|---|
| enroll | operation, generation=0, publicKey | One current device, generation 1, empty probe state |
| replace | operation, expected current generation, new publicKey | Atomically increment generation, invalidate pending challenges, clear probe state |
| probe-read | operation, current generation | Read own non-location probe value only |
| probe-write | operation, current generation, integer 0–3 | Write own non-location probe value only |

A plain account token or guessed generation is insufficient for probe access. The gateway owns its in-memory maps via private fields and never returns private registry records. Every operation re-verifies the credential and device proof before accessing or mutating state. No asynchronous work occurs between authorization and the state mutation. The scope here is **own-account device authorization**. Peer pairing/consent, publisher sessions, read/subscribe/publish/revoke lifecycle and durable journal integration are 8C.9 work, not implied by successful probes.

## Proof format and replay boundary

- Public key: canonical base64url encoding of DER SubjectPublicKeyInfo, restricted to P-256 (prime256v1). Validate import and canonical export. Use Node's built-in crypto SHA-256 and ECDSA verification of DER signatures; no custom signature algorithm. No private key ever enters the gateway.
- Trusted service issues a 32-byte random, single-use nonce, binding the signature to an ordered JSON array (audience/domain, random gateway instance ID, nonce, issue/expiry times, account, SHA-256 of exact opaque credential, SHA-256 of normalized operation and body, SHA-256 public-key fingerprint). The returned message is base64url-encoded UTF-8; the test device signs the decoded bytes. Server retains the exact message, verifies the request binding, then verifies the signature. The client cannot substitute its own challenge or alter the operation, generation, public key or value.
- Challenge expires after 15 seconds or earlier credential expiry. Credential lifetime at most 5 minutes. Enrollment and replacement require a trusted authentication time less than 60 seconds old at both issuance and execution. Replacement must use authentication strictly newer than the current registration and a distinct never-enrolled key. A prior authentication cannot rotate again after successful replacement. A valid recent authentication plus new-key proof represents the explicit signed enrollment/replacement action in this experiment; real reauthentication and recovery UX remain unimplemented.
- Consume a known challenge on the first execution attempt even if proof fails; a fresh challenge is required for retry. Recheck current state and auth on execution. A successful replacement removes all outstanding challenges for that account, increments the compare-and-set generation, and rejects even an otherwise valid account credential when signed by the old key. Generation never goes backward in the same service instance. The model limits each account to eight outstanding challenges and 32 total generations; expired challenges are purged. These are synthetic bounds, not production quotas. Clock rollback is rejected.
- In-memory state is not durable; restarting the service loses enrollments, generation fences and probe state. Do not use this module as a production service or restart it against live records. Production needs persistent transactional device generations and tombstones, hardened key registry, audited enrollment/replacement, abuse limits, server-issued service credentials, denial of alternate paths, and crash/restart safety. A compromised account with genuinely fresh reauthentication can attempt a replacement; partner reacceptance and recovery review are still required. A signed message is not proof of physical device location or hardware-backed key storage.

## Tests and CI

Run `cd firebase && npm test` (Node 24). The added `test/gateway-local.test.mjs` contains 16 tests, with generated disposable keys and deterministic elapsed time. Tests exercise enrollment/empty state, own-account isolation, same-account wrong key, payload/operation binding, exact credential binding, nonce reuse/cross-instance proof, exact expiry, credential revocation/expiry, wrong audience/account/credential lifetime, stale reauthentication, old-device reads/writes after replacement, competing replacement, key reuse, malformed requests/key/signature, bounded challenges and backward clock.

`npm run test:emulator` adds one test that seeds existing fictional documents using the emulator administrator, then checks direct reads and writes to proposed connectedDevices and connectedPairs/current paths fail for a valid account, second same-UID sign-in, partner, outsider and unauthenticated caller. It uses the existing catch-all deny rule and does not deploy or modify rules. The legacy demo paths remain available only for their existing synthetic trial. This does not prove a future deployed database or gateway implementation is protected.

Acceptance: all five existing workflows pass at the exact PR head. Expected 46 offline Node checks (30 previous + 16) and 95 emulator checks (94 + 1). All 16 new standalone tests passed locally on Node 22.16.0; both tested files matched their committed Git blob hashes. The complete offline suite, emulator test and Android workflows await CI. See PROJECT_STATUS.md for verification state.

## Next increment: 8C.9

Build a trusted pairing/session lifecycle behind this boundary, with explicit partner acceptance and per-publisher consent, scoped authenticated operations, persisted generation/sequence, one pending report, idempotent receipts and revocation-first recovery. Integrate durable state with current-device checks atomically rather than trusting a result returned earlier by the gateway. Preserve the synthetic-only boundary and keep all Android manifests, real GPS, deployment and billing untouched. Full Android key integration, encryption, recovery/retention approval, production verification and physical Pixel gates remain open.

See [8C.7 integration blueprint](CONNECTED_ALPHA_ARCHITECTURE.md) and [private backend plan](PRIVATE_BACKEND_PLAN.md).
