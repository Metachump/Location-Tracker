# Local operator approval issuance

PR #76 merged and all six checks passed. User reports physical Pixel A tests underway, not yet accepted. This increment is local-only: no hosted runtime change, new HTTP route, real account enrollment, APK change, or provider action.

## Operator workflow

The prior independent enrollment contract is unchanged. Local operator tool verifies the exact two role-labelled subject records from the completed Google probes, rejects duplicate subjects and different audiences, and pins their identity scope to a P-256 administrator key. It uses the single web-client audience/presenter for now; a future Android presenter requires a reviewed provisioning decision before any registry is initialized in the cloud. The private profile contains an encrypted PKCS#8 private key (AES-256-CBC, Node/OpenSSL encrypted export) and signed scope pin; it is not a hardware-backed key or OS credential vault. Use a randomly generated strong passphrase of at least 24 characters, held separately in a trusted password manager. Do not put this passphrase or profile in GitHub, Worker bindings, Android, CI, chat or shared/cloud-synced folders. On Windows verify NTFS permissions manually (Node file mode does not establish Windows ACLs); on POSIX the CLI requires user-owned private directory and input files. Local OS/account compromise and malicious file replacement remain outside this protection. Keep the public key and intended scope independently reviewed before future provisioning. Never regenerate or change a pinned operator key to recover a deployed registry.

After merge, from the cloudflare directory on the personal computer, reuse the private folder containing alice-subject.json and bob-subject.json. To check without creating any key:

```powershell
node run-operator-approval.mjs check "$privateDir"
```

Expected output: Distinct accounts: PASS; same audience: PASS; role labels: PASS. Only share that result, never the records. **Do not initialize a real operator profile yet:** the Android OAuth presenter and device request flow are not ready. The future initialization command is:

```powershell
node run-operator-approval.mjs init "$privateDir"
```

This is an interactive local terminal only. Both owners must review their actual account-to-role mapping and consent. It asks for separate registry approval and a hidden passphrase twice, writes operator-profile.json exclusively (no overwrite), and does not contact Google or Cloudflare. The profile is private even though it also includes the public key.

## Future issuance (not ready for real phones)

The consenting device will provide a request file alice-device-request.json or bob-device-request.json, containing exactly role, purpose ("enroll"), generation (0), and canonical P-256 publicKey (DER SPKI base64url). The device owner must independently display or communicate the full SHA-256 SPKI fingerprint, base64url, through an authenticated out-of-band channel. The operator types that fingerprint (not one derived solely from the request file), confirms the role and explicit owner approval, and unlocks the encrypted profile with the passphrase. Neither the software nor the operator may claim that typing a matching value alone proves the owner's identity. The CLI creates an exclusive private role-initial-enrollment.permit file with a 120-second expiry. Delivery must be private and immediately followed by existing signed Google/device exchange; do not send permits through chat or GitHub. Delete expired/used permit files before another issuance; no silent overwrite. Backend still atomically consumes permit IDs, and signing a permit does not enroll a device.

```powershell
# Future only, after separately reviewed device-request and runtime integration:
node run-operator-approval.mjs issue "$privateDir" alice
```

This initial-only profile allows no replacement, recovery, revocation-based re-enrollment or Google-only bypass. No actual signer key generated for users in this change; tests use disposable fictional identities and keys. Physical Pixel A local tests can continue. Next: local bundled independent-mode integration, old-device proof and retirement/recovery review, then private synthetic hosted activation gates; verify preview URLs, token retirement and retention before deployment. No real-location transmission or billing.

## Scoped replacement and emergency retirement issuance — Phase 8

Implementation and fictional local verification only. **Do not run initialization or issuance with actual accounts or devices yet.** There is no trusted production registry inspection, Android request presenter, permit delivery or hosted retirement execution path. Existing initial-only v1 profiles and the default `init` and `issue` remain supported. There is no upgrade, repin, key recovery, registry migration or overwrite command.

Two explicitly selected **new** registry policies are available for future reviewed provisioning. A replacement-only v2 profile pins the existing old-device-proof scope; a retirement-capable v2 profile pins the scope with both replacement and retirement. The encrypted P-256 key, identity digest, capability policy and derived scope are validated on unlock; the v2 scope and policy are signed by the administrator key. The owner must separately retain and review the intended pinned scope. Setting a flag or editing an existing profile cannot switch policy. Initialization rejects an existing profile. The signed profile does not defend against replacement of the entire file by someone controlling the local account, or registry rollback.

```powershell
# Future only: only one of these, after independent owner review and provisioning approval.
node run-operator-approval.mjs init-replacement "$privateDir"
node run-operator-approval.mjs init-retirement "$privateDir"
```

For a v2 profile, ordinary initial enrollment also requires the operator to enter the independently verified pinned scope. New request schemas and commands for later private usage:

| Action | Private input file (replace alice with bob for the other role) | Exact fields |
|---|---|---|
| Replacement | alice-replacement-request.json | role, purpose ("replace"), scope, generation (1–31), currentFingerprint, publicKey (new canonical P-256 DER SPKI base64url) |
| Retirement | alice-retirement-request.json | role, purpose ("retire"), scope, generation (1–32), currentFingerprint |

```powershell
# Future only; these commands issue permits, never execute them.
node run-operator-approval.mjs issue-replacement "$privateDir" alice
node run-operator-approval.mjs issue-retirement "$privateDir" alice
```

The operator must independently verify the exact role, action, registry scope, current generation and current full canonical SHA-256 SPKI fingerprint using trusted registry metadata, not merely copy values from the request. For replacement, independently verify the new fingerprint with the consenting owner and reject the same key. The terminal asks separately for reviewed metadata, a role-specific explicit approval phrase and the hidden passphrase. Matching strings are not proof of identity or consent. The future trusted registry inspection and device-owner verification channels must be established before any real issuance. Input is exact-schema; no extra metadata or alternate action is accepted. Output is exclusive private role-replacement.permit or role-retirement.permit in the same directory (no overwrite). Delete expired or used permits after private review. No provider or registry access occurs.

Both permits use the existing verifier domains, a random unique ID and at most 120 seconds validity. Replacement's existing wire format binds the new fingerprint, role, purpose, scope and current generation; the independently reviewed current fingerprint is checked locally, not added to that wire format. The server requires a signature by the actual registered old key over the exact permit and both fingerprints, verified identity and new-key proof; issuance alone cannot replace or enroll. Retirement binds the exact current fingerprint and generation and is permanent denial only, not lost-device recovery. Verifiers recheck expiry/context, and the gateway persists consumed approval IDs and retirement state. Do not repin or reset a registry to bypass these safeguards. See [replacement](DEVICE_REPLACEMENT.md), [retirement](EMERGENCY_RETIREMENT.md), and [runtime integration](DEVICE_RUNTIME_INTEGRATION.md).

Operator secrets, profiles, private identifiers, scope records and permits stay on a trusted personal computer, not Android, the Worker, CI, GitHub or chat. Windows ACLs, trusted production registry read, authenticated owner-review/delivery channels, rollback, operator availability and recovery remain open. No service or new public route was added.

### Scoped verification

Node 24.24.0: 24 local focused tests passed (8 operator, 6 replacement, 8 retirement, 2 closed-deployment guard). Four new tests cover signed profile scope/policy and downgrade denial, independent review mismatch, exact wire contracts and expiry, and actual issued permits through the lifecycle and gateway including missing or wrong key proof, rotation, stale retirement, replay and restart. A disposable Linux interactive pseudo-terminal smoke passed check, scoped initialization, initial/replacement/retirement issuance, no passphrase echo, private 0600 output, overwrite denial, wrong generation/key denial and repository/CI denial. All synthetic files removed. Windows and full locked JOSE/workerd/Android suites not run locally; six PR suites required. No real profile or permit generated.

## Historical initial-only verification

Node 22.16.0: all four new core tests passed; tested source, test and both imported verifier/scope files match committed Git blobs. The exact CLI blob passed a disposable Linux pseudo-terminal test of check/init/issue, hidden passphrase, mode 0600 outputs, overwrite denial and rejection of a repository path. Initial attempt was correctly denied because the authoring container sets CI=true. Fictional test records and generated keys were removed with the temporary directory. Windows terminal and NTFS ACL behavior have not been tested, and the Node 24 full CI suite is pending (37 contracts and three existing bundled runtime tests expected). No live account or provider requests were made.


## Android owner review rehearsal

The [offline synthetic sign-in and provisioning screen](ANDROID_SIGN_IN_PROVISIONING.md) rehearses a separate operator/owner comparison and receipt validation using disposable keys in the emulator app. Its co-located fictional authority is not the real operator profile or an independent owner authentication channel. Never export or install the actual administrator private key on Android. Follow the proposed private handoff and trusted registry acceptance gates in that document before real issuance.
