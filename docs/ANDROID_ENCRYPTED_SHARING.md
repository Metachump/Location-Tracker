# 8C.11C.2 — Android encrypted synthetic sharing

Update: PR #66 passed all five workflows. [8C.11D.1](HOSTING_RETENTION_APK_READINESS.md) adds a Node-to-Android known-answer vector and lost-key rejection; persistent encryption recovery and actual encrypted-path crash/transport acceptance remain open.

PR #65 merged at 9fb0164; all five required workflows passed on corrected head 99567e8. This increment upgrades the interactive debug emulator mode to encrypted-only fictional pairing. The older scripted plaintext lab exercises remain isolated, unchanged and fictional. No actual location schema, real accounts, GPS access, cloud deployment or billing.

## Interactive flow

Use the existing disposable bridge setup in INTERACTIVE_SYNTHETIC_GATEWAY.md. Android 13 or later is required for this encrypted mode (XDH provider support); CI uses Android 35. Location must be off and the device must be an emulator. Enroll both roles with their own disposable credentials. Invite and accept as before; the interactive screen creates only invite-encrypted pairs and refuses legacy plaintext invitations. Before Start:

1. Each role chooses Offer encryption key. An ephemeral X25519 key is created for the current pair; the P-256 Android Keystore signing key is unchanged.
2. Both screens compute and display their own full SHA-256 transcript fingerprint from the two current public keys, verifying their own key and device generation. Compare the full 64 hex characters in person or over an independently trusted channel. Enter the other device's displayed fingerprint and choose Confirm partner fingerprint. Never use a value copied solely from the gateway.
3. Start is guarded until both signed confirmations are observed. Both roles independently choose Start. Only encrypted publication is sent. The gateway retains opaque nonce, ciphertext and tag and public authorization/timing metadata. The peer authenticates and decrypts before updating the map. Five-second moving and existing stationary targets are unchanged.

The Android implementation uses standard XDH, SHA-256, HmacSHA256 (RFC 5869 extract and one-block expand), AES/GCM/NoPadding and secure random nonces. It follows the host protocol's canonical transcript, directional derivation, two-byte fictional body and authenticated report scope. Invalid key or fingerprint, tag or scope fails closed. A successfully decrypted report advances the in-memory replay fence; the existing persistent map sequence checkpoint is committed before display. Duplicate reports do not renew visibility.

## Durable envelope and recovery

EncryptedReportJournal uses AtomicFile in noBackupFilesDir. It stores the exact envelope and public scope only, before dispatch. Matching receipt fields are required to clear the pending envelope; no slot or motion values are persisted in that queue. Retirement scope is saved before Start, unchanged in purpose. Local Stop discards the pending envelope and requests remote Stop. Ambiguous transmission ends local consent; this implementation does not automatically retry an old encrypted report. The gateway still supports exact-envelope idempotence, tested in PR #65. A restarted coordinator discards pending ciphertext and reconciles the retirement scope before sharing; no old consent is restored.

Payload encryption keys are deliberately ephemeral, separate from the durable Android Keystore signing key. Unpair/replacement or activity destruction retires the in-memory encryption context. A process restart cannot restore or re-offer an old private key: explicitly unpair the old pair and invite/accept and verify again. An old plaintext interactive journal requires a fresh disposable run. Neither persistent encryption-key recovery nor a device-replacement UI is implemented. There is no plaintext fallback. Separate journal crash windows and actual Android process-loss/radio-outage recovery on the encrypted path still need dedicated tests.

## Verification

The existing paired interactive workflow now invokes on-device checks for mismatched fingerprints, tampered tag, repeated seal/open, reflected report, exact ciphertext journal reopen and mismatched acknowledgment, then drives both actual screens. The host reads each emulator's independently calculated public fingerprint and transfers the other endpoint's displayed value; it does not read a fingerprint from the gateway. Both endpoints must confirm before Start. Both map markers must appear from decrypted reports. A snapshot inspection while both publishers are active checks the server's current reports contain ciphertext and no slot or motion fields. The script retains Stop, peer disappearance and unpair tests. Required markers: encrypted_gateway=PASS opaque current reports and encrypted_gateway=PASS both Android emulators, alongside all previous paired recovery markers. This tests two Android clients with Node transcript validation/relay; independent cross-language payload test vectors, hardware-backed encryption keys, real peer identity verification, cryptographic review and physical testing are still open.

No local Android SDK/Gradle compile or instrumentation execution is recorded. All five existing workflows must pass on the final head. Expected offline Node 67 and Firebase emulator 95 unchanged. No new permissions, provider choice, billing, deployment, private signing or tracking configuration changes.

Next: 8C.11D hosting, retention and private APK preparation with remaining encryption/recovery/physical/security acceptance gates tracked separately. Real sharing must remain off until those gates and explicit user approvals are satisfied.
