# Secure local enrollment approval issuance (8C.11D.2C.2D.2B)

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

No replacement, recovery, revocation-based re-enrollment or Google-only bypass is allowed. No actual signer key generated for users in this change; tests use disposable fictional identities and keys. Physical Pixel A local tests can continue. Next: local bundled independent-mode integration, old-device proof and retirement/recovery review, then private synthetic hosted activation gates; verify preview URLs, token retirement and retention before deployment. No real-location transmission or billing.

## Verification

Node 22.16.0: all four new core tests passed; tested source, test and both imported verifier/scope files match committed Git blobs. The exact CLI blob passed a disposable Linux pseudo-terminal test of check/init/issue, hidden passphrase, mode 0600 outputs, overwrite denial and rejection of a repository path. Initial attempt was correctly denied because the authoring container sets CI=true. Fictional test records and generated keys were removed with the temporary directory. Windows terminal and NTFS ACL behavior have not been tested, and the Node 24 full CI suite is pending (37 contracts and three existing bundled runtime tests expected). No live account or provider requests were made.
