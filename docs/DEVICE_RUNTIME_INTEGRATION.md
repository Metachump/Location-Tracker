# Phase 8 — Device runtime integration

Verified baseline: PR #80 merged at af663842; all six pull-request and four main push workflows passed. The eight retirement contracts from #80 have CI evidence, not live-provider or physical evidence.

## Scope

Use the separate local Wrangler dry-run fixture, Miniflare/workerd and real Durable Object SQLite snapshots. The legacy and initial-only paths retain the existing six bundled runtime tests. Retirement-capable scope is explicitly selected only in the fixture via trusted constructor injection, with a disposable P-256 admin key and generated fictional Google-shaped identity. No real credentials or provider calls.

The hosted candidate has a constructor-only closure registration for a trusted local fixture with both the injected identity resolver and retirement-enabled approval policy. It is not a public object method, HTTP route, environment switch in the candidate, or deployed operator interface. The private fixture direct-stub test routes are deliberately rejected by the outer Worker. No change to hosted enablement, HTTP allowlist, quota or reviewed dependency lock.

## Tests (authored; CI required)

- Successful replacement requires the independent administrator permit, old-device proof and new-key possession; rejects missing/wrong old proof and incorrect execution signer, clears ciphertext, key confirmations, both sessions and pending tickets, persists generation/approval fences and denies stale credentials and replay after restart.
- Expired replacement permit between challenge and execution leaves committed registry unchanged.
- Terminal retirement requires exact signed authorization; denies public route, client operation, wrong account and replay; invalidates both pending proofs and encrypted state; after restart denies renewal, re-enrollment and pairing with the retired role.
- Inject an actual SQLite UPDATE failure using a test-only trigger; verify 503, prior committed snapshot intact and failed instance unavailable. Remove trigger locally, restart with consent revoked and require explicit successful retry. This is not evidence of protection from whole-snapshot rollback or provider storage failure.

Test fixture advances a local synthetic clock; its offset is carried across intentional restarts and used for JWT/permit issuance so persisted monotonic guards are not bypassed. Private test keys exist only in memory.

## Gates

Expected 51 existing Cloudflare contract tests plus 10 bundled runtime tests (six previous + four new), both disabled dry-run builds and lock checks. All six PR workflows required. New tests have not been executed in this authoring environment; Node 24/workerd dependencies and local repository checkout unavailable. No deployment, actual identity, real location, Android changes or physical acceptance. If a runtime test fails, inspect actual CI logs and fix on the feature branch before merge.

Next: local operator replacement/retirement issuance with owner-reviewed role, key and scope; Android presenter and provisioning design; public source security settings/history/artifact review, temporary credential cleanup and rollback/retention/availability review before hosted synthetic activation. Physical Pixel A can continue independently.
