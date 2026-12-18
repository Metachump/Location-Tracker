# 8C.11D.2C.2D.2C — Local independent enrollment runtime

PR #77 merged at f57c5eb; all six workflows passed. The user is away from the computer holding private subject records. No private inputs are needed for this change; the read-only operator check remains pending and must pass before provisioning. Physical Pixel A acceptance results remain pending.

## Boundary

The separate bundled local workerd fixture injects the existing independent enrollment verifier into both GoogleIdentity and SyntheticDeviceEngine through trusted constructor-only arguments. The hosted candidate does not read any independent-mode binding, and the injection requires a test key resolver; the deployed closed Worker, config, deployment guard, public route list, quota, and dependencies remain unchanged. The fixture must never be deployed. The test host uses the actual operator issuance module with generated fictional subjects and an ephemeral encrypted P-256 profile. Only the administrator public key and public JWKS enter workerd; no private signing key, live account, or real Google requests. Tests bind the fictional registry to a single web audience/presenter, matching the current operator tool, not final Android provisioning.

## Acceptance

Three added bundled runtime checks:
- Google authentication with or without auth_time cannot enroll without the right independent permit; wrong role/key rejected. Two valid enrollments and key-bound renewals, mutual encrypted pairing, fictional reports in both directions, ciphertext-only storage, Stop and unpair.
- Expired permit denied at exchange; expiration after challenge denies execution; neither device nor approval consumption committed until valid fresh permit and proof.
- Restart retains pinned scope, device registry and consumed approval IDs, denies old grant/challenge and revokes consent; signed renewal works, replacement denied even with fresh auth_time.

Existing three bundled runtime tests remain unchanged in intent, with legacy fixture defaults preserved; no production fallback added. Expected 37 existing Cloudflare contracts + six bundled workerd tests = 43. Require all six CI workflows and both dry-run bundles. Node 22.16.0 available locally; npm registry DNS lookup failed with EAI_AGAIN and locked Miniflare/JOSE are unavailable. New runtime tests not yet executed in this environment; no claim of live provider or Android acceptance.

## Next

Review independently authorized device replacement/retirement and fail-closed lost-device recovery, Android audience/presenter and device-request design, then separate reviewed hosted activation/shutdown. Do not initialize real operator profile, provision subjects or activate billing/public routes/real locations. Confirm distinct accounts and preview URL/token retirement on the personal computer/dashboard before provisioning. No physical testing needs to be repeated solely because of this backend increment.
