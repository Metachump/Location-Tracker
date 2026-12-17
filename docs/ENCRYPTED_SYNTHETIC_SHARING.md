# 8C.11C · Encrypted synthetic sharing proof

Update: [8C.11C.2 Android encrypted sharing](ANDROID_ENCRYPTED_SHARING.md) integrates the encrypted protocol into the interactive emulator mode. The historical host-side proof below describes PR #65; production review and recovery remain open.

Status: implemented host-side proof; **not production security acceptance**. PR #64 merged at f85618c, and all five workflows passed on 372f8d8. No real GPS, coordinates, account credentials, production infrastructure or billing are introduced.

## What is implemented

The signed gateway now supports a separate encrypted pair mode selected explicitly with invite-encrypted. Existing plaintext fictional pairs and Android lab clients remain separate and unchanged. The mode cannot change within a pair. A confirmed encrypted pair rejects plaintext publish; legacy pairs reject publish-encrypted. Neither path is a real-location API.

| Operation | Purpose |
|---|---|
| invite-encrypted / accept | Explicit two-party pairing, sharing initially off |
| key-offer | Signed registration of each member's immutable X25519 public key for the current pair and device generation |
| key-read | Authorized retrieval of the public key transcript |
| key-confirm | Signed confirmation of the exact SHA-256 transcript fingerprint by each current device |
| start | Requires both matching confirmations in encrypted mode |
| capture / publish-encrypted | Preserve existing capture window, session, sequence and rate constraints; relay opaque nonce, ciphertext and tag only |
| read | Return only currently authorized unexpired envelope plus public metadata |
| stop / unpair / replace | Close session or pair; invalidate old publication and read permissions |

The existing P-256 signing keys remain separate from encryption keys. A replacement or unpair clears the old pair's reports and public offers; the new encrypted pair requires two new offers and confirmations. The gateway cannot derive the encryption keys from the public transcript. Private encryption keys and derived keys live only in the host client module, never in the gateway. Server authorization remains essential; ciphertext is not a substitute for consent or revocation.

## Client proof and wire contract

- Node's standard crypto library creates fresh X25519 key pairs. Public keys use canonical DER SubjectPublicKeyInfo encoded as unpadded base64url.
- Transcript: UTF-8 JSON ordered array [protocol version, pair UUID, two account-sorted [account, deviceGeneration, publicKey] entries]. Compare the full 64-character SHA-256 hex fingerprint across the two independently trusted endpoints before confirming. The host test owns both endpoints and supplies the comparison independently of the gateway. Production requires an actual out-of-band QR/fingerprint confirmation UI with verified identity; a code copied from the same gateway is not independent verification.
- X25519 shared secret, HKDF-SHA256 with the transcript hash as salt, and distinct sender-specific info derive two 256-bit AES keys. Direction-specific keys prevent simple reflection. Use AES-256-GCM, a fresh random 96-bit nonce per report and a 128-bit authentication tag. The only payload in this proof is two bytes: fictional slot 0–3 and motion enum index. There is no coordinate schema. The ciphertext has fixed size; nonce, ciphertext and tag use canonical unpadded base64url.
- Authenticated associated data: ordered JSON array [protocol version, pair, sender, deviceGeneration, session, sequence, capture UUID, keyId]. The gateway assigns sender and generation from verified identity; it stores only the public scope and encrypted body, not slot or motion. Receiver checks the expected authenticated scope, validates tag and only then advances its in-memory replay fence. Failed authentication does not advance that fence. A client seals each report identity at most once and must retain the identical envelope for retries. The gateway preserves original capture and acceptance timestamps for exact duplicate requests and rejects changed ciphertext for the same sequence.
- On local close the client drops the key reference and overwrites derived key buffers on a best-effort basis; this is not a secure-memory-erasure guarantee. The proof deliberately has no key persistence, backup, recovery or automatic reuse. A new process must use fresh keys and a fresh verified pair rather than restore old encryption consent or reset a replay fence. There is no automatic plaintext fallback.

## Security boundaries and remaining work

This is a protocol experiment using standard primitives, not an independently reviewed E2EE protocol or a claim of protection against every malicious server. The public transcript fingerprint must actually be compared through an independent trusted channel. The server still sees account/device/pair scope, sequence, capture reference, receipt times, traffic patterns and envelope length; it can drop/delay traffic, and freshness/authorization metadata is trusted from the gateway. A previously authorized peer may retain disclosed plaintext or ciphertext; revocation cannot recall it. A shared directional secret does not provide nonrepudiation against the other authorized peer. No claim of forward secrecy after key compromise, durable secure key storage, hardware-backed encryption keys or secure deletion. Random nonces are bounded by the fictional experiment; production needs a reviewed nonce/key lifetime policy. This proof is not integrated into the Android coordinator, journal or map: the interactive Android demo still uses plaintext **fictional** slots. Never use that mode for real locations.

Before production: review protocol and threat model independently, implement verified Android key exchange and real out-of-band confirmation, persistent safe key handling and replay protection, encrypted-only durable outbox and receiver, key rotation/recovery with no fallback, interoperability test vectors, actual two-emulator encrypted exchange and restart tests. Resolve metadata retention and deletion, provider, real authentication, private APK and both physical Pixel gates. No real data before explicit approval.

## Verification

Seven new offline tests extend connected-local.test.mjs (expected 67 offline Node checks, 95 unchanged Firebase emulator checks). They exercise both confirmations before Start, bidirectional encrypted publication and ciphertext-only persisted report fields, no plaintext fallback/exact retry, modified nonce/ciphertext/tag/scope and replay, substituted keys and reflection, Stop/expiry/unpair, and device replacement with a fresh transcript. Existing five workflows must pass on the new head. No local execution of the committed suite at submission. No Android permission, tracking interval, legacy Firebase rule, hosting or billing changes.

Next: encrypted Android integration and peer verification UX; then 8C.11D hosting, retention and private APK readiness. Do not mark E2EE production accepted based on this proof.
