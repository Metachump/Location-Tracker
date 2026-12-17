# 8C.11D.2C.2A — Hosted synthetic runtime readiness (no deployment)

Update: PR #71 corrected head passed all six workflows, including 23 Cloudflare tests and both builds. See [8C.11D.2C.2B closed deployment readiness](CLOSED_DEPLOYMENT_READINESS.md) for exact lock provenance and guarded manual deployment preparation.

CI correction: PR #71 CI correction: run 50159006588 / job 154676533438 passed all 20 prior Cloudflare tests, disabled preflight and both Wrangler dry-run builds. Two new workerd tests failed at inviter self-accept (expected 403, actual 503). The hosted Worker allowed a DENIED exception to escape blockConcurrencyWhile; Cloudflare documents that a rejecting callback resets the Durable Object. Catch expected denials inside the callback and return 403; unexpected faults still fail closed with 503. Pairing tests now require denied proof consumption, preservation of another device's outstanding proof and credentials, and unchanged pair/consent. Corrected CI pending; no deployment.

Reference: https://developers.cloudflare.com/durable-objects/api/state/#blockconcurrencywhile

PR #70 merged at c09a209. Five of six automatic workflows were confirmed successful on 333b0cc; Paired family exchange remained in progress at verification. User confirmed Cloudflare subdomain familytracker.workers.dev. Workers Free, $0-only, Google sign-in and manual GitHub Actions remain the approved decisions. Proposed endpoint: https://family-tracker-synthetic-trial.familytracker.workers.dev. **This is an intended address, not an active service. No deployment, billing, real account configuration, real GPS or signing.**

## Local bundle and runtime

- Wrangler 4.175.0 is pinned alongside existing JOSE 6.3.1 and Miniflare 4.20260730.0. The explicit local build invokes Wrangler only with deploy --dry-run, explicit disabled config and local output directory. No default Wrangler config, credentials, upload step, API mutation or public routes. The script rejects common Cloudflare credential environment variables and checks both configs before building. Telemetry is disabled for the build. Both configs disable Worker/preview URLs and observability, with HOSTED_SYNTHETIC_ENABLED=0.
- The actual hosted-synthetic-worker.mjs candidate and a separate local-only fixture are bundled into different ignored directories. The latter injects locally generated public JWKs and a controlled test clock through trusted test code. The public Worker route allowlist cannot forward private fixture inspection/clock paths. Never deploy the fixture. No real Google token, subject or provider call is required.
- Three runtime tests execute in Miniflare/workerd on the bundled output: actual disabled candidate rejects admission; fixture exercises two independent Google-shaped identities, enrollment and renewable device grants, pairing, verified encryption keys, two-way encrypted current reports, exact retry, ciphertext-only SQLite inspection, Stop, expiration and retention sweep; restart retains registered device generations but rejects old credentials, pending proofs and prior consent. Explicit private alarm invocation is not evidence that deployed scheduled alarms run on time.
- Invalid or expired credentials cannot use the separate retirement allowance; they can consume normal capacity. A valid renewable credential is required to classify Stop/unpair as retirement traffic. A valid credential alone is not enough to execute Stop/unpair: the shared engine still verifies the fresh signed request. This is not a guaranteed remote-stop reserve; an attacker holding a renewable credential may exhaust the reserve and provider limits remain separate.
- CI and optional manual preflight resolve a lockfile if absent, then use npm ci and run the original 20 Cloudflare tests, disabled config check, local bundling and three new runtime tests. CI preserves the resolved package-lock.json as a review artifact for seven days. **This is not a committed/reviewed lockfile.** Obtain the artifact from a successful run, inspect its package versions and integrity/resolved URLs, commit it to cloudflare/package-lock.json through a reviewed PR, then require npm ci from that lock. No dependency updates or paid activation without review.

## Verification

The assistant container confirmed Node 22.16.0/npm 10.9.2; npm registry lookup failed with EAI_AGAIN. Dependencies, actual bundles, full tests and lockfile could not be generated locally. Three new tests are committed, expected Cloudflare total 23 (20 existing plus 3 bundled workerd), existing offline Node 72 and Firebase emulator 95. Require all six automatic workflows on final PR head, including both bundle PASS markers and all three runtime tests. The optional manual preflight is not a seventh automatic workflow. No provider quota, real Google authentication, actual hosted scheduling, physical device or APK testing is claimed.

Local instructions for trusted personal machine:
```sh
cd cloudflare
npm install --package-lock-only --ignore-scripts --no-audit --no-fund
npm ci --no-audit --no-fund
npm test
node preflight.mjs
npm run build:hosted:local
npm run test:hosted:runtime
```

## User account setup — no Worker creation yet

1. Cloudflare: confirm two-factor authentication and Workers Free; subdomain familytracker.workers.dev is user-confirmed, account ID already located. Do not enable paid features, create Worker or enable automatic builds.
2. GitHub: prepare a protected environment named cloudflare-synthetic-trial under repository Settings > Environments. Restrict deployments to the reviewed main branch; require manual review if available for repository plan. No credentials required to run current tests. Before actual deployment, verify repository protection and account-plan eligibility; if environment reviewers are unavailable, require an explicit reviewed commit and user-controlled manual approval rather than assuming approval protection. Do not add deployment credentials until workflow and exact token permissions are reviewed.
3. Google: create a separate personal Google Cloud project only if desired, configure OAuth consent as External/Testing with exactly the two consenting test users and no unnecessary scopes. No billing linkage needed for this planned sign-in flow. Create Web client ID (backend audience) and Android client ID only once package and actual signing-certificate SHA-1 are agreed for the connected test build; do not invent either. Google OAuth client IDs are not passwords; client secret, ID tokens, refresh tokens, subject IDs, Google passwords and signing keys must never be posted in chat or Git. Use approved private configuration. The Android Google Credential Manager flow must demonstrate nonce/presenter and reliable fresh auth_time; missing auth_time blocks enroll/replace, rather than substituting iat or weakening security. An independent local proof of live Google identity/fresh authentication is still required.
4. After green CI and lock review, create a minimally privileged account-scoped Cloudflare deployment token only against a separately reviewed workflow. Store in GitHub environment secrets; use a protected environment and explicit approval, not automatic push deployment. Trial runtime access key, subject mapping and expiration need private runtime bindings, never committed vars. Keep production endpoints and APK separate.

## Next gates

8C.11D.2C.2B: review committed lock, verify actual bundled runtime, prepare the exact protected manual workflow, verify Google test-client setup/fresh reauthentication and private subject mapping, confirm provider free-plan limits and retention. Then request separate explicit authorization to deploy the fictional-only candidate, first closed, then activate a bounded test window. Confirm actual quota/CPU/storage/alarms and remote retirement; disable trial and review retention. No real sharing until encrypted Android recovery, privacy review (including Cloudflare PITR retention), connected APK signing and both Pixels' consent/physical acceptance. No additional user account information is needed for this PR.

References: [Wrangler local dry-run bundling](https://developers.cloudflare.com/workers/wrangler/bundling/), [Miniflare modules](https://developers.cloudflare.com/workers/testing/miniflare/core/modules/), [Wrangler configuration](https://developers.cloudflare.com/workers/wrangler/configuration/), [Google Android backend verification](https://developers.google.com/identity/sign-in/android/backend-auth).
