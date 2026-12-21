# Project status — 2026-12-21

## Phase 11 — Connected identity and gateway session foundation

PR #89 merged at 22146489; six PR/four main workflows green, including paired focus correction. Added Java 17-compatible one-attempt connected identity/gateway coordinator: exact bounded challenge/exchange, in-memory grant, signed initial enrollment or read-only no-pair renewal status, explicit cancellation and stale/expiry/role/grant/request/key denial. No trusted commit receipt inferred, no sharing, credential persistence, real provider or app/network permission. Test-only JVM loopback HTTP interoperability with actual Node lifecycle, independent signed permit verifier, SQLite/gateway, privately inspected restart renewal and replay denial passed. 12 new JVM checks + 10 previous identity checks passed on local compiler module with source/target 17 (Java 21 boot classpath; full Java 17/Android CI pending). Added cross-runtime proof to existing Cloudflare workflow using pinned JDK 17, no new workflow. Android lifecycle/Keystore/transport/presenter integration and private authenticated receipt remain next; Phase 8/10 owner/provider/authority gates open, physical Phase 9 parallel. See [connected identity session](docs/CONNECTED_ANDROID_IDENTITY_SESSION.md). No deployment, billing or real data.

## PR #89 disposable emulator foreground correction

Initial PR #89 head d85a0a3: Cloudflare backend, Android synthetic lab, Firebase and Build passed; paired emulator run 50889174846 / job 157080654327 compiled both APKs and passed seven storage/Keystore phases, then timed out at initial-owner-focus (IdentityProvisioningTrial.kt:203). Exact reason for missing focus remains unobserved. Replace menu-key wake sequence with explicit wake/non-secure keyguard dismissal, home and notification shade collapse on disposable emulator only, bounded interactive/unlocked display check before peer provisioning, clear only the initial Activity task and require resumed/visible/attached/actual window focus. One bounded initial acquisition retry only before any owner UI operation; no retry of proof/commit/cancel/background assertions. Add fixed boolean diagnostics for display, lock and Activity lifecycle, no raw window/view data. Existing non-exported Activity, offline gates, real foreground action gate, same-task cover, all ten phases and security checks unchanged. Local shell/diff and mocked adb ten-phase success/failed-focus/cleanup/non-emulator guard passed; SDK/Kotlin/adb unavailable locally so actual compile and paired emulator rerun pending. No backend, production, deployment or physical test change.

## Independent checkpoint recovery and Phase 10 hosting preparation

PR #88 merged at 175d1e6c, all six PR workflows green (four main jobs queued at review). Added local signed separate-file checkpoint authority, exact compare-and-advance, before/after host authorization checks and quarantine for ambiguous commits/complete registry loss. Tests rehearse actual signed enrollment and retirement, coherent rollback, logical report expiry, authority outage and commit acknowledgement loss. Added fixed fictional two-device quota model and trial saturation/reserve checks; brief five-second motion fits modeled headroom, sustained five-second motion does not. Pinned all workflow external actions to verified upstream commit identities resolved in successful #88 logs; renamed two duplicate preview check names for rulesets, preserving triggers, jobs and test steps. 36 local Node checks (18 new + 18 existing) passed; exact reviewed lock, syntax and workflow structural checks passed; full dependency and bundled workerd CI pending (registry unavailable locally). No actual cloud configuration, deployment, authority service, credentials, billing or location. Independent authority production transport/durability/key custody, exact-match reconciliation, provider metrics/retention, private owner provisioning and owner dashboard security still required. See [recovery and hosting preparation](docs/RECOVERY_AND_HOSTING_PREPARATION.md). Phase 9 remains parallel.

## PR #88 Cloudflare precommit fault regression correction

Initial PR #88 head f436ca09: five PR workflows passed; Cloudflare contract run 50872360839 passed 70/71 tests and stopped before bundled runtime validation. Existing independent enrollment fault test expected the raw injected database exception, now intentionally redacted by SQLiteSnapshot. Correct the test only: require the stable generic failure, prove the precommit fault fired, compare both durable rows against their pre-fault values, disable the simulated fault before fresh transaction reads, confirm the original engine remains closed and verify one successful enrollment/permit consumption on restart with a single fence increment. Local syntax, existing 18 SQLite/guard checks, reviewed lock and independent signed-permit/actual-engine SQLite fault/retry smoke passed (trusted synthetic claim resolver; full JOSE and workerd suites pending CI). No runtime behavior, production security gate, dependency or deployment changed.

## Phase 8 security safeguards / Phase 10 closed hosting validation

PR #87 merged at c1d681b9: six PR and four main checks green; paired emulator passed all ten offline storage/Keystore/provisioning phases. Added SQLite v2 atomic snapshot and scope/sequence/checksum fence, deny-on-stale/missing/legacy/corrupt state and before cached authorization, independently held checkpoint verification, and test-only rollback/second-write fault scenarios. Hosted candidate and direct Durable Object are hard-closed regardless of bindings; only local injected fixture operates. Removed temporary lock artifact fallback and duplicate lock uploads; all seven non-deploy workflows read-only without persisted checkout credentials. Local Node 24: 16 new SQLite tests plus two existing closed-guard tests passed, reviewed lock verified; full locked dependency and bundled workerd tests await CI (registry unavailable locally). Public main reported unprotected, no rulesets; limited filename/artifact-name review completed, full history/artifact and GitHub/provider settings verification pending. Same-database fencing cannot identify a coherent rollback or total loss across cold start; independent authenticated checkpoint storage/reconciliation and private real owner/registry provisioning remain required. No new deployment, paid service, real identity or location. See [security and hosting acceptance](docs/SECURITY_RECOVERY_HOSTING_VALIDATION.md). Phase 9 remains parallel.

## PR #87 paired emulator correction

Initial PR #87 run on 92555af8: Cloudflare, Android synthetic lab, Firebase, Build and test, and Family preview UI passed; Paired family exchange run 50864226497 / job 156993852273 compiled both APKs and passed the four storage and three Keystore phases, then failed at identity-provision-create with an unlocalized IllegalStateException. Failure occurred about 13 seconds after the previous phase; likely the new screen focus timeout, not the SDK XML warning, but the exact failing assertion was not logged. Correct the test's detached second-task transition to a same-task Activity launch/finish, wake the disposable emulator display before the UI phase, wait for spinner/layout and focus, propagate UI assertions to the instrumentation thread and report only fixed checkpoint, exception class and allowlisted source line on failure. No production or fixture authorization changes, all three phases and assertions retained. Local shell syntax, diff checks and simulated wrapper success/failure diagnostics, wakeup, ten phases and airplane cleanup passed. Actual Android rerun pending; do not merge until all six checks pass.

## Phase 8 — Synthetic Android sign-in, provisioning and trusted metadata

PR #86 verified merged at 657db111; all six PR and four post-merge workflows passed, including the existing paired emulator Keystore restart trial. Added a non-exported, offline-only synthetic sign-in Activity in emulatorlab, foreground review/start/response/cancel, one-use attempts and cancellation on pause/focus loss, a distinct fictional Keystore authority key, explicit full owner role/scope/authority/device fingerprint comparison, signed fictional commit receipt and same-key renewal after a force-stop. Metadata is bound to run/role plus independently selected local fixture authority alias, generation one and device fingerprint; bounded canonical validation, AtomicFile readback, no rollback, no silent generation or reset. No stored token/permit/grant or sharing control. Existing paired workflow extends storage trial with three provisioning phases, including actual screen interactions/background transition, wrong pins, stale/wrong callbacks, role/scope/generation substitution, valid-signature wrong-field metadata, partial/corrupted metadata and device/authority key loss, restart and no regeneration. Local shell syntax, diff, XML manifest permission/non-export/backup checks and mocked adb ten-phase success/failure/cleanup passed; SDK/Kotlin/Gradle/adb not available, actual Android compile and instrumentation pending CI. Same-app fixture authority and manual comparison are simulation only, not real owner authentication, production trusted metadata or hosted registry commitment. Documented independent private provisioning and trusted registry acceptance plan; no real subjects, provider calls, new deployment, paid billing, production APK or location. Next security/rollback/retention/outage gates and private configuration review; Phase 9 Pixel A remains parallel. See [synthetic sign-in and provisioning](docs/ANDROID_SIGN_IN_PROVISIONING.md).

## Phase 8 — Synthetic Android Keystore adapter

PR #85 verified merged at 5b37a050; all six PR and four post-merge workflows passed. Added a lab-only Android Keystore P-256 signing adapter, explicit fresh role/run-scoped creation, pinned reopen, validated signing-only key profile and fail-closed missing/substituted-key behavior; no export, silent reset or recovery. Three new offline instrumentation phases integrate the #85 proof helper with fictional enrollment and renewal, test denial, verify continuity across forced stops, delete only the disposable test alias, then verify continued absence. Existing paired emulator workflow runs these phases using the same offline storage-restart script; all six PR workflows retained. Local shell syntax, diff checks and mocked adb wrapper success/failure/cleanup passed; Android SDK/Kotlin/Gradle/adb unavailable locally, so actual compilation and Keystore execution pending CI. No production app, real identity, Google call, GPS, deployment or physical hardware evidence. Next synthetic foreground presenter/coordinator and trusted private provisioning review, security/rollback/recovery gates. Pixel A diagnostics/Stop acceptance remains independent. See [Android identity](docs/ANDROID_IDENTITY_PRESENTATION.md#synthetic-android-keystore-adapter).

## Phase 8 — Android identity presentation contract

PRs #84 (Firebase Tools 16.0.1, 79546661) and #83 (operator approvals, caa103db) verified merged, each six PR/four main workflows green. #83's Maven Central HTTP 429 Family preview UI failure passed rerun. Added platform-neutral Java 17-compatible client contract for initial enrollment and same-key renewal, canonical P-256 key/request/challenge, signed pinned initial permit preflight, one-use elapsed-time gate and cancellation, and exact existing Node proof fields. Ten new JVM checks passed using Java 21 compiler module with source/target 17 (Java 17 boot classpath, Kotlin/Gradle/Android unavailable). Disposable Java-to-Node actual lifecycle/gateway smoke passed enrollment, renewal, replay denial, old grant invalidation and sharing off with fictional resolver. No provider SDK, UI, transport, real profile, location or deployment. Six PR workflows pending. Next synthetic Android presenter and Keystore adapter, independent trusted pin/metadata review, private final Android audience/presenter design (web-only existing scope cannot silently change), then recovery/hosting gates. See [Android identity](docs/ANDROID_IDENTITY_PRESENTATION.md).

## Phase 8 — Scoped local operator approvals

PR #82 verified merged at 0b21bd2f; all six PR and four main workflows passed. Pixel A export/Stop acceptance remains open. Added fresh explicitly scoped operator profiles for replacement-only or replacement-plus-retirement, signed pins, independent role/action/scope/current generation/key review, scoped initial issuance, existing verifier-compatible short-lived permits and local CLI commands. No repin, auto-recovery or deployment. Node 24.24.0: 24 focused tests passed, including four new operator tests and actual lifecycle/gateway replay and restart checks. Fictional Linux PTY smoke passed local check/init/three issuance actions, private files, hidden passphrase, overwrite, wrong generation/key and CI/repository denial. Local direct GitHub clone unavailable (certificate chain error); tested exact fetched source files, full JOSE/workerd and Android suites subsequently passed all six #83 PR and four main checks. Windows and real provisioning untested. No live registry initialization or real inputs. Next: Android identity presenter and provisioning design, private trusted registry metadata review/delivery, then rollback/retention/outage and hosted security gates. See [operator approval](docs/OPERATOR_APPROVAL.md).

## Pixel Trial diagnostics

PR #81 merged at 7aa59974 with six PR and four main workflows green. Added manual Downloads snapshots during active Pixel Trial runs. Static field and screenshot guard checks passed; all six #82 PR and four main push checks subsequently passed. Verify waiting and active snapshots, repeated saves and Stop on Pixel A in parallel with operator tooling. No physical acceptance or deployment.

## Phase 8 — Device runtime integration

PR #80 verified merged at af663842; all six PR and four main push workflows passed. Added separate retirement-enabled bundled runtime fixture using real local workerd and SQLite with generated fictional keys. Four new tests cover replacement/retirement encrypted state, restart, expiry and injected SQLite UPDATE failure; not executed locally. Expected 51 contract + 10 runtime tests, all six PR checks required. No deployment, actual identity, Android changes or physical results. Roadmap now uses sequential Phases 1–14; historical labels preserved. Next operator tooling, Android provisioning and security gates. See [runtime integration](docs/DEVICE_RUNTIME_INTEGRATION.md).

## Emergency retirement (8C.11D.2C.2D.2E)

PR #79 verified merged at e9a835b; all six PR and four main push checks passed. User explicitly accepted public source/fictional CI while retaining private operation. Added opt-in distinct retirement scope, short-lived signed denial-only permit, terminal durable tombstone and atomic pair/session invalidation; retired role cannot obtain grants, renew, enroll, replace or pair. Eight new synthetic contract tests authored; not executed on branch locally (Node 22 and local GitHub DNS unavailable); all six CI checks required. No deployment, actual identity inputs, Android changes or physical acceptance. Next: bundled workerd/SQLite replacement and retirement, then operator/provisioning design. Public-source security settings/history/artifact audit and temporary credential cleanup remain unverified. See [emergency retirement](docs/EMERGENCY_RETIREMENT.md).

## Local replacement safeguards and CI deduplication (8C.11D.2C.2D.2D)

PR #78 merged at a018307; all six PR workflows passed. Added explicitly opt-in local replacement contract requiring current-device signature, independent admin permit, verified identity and new key proof. Atomic registry rotation revokes pair, sessions, tickets and reports; persistent generation and approval fences, lost-device recovery still denied. Exact new verifier passed isolated Node 22.16.0 smoke (valid proof, seven denial cases, distinct scope); four existing operator tests passed. Six new fictional lifecycle/engine tests authored but not yet executed (expected 43 contract + 6 bundled); CI required. Existing bundled fixture remains initial-only. Restrict four duplicate push workflows to main, retain all six PR checks, manual triggers and Firebase schedule. No operator/Android replacement flow, hosted activation, billing or real location. See [replacement safeguards](docs/DEVICE_REPLACEMENT.md).

## Independent enrollment bundled runtime (8C.11D.2C.2D.2C)

PR #77 merged at f57c5eb; all six automatic workflows passed. User away from private subject files, read-only check deferred; no real inputs required. Added trusted constructor-only independent verifier injection to local hosted fixture, actual fictional operator permits, three bundled tests for enrollment/renewal and bidirectional ciphertext, expiry before execution, restart fences and denied replacement. Hosted configuration and deployment guard unchanged; no real account enrollment or provider action. Expected 37 contract + 6 bundled tests; full CI required, new runtime tests not run locally (Node 22.16.0 available; npm registry DNS EAI_AGAIN, locked Miniflare/JOSE unavailable). See [independent runtime](docs/INDEPENDENT_RUNTIME.md).

## Secure operator issuance (8C.11D.2C.2D.2B)

PR #76 merged at 806a5c8; six automatic workflows passed. User reports physical Pixel A testing underway; no results accepted yet. Added local-only operator approval tooling with distinct private subject/audience checks, passphrase-encrypted P-256 administrator profile, signed identity-scope pin, independent fingerprint/role review and exact expiring initial-enrollment permit generation. No real keys created, hosted runtime wiring, deployment or billing. Local Node 22.16.0: four new offline contract tests passed, with exact committed core/test/verifier/scope blob hashes verified. Exact CLI blob passed a fictional Linux pseudo-terminal smoke (distinct accounts, masked passphrase, private file creation, issuance, no overwrite, repository path denial). Initial CLI check rejected the CI=true environment as intended; reran only disposable fictional smoke outside that environment. Full Node 24 suite, Windows terminal/ACL behavior and all six CI workflows remain unverified for this change (expected 37 contracts + 3 bundled runtime tests). Do not initialize actual profile before Android presenter/request design is reviewed. Replacement/recovery remains denied. See [operator approval](docs/OPERATOR_APPROVAL.md).

## Single-Pixel-first physical testing (8A)

PR #75 merged at 65ab2a5; all six required workflows passed on fdcccef. User confirmed one physical Pixel is available and approved one-device-first testing for independent behavior. The verified isolated Pixel Trial artifact from successful Build and test run 50193527622, artifact 17179384612, package family.tracker.app.pixeltrial, versionCode 5, no INTERNET or background location permission; APK SHA-256 from packaging log: 1f2b4dcb9c9c73a8a2ccaaad67b80305dea9336aae6c597fb03bd82d006fbca8. Artifact expires 2026-12-31 ET. This is not a connected APK. User can begin A immediately using this build and the [field check](docs/PIXEL_FIELD_CHECK.md).

A can satisfy initial independent local consent/Stop/permissions, screen-off motion/cadence, lifecycle, settings and A-specific battery/performance checks. B only repeats essential installation/consent/Stop/own-key compatibility checks before joining and hardware-specific issues or measurement claims. Mutual two-phone consent, key verification, actual bidirectional delivery/latency, peer map and cross-device revocation/reconnect remain two-physical-device gates. Existing two-emulator CI unchanged. No physical tracking test has been executed or reported yet; do not infer B behavior from A. No changes to code, permissions, cloud config, deployment or real-location transmission. This documentation-only update runs no new local automated tests; require CI before merge. Independent approval issuance, replacement/recovery and local bundled integration remain separate development work.

## Independent initial enrollment contract (8C.11D.2C.2D.2)

PR #74 merged at 10ec4c7; all six automatic workflows passed. User reported both private Google identity probes signature/issuer/audience/nonce PASS; both authTimePresent=false and freshAuthentication=false. User approved independent enrollment design. Distinct subject/same audience comparison not explicitly reported; confirm before provisioning. No real subjects or tokens collected here.

Added opt-in, constructor-only independent enrollment contract: signed P-256 administrator permit for exact role, device SPKI fingerprint, initial enrollment/generation zero, pinned Google identity mapping and admin public key; 120s maximum lifetime. Login proof binds token and permit. Lifecycle and engine independently verify permit, without fabricating auth_time. Enrollment and permit ID consumption committed in one durable snapshot; matching pinned scope required on reopen. Independent mode denies fresh-token-only enrollment and all replacement/recovery (including fresh Google auth); existing legacy mode unchanged. Renewal still requires enrolled key proof. No deployed admin channel, private signing key, environment bindings, new HTTP route or activation. See [independent enrollment](docs/INDEPENDENT_ENROLLMENT.md).

Verification: Node 24.24.0, committed lock via npm ci --ignore-scripts, 33/33 local Cloudflare contract tests (seven new), both Wrangler dry-run bundles, 3/3 existing bundled hosted runtime checks, disabled preflight PASS. Initial local run lacked a fetched test client file; reran successfully after retrieving exact main file. Six automatic CI workflows still required (offline Node 72, Firebase 95 expected, not run here). Independent mode tested in Node with real local Google-shaped signature verification and SQLite transaction shim, not in deployed workerd. No billing, real location, live account credentials, signing setup, or provider calls.

Next: review independent permit issuance/provisioning, protected admin key, device-owner fingerprint comparison and replacement/retirement/recovery threat model; wire and exercise independent mode in private bundled fixture only, then review separately gated hosted activation and emergency shutdown. Confirm distinct accounts, preview/version routes disabled, temporary deploy token revoked and GitHub deployment secret/approval removed. Provider retention/recovery unresolved; synthetic only.

## Google identity feasibility (8C.11D.2C.2D.1)

Verified closed deployment run 50173972554 on c661008f: 25 Cloudflare tests passed, both guards passed, uploaded version 55cc340c-45a7-4f67-a6a4-fa010cdba062, activation=0 and no targets. PRs #72/#73 merged, lock committed and six checks passed. User confirmed most dashboard checks; preview/version URL status and token revocation unconfirmed. Google security bundle auth_time requires verified published app; Google does not support forced account reauth. Added local-only OIDC probe, four tests and proposed independently authorized device enrollment design; no changes to existing auth_time policy. Expected 29 Cloudflare tests; new CI and live OAuth pending. See [Google identity feasibility](docs/GOOGLE_IDENTITY_FEASIBILITY.md). No new deploy, billing, real location or public routes.

## Reviewed lock and closed deployment preparation (8C.11D.2C.2B)

PR #71 merged at b39acf8; all six workflows passed on e6e6679. Cloudflare run 50159944225 passed 20 existing plus three bundled runtime tests, both local bundles and disabled preflight. Retrieved artifact 17166367154, verified ZIP digest and exact lock SHA-256 371d1b174382f099dfc8fa2cedeb650a78a2337cc321daa693b072611ece3298; reviewed registry URLs, integrity fields, direct pins and install-script metadata. CI now uses this exact lock (temporary cross-run artifact retrieval if absent), no fresh resolution. Commit extracted lock to cloudflare/package-lock.json before merge; direct local-file upload through connector unavailable. Artifact expires Dec 24.

Added closed-only manual deployment workflow with original repository/main/event restriction, exact SHA approval, committed lock verification, Free-plan attestation, exact disabled configuration, tests and local builds before token exposure. No public routes, activation or actual provider calls. Local Node guard smoke passed on matching blobs a3a5670/a0e909e1; two new tests, expected Cloudflare 25, offline 72, emulator 95. Full CI pending. GitHub environment controls and actual provider plan/account require user verification; no paid plan approval. Do not dispatch or configure token/approval until separate authorization. See [closed deployment readiness](docs/CLOSED_DEPLOYMENT_READINESS.md). Google identity, trial activation, provider retention/quota/recovery and connected APK remain outstanding. No real GPS, billing or deployment.

## PR #71 runtime correction

PR #71 CI correction: run 50159006588 / job 154676533438 passed all 20 prior Cloudflare tests, disabled preflight and both Wrangler dry-run builds. Two new workerd tests failed at inviter self-accept (expected 403, actual 503). The hosted Worker allowed a DENIED exception to escape blockConcurrencyWhile; Cloudflare documents that a rejecting callback resets the Durable Object. Catch expected denials inside the callback and return 403; unexpected faults still fail closed with 503. Pairing tests now require denied proof consumption, preservation of another device's outstanding proof and credentials, and unchanged pair/consent. Corrected CI pending; no deployment.

## Hosted synthetic runtime readiness (8C.11D.2C.2A)

PR #70 merged at c09a209; five automatic workflows passed on 333b0cc, Paired family exchange still in progress at verification. User confirmed familytracker.workers.dev. Cloudflare Free, $0-only and manual deployment remain required; no deployment authorization.

Pinned Wrangler 4.175.0; explicit local dry-run bundling of disabled hosted candidate and separate test-only fixture, with observability and public routes disabled. Added three bundled workerd tests covering disabled candidate, two-account Google-shaped identity and encrypted exchange/Stop/expiry, and restart denial of old credentials and consent. Retirement reserve now requires valid renewable grant. Existing automatic and optional manual CI resolve a reviewable lockfile if absent, use npm ci, build locally, test and preserve the lock artifact. See [hosted runtime readiness](docs/HOSTED_RUNTIME_READINESS.md).

Verification: Node 22.16.0/npm 10.9.2 available locally, registry DNS EAI_AGAIN; actual dependency install, bundle, full tests and lock artifact not executed locally. Expected Cloudflare 23, offline Node 72, Firebase emulator 95. Require six automatic workflows green and review/commit resolved dependency lock before any deployment. No actual provider calls, Google accounts, real coordinates, Android changes, signing or billing.

Next 8C.11D.2C.2B: review committed lock/runtime evidence; protected manual deployment configuration and verified Google client/fresh-auth setup, approved private subject mapping and provider limits/retention; separately authorize hosted fictional-only testing. Proposed endpoint family-tracker-synthetic-trial.familytracker.workers.dev is not active. Actual deployment and real data remain prohibited absent explicit approval.

## Google verifier and hosted synthetic preflight (8C.11D.2C.1)

PR #69 merged at cc6bd1e; all six workflows passed on e85e713. Added separate JOSE Google identity verifier with fixed JWKS URL, RS256, nonce, strict audience/presenter and two stable subjects; shared device grant lifecycle now fences asynchronous verification completion and retains fresh auth_time requirements. Hosted synthetic candidate has no mock fallback, requires explicit expiring access gate, persists immutable identity scope and request counters (5000 normal/day, 500 retirement/day, 12 login/min), and preserves encrypted fictional-only relay, signed requests and expiry alarms. Disabled non-default Wrangler example and manual credential-free preflight, no deployment command. See [hosted synthetic preflight](docs/HOSTED_SYNTHETIC_PREFLIGHT.md).

Verification: local isolated admission/budget smoke passed on Node 22.16.0 SQLite shim (exact committed guard ac533207). npm registry DNS unavailable; JOSE/Miniflare/full suite not run locally. Seven new tests, expected 20 Cloudflare, 72 offline Node, 95 Firebase emulator. Require six green automatic workflows; optional manual preflight is not a seventh automatic check. No actual Google tokens or provider calls, Android changes or real data.

Limits: hosted candidate not yet bundled/tested in workerd; no real OAuth/JWKS or fresh reauth evidence, transitive lockfile, provider abuse/quota measurements, eviction/revocation recovery or retention-policy approval. Internal caps do not cap provider usage and Stop reserve is finite. Free plan only, no deployment/billing, no real GPS or private signing. Next: 8C.11D.2C.2 readiness and separately authorized hosted synthetic trial, then connected APK gates. No public endpoint before explicit user approval.

## Local identity and device credential lifecycle (8C.11D.2B)

PR #68 merged at d6b4520; all six workflows passed on 16c2d80. Added local mock-OIDC mode with runtime-generated public JWKs, signature/issuer/audience/subject/nonce/time validation, two fictional subject allowlist, one-use login proof, short-lived opaque hashed credentials scoped to device key, generation and operation, renewal and fresh authentication for enrollment/replacement. Shared engine validates scoped claims at challenge and execute; previous static lab mode remains separate. No mock-mode fallback on configuration mismatch. See [local identity lifecycle](docs/LOCAL_IDENTITY_LIFECYCLE.md).

Verification: exact identity module blob 8297df6 passed isolated Node 22.16.0 smoke with minimal audience/current-device shim; not full engine or workerd. Six new Cloudflare tests, expected 13 Cloudflare, 72 offline Node and 95 Firebase emulator; all six CI workflows required. Full suite and Miniflare not executed locally; transitive lockfile pending.

Limits: mock issuer only; real Google OAuth/JWKS verification, supported fresh reauth, private two-subject setup, public abuse/quota controls, eviction/revocation recovery, encrypted Android recovery and physical tests outstanding. No deployment configuration, live account credentials, Android permission changes, paid billing, real GPS or signing. Next: 8C.11D.2C preparation and production identity safety gates; hosted synthetic trial only after explicit approval.

## Local Cloudflare backend (8C.11D.2A)

PR #67 merged at d9b1e10; all five existing workflows passed on bdb0d0c. User confirmed Cloudflare Workers Free, SQLite Durable Objects, $0 only, Google authentication preference, manually triggered GitHub Actions deployment; Account ID located and subdomain not configured. Local development only: no deployment, billing or real-location authorization.

Extracted shared signed gateway engine with compatible filesystem wrapper; implemented local Worker with encrypted-only fictional operations, disposable two-account credential bindings, bounded JSON HTTP boundary, single SQLite Durable Object, atomic bounded snapshot row and alarm-based expiration. Existing session/replay and revocation controls retained; restart deliberately invalidates prior pairing/consent and outstanding challenges. Seven new local Miniflare integration checks and sixth workflow Cloudflare local backend; no cloud credentials or deployment command. See [local backend architecture and setup](docs/CLOUDFLARE_LOCAL_BACKEND.md).

Verification: local SQLite adapter smoke passed on Node 22.16.0 using DatabaseSync shim, exact committed adapter blob b61d2b3; not full workerd verification. Registry DNS unavailable locally; Miniflare installation and runtime suite await CI. Direct dependency pinned; transitive lockfile pending. Existing expected offline 72 and Firebase emulator 95 unchanged; require six green workflows.

Limits: no production identity, token renewal, eviction-continuity recovery, deployed storage, public abuse controls, measured provider quota or physical device testing. SQLite point-in-time recovery can retain previous contents for 30 days; logical expiry is not proof of 24h physical erasure. Resolve provider privacy policy before real data. No new Android permissions, signing, real GPS, cloud provisioning or paid activation. Next 8C.11D.2B: locally tested Google identity and credential lifecycle; 8C.11D.2C controlled hosted synthetic trial only after explicit approval; 8C.11D.3 connected APK after security gates.

## Hosting, retention and offline APK readiness (8C.11D.1)

PR #66 merged at 054f18a; all five workflows passed on 94b70f5. Paired run 50137277047 verified both encrypted map exchange markers. This increment completes additional 8C.11C.2 interoperability evidence by adding a shared Node/Android fictional known-answer vector based on public RFC 7748 test keys and rejection of old transcript after key loss. Added trusted host expiry sweep (30s interval in disposable bridge) preserving session/sequence fences, traffic model, aggregate encrypted-path counters and offline APK certificate/version/manifest verification in Build and test.

Verification: local isolated retention and traffic model checks passed on Node 22.16.0; both files matched committed blob hashes. Node computed the fixed wire vector locally. Five added offline checks, expected 72 offline and 95 Firebase emulator; full integrated suite, Android vector/compile and real APK verification await CI. No physical device execution. See [hosting, retention and APK readiness](docs/HOSTING_RETENTION_APK_READINESS.md).

Measured prior scripted recovery: 139 HTTP requests, 25,862 request body bytes, 45,663 response body bytes, 68 successful executions, 14ms maximum handler duration. New model shows 37,248 daily requests for hypothetical two full-day publishers with two hours of map viewing each vs 227,328 with continuous polling. Official provider pricing reviewed; Cloudflare evaluation proposed, Fly and Cloud Run alternatives, no selection or provisioning. Offline release signing/verification plan only, not a connected APK or generated production signing key.

Limits: local snapshot removal is not physical/provider deletion assurance; cloud identity/storage/TLS/cleanup, reviewed encryption persistence and encrypted path force-stop, actual network testing, connected release variant, signing/update and both physical Pixel acceptance remain outstanding. No real GPS, new permissions, deployment, billing, rule changes or production signing. Next 8C.11D.2: provider review, production adapter development against test infrastructure, encrypted recovery gates and offline physical tests.

## Android encrypted synthetic sharing (8C.11C.2)

PR #65 merged at 9fb0164; all five workflows passed on corrected head 99567e8. Upgraded the interactive emulator mode to encrypted-only pair creation and acceptance, separate ephemeral X25519 keys, independent full-fingerprint entry and signed confirmation on both endpoints, directional HKDF-SHA256 and AES-GCM ciphertext envelopes. The AtomicFile queue holds only the exact encrypted report and public scope before dispatch. Decryption authenticates the payload before the replay fence and map checkpoint advance. Stop discards queued ciphertext and retires the remote session; a reopened process cannot restore encryption consent and requires a fresh verified pair. Older scripted plaintext fictional tests remain isolated.

Verification: new on-device checks cover incorrect fingerprint, tag tamper, replay, reflection, ciphertext journal reopen and mismatched receipt; paired UI test compares independently calculated fingerprints across endpoints, checks decrypted maps and ciphertext-only server snapshot, and retains Stop/unpair. All five CI workflows required, including encrypted_gateway=PASS opaque current reports and encrypted_gateway=PASS both Android emulators. No local Android compile or instrumentation. Expected offline Node 67 and Firebase emulator 95 unchanged. See [Android encrypted sharing](docs/ANDROID_ENCRYPTED_SHARING.md).

Limits: ephemeral payload keys (no persistent recovery), independent human verification still requires actual comparison, no real-data protocol review, cross-language payload vectors, encrypted-path force-stop/radio-outage tests, hardware-backed encryption key storage, production identity, hosting, retention, signing or physical acceptance. No real GPS, new permissions, deployment or billing. Next: 8C.11D readiness work, with outstanding security and physical gates tracked; no approval to activate real sharing.

## Encrypted synthetic sharing proof (8C.11C)

PR #64 merged at f85618c; all five workflows passed on 372f8d8. Added host-side client-only X25519 key agreement, transcript verification, HKDF-SHA256 directional keys and AES-256-GCM fictional payload protection. The signed gateway supports an explicit immutable encrypted pair mode, signed public key offers/confirmations, opaque encrypted current reports and exact retry semantics. Both peers must confirm the same transcript before Start; plaintext publication is denied for encrypted pairs. Seven added offline tests cover ciphertext-only stored report fields, bidirectional exchange, altered envelopes and scope, replay, key substitution, lifecycle and device replacement.

Verification: new committed tests not run locally; expected 67 offline Node and 95 Firebase emulator checks; all five CI workflows required. See [encrypted synthetic sharing proof](docs/ENCRYPTED_SYNTHETIC_SHARING.md).

CI correction: both Firebase security jobs on b410f82 failed to load connected-local.test.mjs with ERR_MODULE_NOT_FOUND. Corrected the client import to ../gateway/encrypted-protocol.mjs. The 46 previously loaded tests passed; the 21 connected tests were not executed. Corrected CI pending; no local execution of the committed suite.

Limits: host-side proof, not independently reviewed production protocol. Android interactive lab still uses plaintext fictional samples; no real GPS, real credentials, new permissions, production services or billing. Independent peer-key confirmation UX, encrypted Android queue/map integration, persistent secure keys and replay fences, rotation/recovery and encrypted emulator acceptance remain open. Next: implement those encrypted Android gates before hosting/retention/private APK preparation and physical acceptance.

## Interactive connected synthetic mode (8C.11B)

PR #63 merged at 1e5857e; all five workflows passed on corrected head ec9cc59. Added a non-exported, emulator-only interactive gateway screen reachable from the Synthetic Lab. Disposable credential entry, AndroidKeyStore enrollment/reconnect, invitation/acceptance, independent Start/Stop, motion cadence, foreground signed exchange, map freshness, pending Stop reconciliation and confirmed online unpair are wired to the local gateway. The worker reuses the existing outbox, replay checkpoint, scheduling and map components. A paired UI smoke script drives both screens with a fresh disposable loopback bridge.

Verification: new Android compilation and instrumentation not executed locally (no Android SDK/Gradle toolchain). All five CI workflows required, including interactive_gateway=PASS both Android emulators. Offline Node and Firebase emulator counts remain 60 and 95 expected. See [interactive setup and acceptance](docs/INTERACTIVE_SYNTHETIC_GATEWAY.md).

Limits: synthetic emulator only, no real credentials or location data. Foreground polling, separate retirement/outbox files, ambiguous Start recovery, both-role interruptions, durable independent offline unpair, production identity recovery and encryption remain open. Unconfirmed Stop never enables sharing again. No existing app permissions, production storage, rules, hosting, deployment, billing or signing changes. Next: 8C.11C encryption proof and peer-key verification, then hosting, retention, private APK preparation and physical acceptance.

## Android recovery and private alpha readiness (8C.11A)

PR #62 merged at 774c04c; all five workflows passed on 3425632. Extended the paired signed-gateway exercise to use non-exportable AndroidKeyStore P-256 keys and an AtomicFile retirement scope saved before Start. The harness queues a third report on Alice, injects service-side transport failure, confirms offline local Stop and queue discard, force-stops the live process, restores transport, and reopens with the same enrolled key. Recovery must confirm unchanged remote sequence, send Stop before any capture/publication, clear the durable retirement state and verify Bob loses the peer marker. Added aggregate gateway request/JSON byte/handler counters and a [private alpha readiness gate register](docs/PRIVATE_ALPHA_READINESS.md).

Verification: previous PR green; new Android exercise and gateway metrics await CI. No local build or instrumentation execution. Offline Node and emulator test counts remain 60 and 95 expected. The existing paired workflow must show gateway_offline=PASS durable Stop before force-stop, gateway_metrics, and connected_gateway=PASS both Android emulators.

CI correction: all three failed Android jobs on 41a41f8 reported the same unresolved AtomicFile.exists() reference in GatewayRecoveryJournal.kt:22. Commit 756eae3 uses public readFully() and accepts missing state only when the base, backup and pending files are all confirmed absent. Unreadable or incomplete state still fails closed. Corrected Android CI remains pending; no local build.

Limits: one role order, deterministic 503 before gateway execution, force-stop after committed local Stop, not real radio loss or production automatic recovery. Separate retirement and outbox files need crash-window and general reconciliation tests. No user-facing connected mode, production auth/storage, reviewed encryption, hosting choice, signing, or physical results yet. No real GPS, permissions, production rules, provider, deployment or billing changes. Next: generalize the Android synthetic coordinator and implement encryption/key verification tests; complete readiness and physical gates before requesting real-data approval.

## Integrated synthetic sharing (8C.9–8C.10)

PR #61 (Trusted device gateway) merged at dddac84; all five workflows passed on ee4db54. Added a durable single-writer snapshot, signed two-person pairing and independent consent lifecycle, scoped capture tickets and exact report retries, peer reads, terminal Stop/unpair and replacement invalidation. The host phone coordinator connects adaptive fictional inputs to durable publication/revocation and a map projection; it persists replay fences and reconciles revocation before pending publication. Restart restores device fences but never consent or an active/pending pair. Added 14 integrated Node checks.

The new isolated Android instrumentation path signs gateway operations using Java P-256, uses SyntheticOutbox and LabMap, and renders through PairedFamilyMap in a non-exported test activity. Paired family exchange now runs the two-emulator gateway exercise, separate from the UID-only Firebase lab. The host bridge uses disposable synthetic credentials and host loopback only. See [integrated synthetic sharing](docs/INTEGRATED_SYNTHETIC_SHARING.md).

Verification: no local execution or Android compile for these new changes. Expected offline Node count 60, Firebase emulator count unchanged at 95, and new paired smoke marker connected_gateway=PASS both Android emulators. All five workflows must pass on this PR. No real location, cloud, provider, billing, existing permissions, Firebase rules or offline app changes.

Limits: local single-writer file persistence, no durable production identity or Android Keystore; Android smoke uses scripted consent, not real radio interruption, force-stop/reconnect recovery or a user-facing connected mode. New-path Android durability and physical reliability/latency remain open. Next: close those integration gates, then 8C.11 privacy/encryption, hosting/cost, signing and deployment readiness; no real sharing before explicit approval.

## Trusted device gateway (8C.8)

PR #60 (Connected alpha architecture) merged at 7a28bf3; all five workflows passed on dcdd53a. Implemented the [local synthetic trusted device gateway](docs/TRUSTED_DEVICE_GATEWAY.md): P-256 proof of possession, exact request/credential/audience binding, single-use expiring challenges, verified credential checks at execution, bounded challenge storage, and atomic in-memory device replacement. Protected own-account non-location read/write probes require the current enrolled key. Old keys, stale generations and pending old challenges are rejected after replacement. No direct storage interface is exposed. One new emulator test verifies default denial of direct reads/writes on proposed connected storage paths, including a second same-account sign-in.

Verification: all 16 new standalone gateway tests passed locally on Node 22.16.0, with both tested files verified against the committed Git blob hashes. Full offline suite (expected 46), emulator suite (expected 95) and Android workflows await CI on this PR. No runtime, Android permissions, existing Firebase rules, cadence, real accounts, provider, billing, or production changes.

Limits: the gateway is in-process and in-memory, uses a trusted synthetic credential verifier in tests, and has no HTTP endpoint, persistence, Android Keystore integration or peer authorization yet. Restart loses registry state; it is not production-safe. Real enrollment/recovery, device-bound credentials, secure storage, encryption and physical Pixel gates remain open. Next: 8C.9, trusted pairing/session lifecycle and durable publication/revocation behind this boundary.

## Connected alpha architecture (8C.7)

PR #59 (Replace phone evidence) merged at a8c20c1; all five workflows passed on 67fe95f. The six initial security transition evidence increments are merged, not production accepted. The [connected-alpha blueprint](docs/CONNECTED_ALPHA_ARCHITECTURE.md) defines the current-only two-phone product, proposed trusted gateway and device-bound authorization, integration boundaries, logical operation contract, durable revocation-first recovery, freshness, proposed end-to-end encryption and retention, cost review, and acceptance gates for 8C.8–8C.11.

This is documentation only. No runtime, rules, permissions, cadence, provider selection, deployment, real accounts, billing or real-data changes. No new automated checks; all five existing workflows must pass on this PR. No local test execution. Proposed product defaults and hosting/privacy/recovery decisions require review; merging documentation is not consent to deploy. Device-specific backend enforcement, durable integration, physical Pixel checks and privacy acceptance are still open. Next: implement a local-only synthetic trusted gateway/device registry with wrong-key, replay, replacement and bypass denial tests.

## Replace phone evidence and design (8C)

PR #58 (Stop or unpair evidence) merged at 261a9c5; all five workflows passed on fadabb1. Added two Firebase tests: an intentional account-only baseline showing that a second sign-in and old sign-in with the same UID are indistinguishable to existing rules, and denial of invitation/publisher inheritance by a different account. Added a standalone offline device-generation/consent policy and four deterministic checks. Documented a proposed trusted device-identity design and the remaining production acceptance blocker.

Verification: six new checks await CI; no local test execution for this change. The policy is not integrated into Android or the backend. No existing runtime, rules, permissions, cadence, provider, billing or production changes. Device-bound credentials and trusted enforcement for all read/write paths, backup/recovery, real GPS Stop and physical Pixel trials remain open. Next: after CI, review backend and device-security decisions and plan the connected alpha; do not enable real data or deploy before explicit approval.

## Stop or unpair evidence (8C)

PR #57 (Lose connectivity evidence) merged at 49ff0594; all five workflows passed on 5225ffb. Added two Kotlin journal checks for concurrent enqueue/acknowledgment/Stop and stale acknowledgments across replacement sessions, and three Firebase emulator tests for a challenge response racing revocation, atomic cross-path rollback, and both directions of unpairing across map, receipt and proof paths. Documented existing offline and restart evidence, along with production gaps.

Verification: five new checks are awaiting CI; no local execution was performed. No runtime, rules, permissions, cadence, production or billing changes. Automatic revocation-first reconnect across both paths and physical local GPS Stop remain unverified; pending receipt revocation still requires explicit retry. Physical Pixel results are pending. Next: Replace phone evidence and device-identity design after CI.

## Lose connectivity evidence (8C)

PR #56 (Publish evidence) merged at 843e2fb; all five workflows passed on 3c02b72. Added four deterministic map checks for delayed first delivery, unseen expired reports, cache/pending recovery and monotonic deadlines, one consent-gate interruption check, and one Firebase rule test for expired report replay and explicit recovery. Mapped existing network-interruption and restart evidence to the connectivity requirements. No runtime, rules, cadence, permissions, provider or billing changes.

Verification: the six new checks have not been executed locally; CI must pass. The new tests do not simulate real radio interruption or measure disconnect detection latency. The legacy map and durable receipt path remain separate, and physical Pixel results are pending. Next: Stop or unpair evidence after CI.

## Publish transition evidence (8C)

PR #55 (Start evidence) merged at 33c3e81. Added five synthetic emulator tests covering competing map writes from the same version, sequence gaps and stale writes across pause/re-enable, atomic rollback of receipt/challenge batches, old receipt sequences with fresh versions, and stale answers across replacement pairings and sessions. The plan maps Publish requirements to new and existing evidence, including the offline journal and Android process-stop exercises.

Verification: new tests are awaiting GitHub Actions; no local Firebase or Android execution was performed for this change. The previously merged Start PR had all five workflows pass. No rules, permissions, Android runtime, cadence, provider or billing changes. The legacy map and receipt outbox remain separate; the production publisher must integrate durable state, capture age and explicit session generations. Pixel field results remain pending. Next: review CI and proceed to Lose connectivity evidence once green.

## Start transition evidence (8C)

PR #54 (Pair evidence) merged at 4012b72. The Start row of the private backend plan now has emulator evidence for each requirement. Five new rules tests cover:

- Neither member can enable or read before acceptance.
- One publisher's opt-in neither exposes nor enables the other.
- A peer cannot pause, re-enable or advance the publisher's session.
- Re-pairing starts off, with sequence 1, and cannot reuse the revoked session.
- Two pairings of one account stay independent.

Local runs on the demo project passed 83 of 83 emulator tests twice, plus 30 offline Firebase checks. CI runs on the PR. No rules, permissions, Android or cadence changes. The pairing ID acts as the generation. The Android stop control is covered by Paired family exchange, not these rules tests. Pixel results have not been supplied; 8A remains pending.

## Pair transition evidence (8C)

The private backend plan's Pair row now has emulator evidence for each requirement. Six new rules tests cover replayed acceptance, replayed creation of an active or revoked invitation, takeover of an invitation ID by a stranger, parallel acceptances, parallel third-party claims and revocation racing acceptance. Local runs on the demo project passed 78 of 78 emulator tests across the three suites on repeated runs, plus 30 offline Firebase checks. Firebase emulator security CI runs on the PR.

Finding: under contention the emulator can return 409 ABORTED instead of 403 for a losing concurrent write. Neither has an effect, so the tests check final server state. No rules, permissions, Android or cadence changes. Open for review: the 24-hour invitation lifetime and whether an owner may hold several pairings. Pixel results have not been supplied; 8A remains pending on both phones.

## README roadmap

The README now covers all ten roadmap phases with gates, current state and links, replacing the Phase 4.1–5.3 sections. No phase is marked accepted. Documentation only; no code, rules or workflow changes.

## Paired process interruption

Paired family exchange now forcibly stops each emulator app process while the pair is live, in both role orders, with Location off and generated fictional accounts on the demo backend. Run [49878364618](https://github.com/Metachump/Location-Tracker/actions/runs/49878364618) passed on c539e84 (`paired_restart=PASS`), with the existing `paired_map` exchange and all four offline storage phases passing after `am force-stop` with airplane mode on. The other four workflows also passed on that head.

What the run showed, from read-only emulator checks and the on-screen lab state:

- Neither restarted app published automatically. Local sharing stayed off with zero reports until a fresh enable action and server acknowledgment.
- A restarted viewer kept the previously displayed sequence hidden while the server still allowed reading it, then showed a newer confirmed sequence (r1 seq 16, r2 seq 12). A repeated newer report cannot extend its deadline (new core check).
- A publisher stopped mid-exchange left an unexpired enabled lease. The restarted app must pause on the server before re-enabling, because the rules reject an enable while the record is enabled and fresh. The earlier approval did not activate the new session.
- Round 1 paused and round 2 revoked the group while the viewer was stopped. On reopening, the viewer showed no stale point, follow target or activity, and the paused or revoked state was shown as server-confirmed.
- A damaged checkpoint hid the peer until the host cleared it, simulating clearing lab data. A changed stream replaced the checkpoint on its first report (prior 7, first 6) but the order is not deterministic.

App fix: after a restart the emulator returned CANCELLED (HTTP 499) for a pause write that had already been applied. The lab now confirms an ambiguous pause only by reading back a newer disabled record, and otherwise still reports it as unconfirmed with the failure kind. No rules, permissions, billing, cadence or Pixel changes.

Limitations: GitHub-hosted emulators only, no KVM locally. Compose follow state is not inspectable by the test and is inferred from the hidden peer. The interrupt during a pending enable is timing-dependent. Pixel results have not been supplied; docs/PIXEL_FIELD_CHECK.md remains pending on both phones. 8A physical validation and 8C backend preparation remain independent.

## Interrupted paired sessions

All five PR #50 workflows passed after the paired button fix and SDK retry. The lab now remembers the last sequence across process recreation for one fictional stream. Enable approval is single-use and bound to the requesting gate. Local verification passed 57 targeted Kotlin checks and a separate abrupt JVM termination and restart exercise. Android CI and the manual paired restart exercise in docs/PRIVATE_BACKEND_PLAN.md remain pending. No changes to the Pixel trial or reporting intervals.

## Paired lab reconnect behavior

The map remembers the highest accepted sequence for the current fictional group and peer in memory. After a display clear, the same report cannot reappear on listener recovery. A newer confirmed report restores the point. Local verification passed 54 targeted Kotlin checks. Android integration and interrupted two-emulator testing remain pending. See docs/PRIVATE_BACKEND_PLAN.md for the recovery exercise.

## Adaptive lab check-ins

Walking and driving now both target five seconds after acknowledgment. The foreground emulator uses a 75-second target after two acknowledged stationary points. Changes in selected mode wake the sender after the five-second floor. No server lease, rules or Pixel changes. Local verification passed 50 targeted Kotlin checks with the repository cadence enum and 14 Node resource checks. Full Android and paired integration remain pending. Next run the paired timing checklist in docs/PRIVATE_BACKEND_PLAN.md and compare physical trials separately.

## Fictional motion reporting

The paired lab now sends the selected synthetic mode with a point. The peer card shows reported motion only for current confirmed reports. The mode describes the sender's selection, without proving physical movement or continued connectivity. No lease extension. Local targeted runs passed 14 Kotlin map checks and 28 Firestore synchronization tests. Android integration remains for CI. Next exercise mode changes and loss of updates on paired emulators. Physical checks remain open.

## Adaptive freshness

Seven standalone Kotlin policy checks passed locally. The fictional map labels stale reports as last known and retains its 120-second lease. Longer windows are tested offline only. Full integration checks run in CI. Next verify the field trials and design authenticated cadence metadata and revocation before considering any longer server lease.

## Phase 8 preparation

[Two-Pixel field protocol](docs/PIXEL_FIELD_CHECK.md) and [private backend proposal](docs/PRIVATE_BACKEND_PLAN.md) are ready for review. All 14 resource-local tests passed locally on Node 24. The offline report reproduced five scenarios. Physical results remain pending. Next test synthetic freshness across longer stationary intervals. No cloud activation or Android changes.

## Pixel local trial
Build and test produces a separate non-debuggable pixel-local-trial artifact signed with the runner debug key. It opens consent and readiness checks directly. No Internet or background-location permission. The trial reports time to first accepted fused fix and whole-device charge changes in memory. Stop clears measurements. The family app keeps the normal preview entry point.

See docs/PIXEL_LOCAL_TRIAL.md for installation, consent, stop tests and comparison on two physical Pixels. Five core tests, one additional Compose test and a trial launch check added. All five PR #42 checks passed on 3339f33, including 241 core checks, six UI tests and a separate trial launch check. Merged at 4bb74d3. See [the handoff](CODEX_HANDOFF.md) for the tested APK, checksum and physical worksheet. Physical permission, screen-off motion, notification stop, location accuracy and battery acceptance are outstanding. No real sharing is enabled.

## Firebase emulator dependency maintenance
Both emulator workflows now install the same locked development tools and disable dependency installation scripts. Node 24 and Java 25 run Firebase CI. Android compilation stays on Java 17. The full npm audit runs on pushes, pull requests and a weekly schedule. Dependabot is configured for weekly npm proposals.

Local comparison on 14 December 2026: fresh CLI 15.4.0 resolution had 21 flagged packages, 15.39.0 had 15, and the patched lockfile had zero. All 27 offline checks passed. Two upstream deprecations remain. See docs/PHASE_4_1_2_EMULATOR_BACKEND.md for overrides and validation steps. CI pending at submission. Review the overrides on each CLI upgrade.

## Connected fictional activity
The paired emulator lab derives Places, History and Alerts from the existing confirmed peer stream while local sharing is enabled. Only consecutive report sequences can cross boundaries. Gaps restart observation. A clock-skew recheck hides the panel and permits resuming the prior observations only on matching confirmation within four seconds. Stale or unavailable data, pause, invalidation and backgrounding clear activity. The local memory limits are 24 samples and 12 notices. The offline app shares its route diagram with this panel. No additional Firebase reads, uploads, permissions or system notifications.

Acceptance: run Paired family exchange with Location off. Both phones must display peer history and at least one alert before pausing. Both must clear activity after pause. Seven core tests cover privacy, filtering, gaps, edits, deduplication and capacity. CI pending at submission. Check the interactive controls and TalkBack using docs/LIVE_SYNTHETIC_STREET_MAP.md.

## Paired family map
The debug emulator lab uses the offline app's family cards and geographic canvas with the existing foreground testShares listener. No new network access in the offline app. Receipts, fictional history and alerts stay separate. Age measures elapsed lease time. Stale markers remain inspectable but stop following. A missing peer is hidden without guessing why.

Acceptance: run Paired family exchange on two disposable API 35 emulators with Location off. The workflow creates fictional accounts, pairs them, checks both phones see changing peer points and verifies pause propagation. Three core checks cover freshness and clearing. CI pending at submission. Manually check card selection, dragging, overlap, stale follow and TalkBack using the paired walkthrough in docs/LIVE_SYNTHETIC_STREET_MAP.md. No physical sharing.

## Integrated preview UI checks
Five Android instrumentation tests launch MainActivity and exercise all tabs with fictional data. Coverage includes independent replay, notification filters, accessible switch states and grid description, sharing pause across landscape rotation, revocation and battery dismissal. Run Family preview UI on a disposable API 35 emulator with Location off. The workflow checks Location before and after testing. CI pending at submission. Manual TalkBack, large font and physical device checks remain open.

## Preview settings and alerts
Settings switches apply to the fictional family demo only. Sharing and history initially match the existing enabled demo. Arrival, departure and low-battery alerts default on for demonstration. Switches survive rotation. Messages are in memory only, capped at 12 and reset with the route, loss of freshness or place changes. Turning off trip history clears trips and crossings independently of alerts. Pausing sharing clears all activity and hides the family tabs' content until explicit resume. Local tracking and the simulator remain separate.

Acceptance with simulator Location off: disable departures, step twice in Places and check only the Work arrival appears. Disable arrivals and verify it disappears. Select B at 12% on Map, clear the warning, advance and verify no repeat. Pause sharing and rotate. Check all three family tabs stay hidden. Resume and verify empty activity. Test history off independently and check access to device controls. Seven core checks added. CI pending at submission. Interactive Android checks remain open.

## Fictional trip history
History groups B's current samples into four-leg loops with a shared endpoint. Select a timeline row to replay from there. Visit durations use sample timestamps and can span loops. Replay has its own cursor. No device fixes, disk storage or network access. Place edits, route resets, stale or hidden data and explicit clearing discard session history.

Acceptance with Location off: step six times in Places. History should open on partial trip 2. Check trip 1 for Work arrival at 0:30 and departure at 0:45. Replay, pause, jump to a sample and background the app. Verify Places still shows 90 seconds and unchanged crossings. Verify clearing, stale expiry, revocation and large text. Seven core checks added. CI pending at submission. Interactive device validation remains open.

## Fictional Places
The map and Places share a session-only route. Leaving Map pauses playback. Home, Work and one optional custom preset use four fictional centers and radii of 5–35 grid units. Grid outlines show the configured boundaries. The latest eight B crossings use current sample endpoints only. Edits, scenario resets and lost freshness clear events. No OS geofences, notifications or persistence.

Acceptance with Location off: restart and step four times. Expect Home departure, Work arrival, Work departure and Home arrival at 15, 30, 45 and 60 demo seconds. Add Park at stop 2 and widen Home to 30 to suppress its first departure. Check Map playback, grid rings, tab pause, stale recovery, revoked access, large text and TalkBack. Seven core checks added. CI pending at submission. Device validation remains open. Next: review the simulated event list on a phone.

## Animated fictional movement
During playback B travels between preview points over 1.1 seconds. The geographic follow camera and both map hit targets use the displayed position. Sample times stay unchanged. Pause settles on the latest sample. Manual steps and recovery from stale data jump directly to the new point.

Acceptance with Location off: follow B for four legs (south, west, north, east), drag to detach, tap B mid-leg on both maps and reset during motion. Check pause, background, reduced motion, stale recovery and revocation. No previous marker should linger. Four core checks added. CI pending at submission. Device gesture and visual checks remain open.

## Offline route playback
Play route steps B every 2 seconds in Both current and Partner walking. Each step adds 15 demo seconds. A stays at its original sample. Pause freezes the clock. Reset restores the chosen scenario and battery example. The preview pauses on app backgrounding and stops at 3600 demo seconds.

Acceptance with simulator Location off: follow B on the geographic map, play through eight steps and verify A turns stale at 90 demo seconds and disappears at 120. Check the grid, pause, manual steps, reset and returning from Home without catch-up. Confirm paused, offline, revoked and stale scenarios disable Play. Six core checks added. CI pending at submission. Device walkthrough and second Pixel measurements remain open.

## Offline member indicators
Each fictional card shows its freshness, age and next transition in manual demo time. Geographic accuracy uses the same simulated radius as the marker. The grid has no meter scale. Battery and motion refer to sample capture. The 15% low-battery label is visual only and does not change tracking policy.

Acceptance: choose Person B at 12% battery and advance twice by 30 seconds. B should show stale and A current. Advance twice more to hide both. Try paused, offline and revoked scenarios and verify no member telemetry for hidden positions. Check both map modes, dark theme, TalkBack and large text. Leave simulator Location off. Eight policy checks added. CI pending at submission. Device walkthrough and second Pixel comparison remain open. Next: automated fictional movement.

## Interactive map and member cards
The offline preview uses separate scroll panes at 600 dp of available width. Select a visible fictional member from the card or marker. Follow is geographic and current-only. Switching members or dragging stops follow. Stale positions remain inspectable until expiry. Hidden members have no telemetry or center action.

Acceptance: try both maps and both cards, follow B while advancing fictional samples, switch to A, check World and Fit visible, and advance to expiry. Verify paused, offline and revoked scenarios, large text and TalkBack on narrow and wide displays. Keep simulator Location off. PR #31 merged after 187 core checks and all six CI runs passed. Interactive validation and second Pixel benchmarks remain open. Next: freshness, accuracy and battery presentation.

## Adaptive family navigation
The offline preview now uses Map, Places, History and Settings in that order. Narrow portrait layouts use a bottom bar and wide or landscape layouts use a scrollable rail. Only the destination is restored across recreation. The fictional scenario and camera may reset. Places links to the policy simulator and History links to Map. Neither stores personal data. Starting or running local tracking takes precedence over tab navigation.

Acceptance check: rotate on each tab, verify the selected label and system theme, open the simulator from Places and Settings and use Back to return to each origin. Open local tracking from Map and Settings without starting collection and verify Back returns to the origin. Check large text and TalkBack labels. Do not enable Location on a simulator.

PR #30 merged after 180 core checks, Android build, lint and emulator workflows passed. Interactive checks remain open.

## Unplugged map comparison after PR #28
Both Alexandria archives reported 20,000 µAh per run in both pairs. Zoom 15 used 6.1 MiB less process memory in the first pair and 8.0 MiB more in the second. Neither archive has a consistent advantage. The user confirmed the Pixel 11 Pro XL repeat ran zoom 14 first, then zoom 15. Repeat both orders on a second Pixel before selecting an archive. See the [workload readings](docs/ALEXANDRIA_PIXEL_BENCHMARK.md#unplugged-workload).

## Offline Pixel benchmark after PR #27
Verified merge a4daa1b. Both launch orders passed on Tracker35 with Location and networking off. All six reverse-order Pixel 11 Pro XL launches passed with Location off. Restored and verified the original Location setting. Zoom 14 and 15 median render times in this repeat were 240 and 291 ms respectively. See [benchmark results](docs/ALEXANDRIA_PIXEL_BENCHMARK.md) for the raw timings, process memory and build caveat.

Passed 174 core checks, offline benchmark debug assembly, lint (zero errors, 46 warnings), packaged permission inspection, both archive hashes and rejection of an unsupported starting zoom. No tracker, Firebase, hosted CI or real location tests in this step. At that point the unplugged repeat and second Pixel were pending.

## Combined inbound validation after PR #26
The uninterrupted 62-minute run on fb9bca7 passed on two Tracker35 clients with Location off. Both remained offline across real token expiry, renewed under the same accounts and stayed paused until explicit restart. Both then showed current peers and signed out. All 20 online boundaries matched stable counters. The [combined measurements](docs/LAB_EGRESS.md#combined-validation-on-2026-12-13) reproduced the 129-byte residual on both clients. The aggregate pattern is confirmed. Packet-level attribution, the cause of the 12-byte renewal shift and exclusive routing remain unverified.

PR #26 merged at 682700d with the tested code. Passed 174 core checks, 18 lab tests, both lab APK builds, lint (zero errors, nine warnings), 27 offline Node tests and six hosted runs on fb9bca7. The combined results are a documentation-only follow-up. All disposable services stopped and the AC-only wake request was released. No physical device or production testing. Next review the evidence and keep any physical benchmark separate from real tracking.

## Inbound accounting after PR #25
Verified merge 6166725. A 62-minute connected two-client control and two short paired outages passed with Location off. The connected inbound difference fell from 40 to 28 bytes across renewal. Restarting sharing after an outage added 181 bytes on each device. A matching idle Firestore packet immediately preceded a client reset. Together these separate observations account for the earlier 209-byte difference, including the 129 bytes beyond the teardown estimate. See [measurements](docs/LAB_EGRESS.md#inbound-accounting-comparison).

Node syntax, 27 offline Node tests and Git whitespace checks passed. No Android code changed. Used the existing debug APKs. Gradle, full Firebase regression, hosted CI and physical tests were not rerun. Failed requests and host sleep prevented a complete new combined run. One interrupted short run timed out on peer updates. Repeat the measured combined trial on an uninterrupted host before treating the reconstruction as confirmed. No claim of exclusive routing. All disposable services stopped.

## Paired foreground expiry and recovery
Both read-only Tracker35 clients showed live peer markers before losing virtual Ethernet at minute 51. Both stayed clear past minute 61 and renewed the same accounts after reconnect without a forced refresh. No automatic replay was observed. Explicit re-enabling restored current markers on both devices and both signed out. Location stayed off. The first attempt stopped after a missing UI snapshot. Bounded snapshot retries passed on a fresh pair. Both AVDs and the demo services were stopped.

Passed 174 core checks, 18 lab tests, debug lab and test builds, and lab lint (zero errors, nine warnings). Check the audit PR for hosted CI. The outbound differences matched the short-run model. Both inbound gaps exceeded it by 129 bytes. See [paired measurements](docs/LAB_EGRESS.md#paired-foreground-expiry). Next isolate inbound traffic during network loss. No exclusive-routing conclusion, physical tracking or deployment.

## Reconnection, renewal and network accounting
Two Tracker35 outage runs with Location off cleared receipts and reconnected without replay. Explicit fresh sends passed. Both forced renewal and a non-forced SDK request after a full one-hour token lifetime passed, including authenticated access, wrong-account rejection and sign-out. All disposable services stopped. No production changes.

The [audit](docs/LAB_EGRESS.md) now reproduces differences from TCP teardown and segmented writes. Observed packet gaps and full frames accounted for both short repeats' byte differences. The large-write control and long-run receive gap remain incompletely explained. Next measure both directions during peer listener renewal and reconnect. No exclusive-routing conclusion or real-data clearance.

Passed 174 core checks, 18 lab tests, 27 offline Node tests, lab debug and test APK builds, lab lint (zero errors, nine warnings), accounting probes and four offline storage phases. Full Firebase regression, physical phones and hosted CI were not run in this phase.

## Network and permission review after PR #24
Verified merge bf398cc. Both debug builds and lint passed (zero errors, six app and nine lab warnings), along with 174 core checks and 18 lab tests. Packaged permissions preserved the tracker/lab split. The new tracker CI check passed locally with two negative controls. All three single-AVD lifecycle tests passed with Location off. No physical tests, extended token refresh, full Firebase or Node suite, or hosted CI in this phase.

[Network audit](docs/LAB_EGRESS.md) remains open. Wi-Fi capture missed demo traffic. Two Ethernet runs counted three more demo packets each way than Android attributed to the lab. Next correlate connection lifetimes and UID accounting before extending coverage. All disposable services stopped.

## Two-client lifecycle validation · PR #24
Two disposable Tracker35 devices with Location off passed both archive fallbacks, receipt/live isolation, return to receipts, background clearing, no replay, fresh two-way exchange and rapid sign-out on a453c60. Both remained clear after 5.5 seconds. Checked accessibility and draw descriptions only. The first automation attempt missed a moved control. Reading fresh bounds before switching fixed the test. See docs/LIVE_SYNTHETIC_STREET_MAP.md. Check PR #24 for final CI. Independent egress review and consented physical acceptance remain open.

## Map lifecycle after PR #23
Verified merge b098ab3. Sign-out, pause, pairing revocation and background invalidation now close the regional map and cancel pending archive requests. Passed 174 core checks, 18 lab tests, debug lab assembly and lint (zero errors, nine warnings). Both [lifecycle runs](docs/LIVE_SYNTHETIC_STREET_MAP.md#lifecycle-regression-test) passed on one Tracker35 with Location off and two local demo accounts. Verified geographic fallback, source switching, background return without replay, fresh receipt and rapid sign-out using accessibility state. Three unit tests cover obsolete requests.

Across 95 socket samples only emulator-host ports 8080 and 9099 appeared for the lab UID. Android denied netlink access, so brief or hidden traffic cannot be excluded. No payload capture. The AVD and demo services were stopped. Next run branch CI, repeat with two active Android clients and independently audit egress. Full Firebase regression, offline Node suite, physical devices and pixel-level verification were not repeated in this phase.

## Alexandria overlay review
Local validation of 40bd1e1 passed all 69 demo Auth/Firestore emulator tests, 27 offline Node tests, 174 core checks, 15 lab tests, lab debug assembly and lint (zero errors, nine warnings). The two-Pixel scenarios below were not repeated. Check the PR for CI results before merging. Next test map switching, delayed callbacks, background return, rapid sign-out and missing archives with Location off. Packet capture, protected-screen visual review and physical acceptance remain open.

## Alexandria receipt overlay and pause point
PR #22 merged at 4612db2. The lab now offers a separate Alexandria zoom 15 map for verified receipt markers. Both virtual Pixels passed network loss, no replay on reconnection, fresh exchange, pairing revocation with a disconnected peer, stale and expired states, and independent receipt revocations. Checked MapLibre render completion, overlay draw state, receipt labels and server reads. Screenshot protection prevents pixel verification.

Passed 174 core checks, 15 lab tests, debug lab assembly and lint (zero errors, nine warnings). No full Firebase regression, physical phones, packet capture or CI for this branch yet. See [CODEX_HANDOFF.md](CODEX_HANDOFF.md) for the local branch, reproduction steps and pending review.

## Receipt recovery guidance
The lab account summary now shows pending revocation from the selected journal. Two Tracker35 virtual Pixels with Location off passed offline revocation, reconnect, force-stop and reopen, blocked queue attempts, explicit confirmation, warning removal and denied peer reads. After 121 seconds the owner correctly reported queued expiry and the guest reported denied receipt access for a fresh report under an expired server lease. Both displayed new-pairing guidance and could not queue after an attempted restart of a closed session.

Passed 174 core checks, 15 lab unit tests, lab debug assembly and lint (zero errors, nine warnings). Full Firebase regression and physical phones were not run. Manual confirmation and fresh pairing after terminal closure are still required. Next verify the receipt overlay on the separate Alexandria map.

## Network interruption and reconnection
PR #21 merged at 2b874ed. Four network scenarios passed on two Tracker35 virtual Pixels with Location off and local Auth/Firestore. Tested each publisher offline, both offline with markers and both offline for 121 seconds with queued answers. Reconnection alone did not replay reports. A pairing revoked while the guest was disconnected remained revoked. Both expired answers retired at sequence zero.

Offline receipt revocation requires explicit confirmation after reconnection. Until then the last authorized receipt can remain readable within its lease. See docs/ANDROID_SYNTHETIC_RECEIPTS.md. This documentation-only step used the existing lab APK. Unit, lint, full backend regression and physical-device tests were not rerun. Next improve pending revocation and expired-session guidance before extending the receipt display to Alexandria.

## Android two-way synthetic receipt map
Two read-only Tracker35 Android 15 virtual Pixels with Location off used distinct synthetic accounts and local Auth/Firestore. The receipt panel showed owner and guest at opposite fictional points on both devices. Simulated acknowledgment loss, retry, independent receipt revocation and pairing revocation passed. A separate process restart run recovered the original answer, cleared the backgrounded panel and verified stale then expired labels on the viewer. UI checks inspected Compose labels, not rendered pixels.

Passed 173 core checks, 12 Android lab tests, lab debug assembly and lint (zero errors, nine warnings). The backend suite was not repeated for this Android-only integration. Physical phones and production services were outside scope. Next test connectivity loss and supersession across devices, improve expired-session recovery and evaluate connecting the separate Alexandria overlay. See docs/ANDROID_SYNTHETIC_RECEIPTS.md.

## Local peer challenge protocol
PR #20 merged at f51b7ab. The demo Firestore rules and Node client now bind a viewer request to a new receipt in one atomic commit. All 68 emulator tests in the full run passed, including real-time expiry. The additional bidirectional test passed separately, as did 27 offline Node tests. No Android builds, two-device UI or physical tests ran in this backend step.

Next bind the original request to a newly queued Android report and test restart, supersession and expiry before rendering peer markers. The server proves commit ordering only. Capture ordering still depends on the publisher. Expired-session recovery remains open.

## Sender emulator verification and peer freshness model
Tracker35 with Location off and local Auth/Firestore passed sender UI label checks for lost acknowledgment, retry at point 3, stale after 90 seconds, disappearance after 120 seconds, background/return, receipt revoke, pairing revoke and sign-out. Sending again after server expiry failed with a generic unavailable message. Fresh pairings worked. See docs/ANDROID_SYNTHETIC_RECEIPTS.md.

Passed 172 core checks, 11 lab unit tests, 27 offline Node checks, lab debug assembly and lint (zero errors, nine warnings). Full Firebase suite, physical phones and two Android clients were not run. PeerReceiptTrial is a core model only. Next test binding a viewer challenge to a newly captured fictional report in the emulator protocol and clarify expired-session recovery in the UI.

## Android sender receipt map
The foreground lab now hands acknowledged reports to a separate geographic panel. The original family and street maps are unchanged. Passed 168 Kotlin checks, 11 lab unit tests including three simulated transport cases, lab debug assembly and lint (zero errors, nine warnings). Android UI, Firebase and physical tests were not run for this step.

Next run the sender UI checks in docs/ANDROID_SYNTHETIC_RECEIPTS.md and validate the proposed peer freshness protocol before showing peer receipts.

## Synthetic receipt marker model
PR #19 merged at a6c06a8. The first sender-side integration test connects a reopened outbox to LabMap through ReceiptMarker. A simulated acknowledgment at age 119 seconds showed the correct stale fictional marker for only the remaining second. Revocation and changed boot cleared the marker. Passed 168 Kotlin checks and eight Android lab unit tests offline. No Firebase, Android device or reboot runs in this step.

The peer still needs a way to bound capture age across devices. A recent server write alone cannot prove recent capture.

## Synthetic receipt retry freshness
The debug lab now binds pending synthetic reports to the Android boot count and elapsed capture time. An expired report, changed boot or unverified timestamp clears the report and saves revocation atomically. Seven end-to-end smoke assertions passed after a real 121-second wait. The Firestore receipt stayed at sequence zero and peer access was denied. Also passed 166 Kotlin, eight lab, 27 offline Node and four Android storage checks, both builds and lab lint. Full Firebase suite and actual device reboot were not rerun for this change.

## Android synthetic receipt trial
Connected the Android outbox to the demo receipt protocol through explicit foreground lab controls. Passed 18 Android emulator assertions including restart after simulated acknowledgment loss, unchanged receipt on retry, offline revocation and replay denial after reconnect. Passed four offline Android storage phases, 163 Kotlin checks, eight lab unit tests, 27 offline Node checks and all 63 Firebase emulator checks on standalone rerun. Both Android builds and lab lint passed with nine lab warnings. Production deployment and physical-device integration were outside this phase. See docs/ANDROID_SYNTHETIC_RECEIPTS.md.

## Synthetic receipt receiver
Added a local emulator-only receipt protocol with one current fictional receipt per publisher and pairing. Exact retries preserve the server timestamp, changed payloads and other sessions are denied, and terminal revocation clears the sample. Passed all 63 local Firebase emulator tests (11 new) and 27 offline Node checks. The full 120-second server lease and concurrent revoke test passed. Android integration, Android build and physical tests were not run for this server-only phase. See docs/SYNTHETIC_RECEIPT_EMULATOR.md.

## Durable synthetic outbox prototype
Implemented an offline, single-process journal for one pending fictional report and a durable revocation intent. Passed 163 Kotlin checks including seven new queue checks, both Android debug builds and 27 offline Node checks. Four Android 15 instrumentation phases passed with force-stop between commits. The test verified stable retry identity, ignored temporary data and durable revocation. Interruption during replacement, power-loss behavior and Firebase transport integration remain open. No real location data or network path was added. See docs/SYNTHETIC_DURABLE_OUTBOX.md.

## Alexandria physical benchmark preparation
Built a separate debug map benchmark with neither Internet nor location permission. Both archives passed three cold launches on Tracker35 and on one physical Pixel 11 Pro XL. Physical median on-create render times were 231 ms for zoom 14 and 234 ms for zoom 15. Median PSS was 267.7 and 268.0 MiB respectively. The ranges overlap. The plugged-in workload guard passed on Tracker35. The user reported 20,000 µAh whole-device charge use for each archive over five minutes. Reverse-order repeats and a second Pixel remain pending. See docs/ALEXANDRIA_PIXEL_BENCHMARK.md.

## Live synthetic street map
The foreground lab can show its existing authorized synthetic marker list on the pinned Alexandria zoom 15 archive. The final APK passed 15 checks on two Android 15 virtual Pixels using local Auth and Firestore, including peer pause, revocation and background closure. Both debug builds and lint passed (eight app warnings and nine lab warnings), along with 156 Kotlin checks, eight lab unit tests and 27 offline Node tests. Standalone Firebase integration, full lease and disconnect scenarios, traffic capture and physical Pixel metrics remain open. See docs/LIVE_SYNTHETIC_STREET_MAP.md.

## Alexandria synthetic markers
Both signed-out Alexandria previews render fictional markers on MapLibre and clear them on pause, expiry, revocation and backgrounding. Android 15 offline checks passed for both archives. Passed 156 core checks, eight lab unit tests, 27 offline Node checks, debug build and lint (nine warnings). Live synthetic event wiring, Firebase integration, traffic capture and physical Pixel measurements remain open. No physical Pixel was attached.

## Alexandria offline map evaluation — 2026-12-12
The signed-out Android lab loaded both verified Alexandria extracts at 1.89 MB and 4.57 MB. Compared street detail, road lookup, four edge pans per archive and rough cold and warm opening times in airplane mode. Passed 156 Kotlin checks, six lab unit tests, 27 offline Node tests and debug lab assembly and lint. See docs/PHASE_5_4C_ALEXANDRIA.md for measurements and installation. Firebase integration, packet capture and physical Pixel measurements remain open.

## Phase 5.4B · Monaco sample
Phase 5.4 merged as f725c68. The signed-out lab now supports one approved offline Protomaps sample. The file stays out of Git, CI and the APK. Android 15 offline rendering, road lookup, rotation, verified installation and missing/corrupt fallback passed. Both debug builds and lint passed (8 app and 9 lab warnings), as did 156 Kotlin, six lab unit and 27 offline Node checks. Firebase integration was not rerun locally. See docs/PHASE_5_4B_MONACO.md for measurements, licensing and remaining physical-device, coverage and network checks. No broader data source or real sharing approved.

## Phase 5.3 merged and Phase 5.4 evaluation
PR #10 merged as e9eff27 after all six GitHub Actions runs passed. Two Android 15 emulator instances passed 15 integration checks using separate synthetic accounts. Both displayed the other member, the driving peer moved, the stationary peer stayed fixed, pausing hid only that peer and revocation cleared both maps. Longer offline recovery, full-duration expiry, interaction and lifecycle tests remain open. See docs/PHASE_5_4_STREET_MAPS.md for the next offline evaluation.

## Phase 5.4 offline prototype
Signed-out emulator lab only. Passed 156 Kotlin checks, three local style tests, 27 offline Node tests, both debug builds and lint (8 app and 9 lab warnings). Verified offline pan, zoom, reset, rotation, resume and Back on Android 15. Checked packaged permissions. Firebase integration and two-client sharing were not rerun locally for this prototype. No external service, licensed regional dataset or billing was approved. Next evaluate offline archive fallback and storage before choosing real data.

Version 0.3.0 development candidate. User reported green GitHub Actions for Phase 1 (run 48849976397) and Phase 2 after the explicit SecurityException cleanup fix. No authenticated repo access to verify actual logs or merge state. Phase 1/2 build acceptance reported; physical Pixel acceptance remains open. Keep successful Gradle 8.11.1 baseline and root CI unchanged. Dependency modernization and official wrapper deferred.

## Phase 3 implementation (pending CI and device acceptance)
Native service uses confidence-aware motion fusion, expires stale activity evidence, and requires two fresh accurate speed observations to override inconsistent sensor evidence. Configurable saved cadence preferences (saver, balanced, responsive), configurable low-battery threshold, optional local-clock quiet hours after two hours still, explicit five-minute local boost, bounded coordinate-free transition diagnostics and estimated writes/day. Original simulator and Phase 2 permission fix preserved. Only preferences are persisted; consent/session/coordinates are never persisted. No direct internet, cloud, history, background permission or auto-start. See docs/PHASE_3_ADAPTIVE_TRACKING.md.

## Verified
70 standalone Kotlin checks passed (49 regression + 21 Phase 3) with Kotlin CLI 1.9.0/JDK 21. See docs/PHASE_3_CORE_TEST_RESULTS.txt. Full Android compile/lint and real Pixel behavior not verified here. No Firebase resources or charges. Phase 2 lint warning review remains open.

## Next steps
1. Ensure Phase 2 PR merged and remote main green; apply Phase 3 patch on a feature branch. Run CI, verify 70 checks, assemble, lint and artifact. Do not overwrite successful root CI or permission fix.
2. Run Phase 1/2/3 device acceptance checks on both consenting Pixels. Test settings, permission changes, movement, screen-off, quiet/boost, battery, stop/clear and no restart. Review lint warnings and measure battery with baseline. Do not upload personal sensor/location data.
3. Phase 4: design local emulator backend, authorization and mutual pairing, replay prevention, revocation and durable queue semantics. No real location transmission, production Firebase deployment or paid billing without explicit approval and security tests.

## Open decisions
Pixel models/OS, final app ID, history retention 30 vs 90 days, final quiet hours and cadence settings, geofencing, map billing, notifications, production signing. Quiet hours off by default; balanced default; saver and responsive optional. Geofences and saved places not native yet. No automatic restart or battery bypass. Movement confidence thresholds are proposed and must be field-tested. GPS fix acceptance ceiling remains 100 m; stricter accuracy applies to speed inference only.

## Phase 4.1–4.2 candidate — emulator foundation (2026-12-11)
User reported Phase 3 recovery/merge and CI successful; remote repository not independently verified. Reconstructed Phase 3 regression: 70 Kotlin checks passed. New separate Firebase emulator lab: 10 offline Node checks passed; 27 Auth/Firestore integration checks authored, NOT run here (npm DNS unavailable). CI workflow `Firebase emulator security` pending. Android code, Gradle and prior CI unchanged. No Firebase production resources, actual location data or billing. Pairing requires separate synthetic Auth identities; invitee accepts within 24 h, either can revoke. See docs/PHASE_4_1_2_EMULATOR_BACKEND.md. Next: validate both workflows, merge, then Phase 4.3 emulator-only Android adapter/account UI and synthetic synchronization. Physical testing remains open.

## Phase 4.3 candidate — Android synthetic sync lab
User reported Phase 4.1–4.2 passed and remote main merge verified. Actual remote not independently inspected. Separate debug-only `emulatorlab` module with fixed local emulator Auth/Firestore REST endpoints, fake accounts, explicit pairing/consent, four synthetic point indices, foreground polling and accelerated synthetic cadence. Original Android tracker remains offline and unchanged. Server rules add per-account synthetic shares with strict schema, monotonic sequence, 120-second lease, revocation and real location denial; no durable retry queue. Local checks: 76 Kotlin and 16 Node passed. 46 emulator checks expected in CI (27 existing + 19 new); not executed here. Separate lab build/lint and APK workflow pending. See docs/PHASE_4_3_SYNTHETIC_SYNC.md. Next Phase 4.4 after CI and emulator smoke test. No real location upload, production deployment, billing or physical Pixel acceptance.

## Phase 4.4A candidate — emulator security and resource hardening
User confirmed Phase 4.3 three workflows passed and merge completed; actual remote not independently inspected. Adaptive foreground polling, read backoff, local session expiry, bounded display freshness, server-side per-share publication floor/cooldown, request counters and quota model. 87 Kotlin + 22 Node checks executed locally (109); 52 emulator integration checks expected in CI, not run here; Android CI pending. `:app` unchanged; `:emulatorlab` remains synthetic only, no production or real GPS. See docs/PHASE_4_4_SECURITY_COST.md. Phase 4.4B still needs event listeners, secure token refresh, global quotas and production gates. Physical device/runtime acceptance open.

## Phase 4.4B candidate — event-driven synchronization
User confirmed Phase 4.4A all three workflows passed and merge completed; remote not independently inspected. SDK Auth/Firestore foreground listeners in synthetic lab only; REST conditional writes retained, no offline replay. Pinned demo project, memory Firestore cache, synthetic SDK auth persistence cleared on startup/sign-out/destroy, token renewal intended via SDK, four-hour cap and 256 listener starts per sign-in. Local 98 Kotlin + 27 Node checks passed (125 total); existing 52 emulator checks await CI rerun. Android runtime, token renewal and network traffic audit outstanding. See docs/PHASE_4_4B_EVENT_SYNC.md. Phase 5 synthetic map next after build acceptance. Production remains unauthorized; actual GPS and internet capabilities remain separate.

## Phase 5.1 candidate — offline family map interface
User confirmed Phase 4.4B three workflows passed and remote merge completed; remote not independently inspected. `:app` defaults to a fictional offline map, selectable markers/member cards, synthetic accuracy rings, fit/zoom, manual scenario/clock/sample controls, stale/expired/paused/offline/revoked presentation, navigation placeholders and system theme. Existing tracker and original simulator preserved; local tracking screen forced while service starting/running. No map-to-sensor/backend wiring, new permissions, geographic provider, real location transmission, production resources or billing. Local 119 Kotlin and 27 Node checks passed (146 total); 52 Firebase emulator checks await CI rerun. Android compile/lint and device/UI acceptance pending. See docs/PHASE_5_1_FAMILY_MAP.md. Next 5.2 geographic integration and 5.3 authorized synthetic snapshots. Production connectivity, physical Pixel testing, battery and listener runtime tests, quotas and security acceptance remain open.

## Phase 5.2 candidate — offline geographic overview
User confirmed Phase 5.1 CI and merge; private remote not independently inspected. Geographic map defaults to bundled Natural Earth generalized country outlines, WGS84/Web Mercator, pan/pinch/fit/center/follow/world controls, meter-scaled fictional accuracy, system theme and grid fallback. Existing preview privacy filters and original local tracker remain separate; no network, street tiles, API keys, real GPS transmission or production resources. 144 Kotlin and 27 Node checks passed locally (171); 52 Firebase emulator checks await CI rerun. Android build/lint and runtime gestures pending. See docs/PHASE_5_2_GEOGRAPHIC_MAP.md. Next: Phase 5.3 synthetic event-driven map visualization; detailed street map provider remains a separate authorized decision. Physical testing and production security remain open.

Recovery verification on 2026-12-11 confirmed GitHub and local main at c56ebfd. All 12 recovered files matched their patch hashes. Git whitespace and reverse application checks passed. All 289 outline rings passed closure, minimum size and coordinate bounds checks. The 144 Kotlin and 27 Node results above are historical. Kotlin, Java, Node and Gradle were unavailable here. Rerun core, Node, Android build/lint and Firebase emulator tests in CI before acceptance, then test gestures on Android.

## Phase 5.2 validation — 2026-12-11
PR #8 merged as ad7b7d5. Validation of 7a50592d follows. Local checks passed for all 27 offline Node tests, 289 outline rings and Git whitespace. GitHub Actions push runs 48905336361, 48905336370 and 48905336415 passed 144 Kotlin checks, 27 offline Node tests, 52 Auth/Firestore emulator tests, the synthetic pairing demo and debug build/lint for both Android modules. The Node results overlap. Local emulator testing followed SDK installation.

## Phase 5.2 local Android validation — 2026-12-11
Installed Temurin 17, Gradle 8.11.1, Android SDK 35 and the Tracker35 Pixel 6 AOSP emulator with WHPX. In PowerShell, dot-source `. "$env:LOCALAPPDATA\LocationTrackerTools\AndroidEnv.ps1"` to set the session paths, then run `emulator.exe -avd Tracker35 -no-snapshot -gpu software`. The debug APK is installed. Keep emulator location off and use the fictional preview only.

Before the layout fix, confirmed World, Fit both, zoom, card centering, sample advance, stale status, paused/offline telemetry removal, pairing revocation and expiry with follow cancellation. Landscape exposed an oversized square canvas. Limited both maps to 60% of window height and verified side scrolling, both markers in dark landscape, small portrait, grid switch, tap selection, follow and pan cancellation. Final local Gradle :core:check (144 passed), :app:assembleDebug and :app:lintDebug passed with 0 errors and 8 existing warnings. Location was disabled, both location grants denied and no INTERNET permission listed. No network trace or GPS test. Prior CI covers 7a50592d only.

Next: verify physical pinch, high-zoom accuracy rendering and TalkBack and repeat scenario checks on the final build. Real tracking requires separate opted-in physical testing. For 5.3, adapt authorized synthetic listener events inside emulatorlab only and clear markers when authorization expires.

## Phase 5.3 candidate — 2026-12-11
The debug lab uses the Phase 5.2 canvas for acknowledged local reports and confirmed peer listener updates. See docs/PHASE_5_3_SYNTHETIC_MAP.md. The Android 15 AOSP image needed a specific emulator identification match. The first Android integration run missed a peer update with the emulator clock about 0.55 seconds behind the host. Added one bounded server recheck per slightly future event. The rerun passed sign-in, peer point 3, local acknowledgment, both markers, movement to point 2 and remote revocation clearing both. Used one Tracker35 virtual Pixel and a scripted second account on local demo Auth and Firestore. Location was off and the lab had no fine or coarse permission.

Local results: 156 Kotlin checks, 27 offline Node tests and 52 Firebase emulator tests passed. Both debug APKs built. Lint passed with 8 app warnings and 9 lab warnings. No production changes. Next run CI and repeat with two Android clients, including Follow B, overlap, pause, expiry, reconnection, lifecycle changes and sign-out during a delayed recheck. Physical Pixel testing and production review remain open.

Phase 5.4 verification follow-up: initial CI rejected the source manifest because the old check also matched permission removal directives. The revised check requires both removals and rejects extra location declarations. All 27 offline Node checks passed on rerun. Local aapt inspection passed and lab CI now checks the packaged APK before upload.
