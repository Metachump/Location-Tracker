# 8C.11D.1 — Hosting, retention and offline APK readiness

Update: Cloudflare Workers Free and SQLite Durable Objects are user-selected, with $0-only budget and manual GitHub Actions preference. [8C.11D.2A](CLOUDFLARE_LOCAL_BACKEND.md) implements local runtime tests. No provisioned service or billing.

PR #66 merged at 054f18a; all five workflows passed on 94b70f5. Paired run 50137277047 job 154600086851 included both encrypted_gateway PASS markers and the earlier force-stop recovery marker. This is readiness work, not a hosting deployment or connected release.

## Remaining Android encryption evidence

Node and Android now share a deterministic fictional wire vector based on published RFC 7748 test-only keys. Node recomputes the transcript, directional HKDF key and AES-GCM envelope; Android must decrypt those exact bytes and reject replay. A fresh key cannot verify the old transcript or open its report. The debug-only crypto constructor accepts an injected test key; normal UI still creates ephemeral keys. This is one direction of a cross-language known-answer check, not comprehensive protocol review, hardware-backed persistent encryption or encrypted-path crash recovery. Existing signed retirement and fresh-pair-after-loss policy remains. No real private keys or coordinates are in the vector.

## Retention

The gateway already denies reads at original capture age 120 seconds or earlier authorization expiry and clears current reports on Stop, unpair and replacement. The new trusted host sweep removes expired report bodies and capture tickets, disables expired sessions, and retains pair, device, session and sequence fences. It commits atomically with the existing single-writer snapshot and is not a client operation. The local bridge runs the sweep every 30 seconds even without requests; failure closes the disposable service. No change to five-second moving cadence, 90-second stale or 120-second hidden rules. A healthy service should remove expired current report fields within 30 seconds of expiry (subject to scheduling and storage delay). Tests verify exact expiry, idempotence, independent fresh peer state, denied expired replay and preserved session counters. A production scheduled cleanup and storage adapter still need implementation. Logical removal from the current snapshot is NOT secure media erasure; crash files, logs, provider replicas, backups and deletion confirmation require explicit review. Proposed target of expired ciphertext removed within 24 hours remains unapproved.

## Measured baseline and planning arithmetic

Source: PR #66 [paired run](https://github.com/Metachump/Location-Tracker/actions/runs/50137277047), scripted 8C.11A recovery exercise (not the encrypted interactive run): 139 HTTP requests, 68 successful executions, 25,862 request-body bytes, 45,663 response-body bytes, one injected unavailable response, 14 ms maximum server handler duration. Combined JSON body average 514.6 bytes/request. Excludes headers, TLS, retries outside the exercise, auth provider, real coordinate encoding, network egress and end-to-end delivery latency. New script records aggregate encrypted interactive counters after each successful run.

Reproducible model: gateway/usage-model.mjs. Per phone, moving 5s, sustained stationary 75s; model rounds each motion segment up. Two signed operations (capture, publish) per sample, three signed operations (status, key-read, read) per foreground poll every 5s. Each operation takes two HTTP requests (challenge and execute). Thirty days, two phones, no retries or setup/cleanup overhead. Full-day publication with limited viewer time is a hypothetical future design, NOT current foreground-only Android behavior.

| Scenario per phone | Reports/day both | Poll cycles/day both | HTTP requests/day both | Requests/30 days | Cloud Run request charge only |
|---|---:|---:|---:|---:|---:|
| 2h moving, 2h map, no other publishing | 2880 | 2880 | 28800 | 864000 | $0 |
| 2h moving + 22h still, 2h map | 4992 | 2880 | 37248 | 1117440 | $0 |
| 2h moving + 22h still, 24h map | 4992 | 34560 | 227328 | 6819840 | $1.93 |
| 24h moving and map (stress) | 34560 | 34560 | 345600 | 10368000 | $3.35 |

Using the old measured body size only as an illustration, mixed day with two hours of viewing yields about 575 MB combined request/response JSON per 30 days (not billable egress). Actual encrypted path measurements will supersede this approximation. Continuous polling is inefficient; propose one combined authorization/current-report read or bounded subscription after testing. Do not reduce capture or revocation security to save requests.

## Provider comparison (official public pricing checked 2026-12-17)

| Candidate | Pricing and fit | Remaining concern |
|---|---|---|
| Cloud Run + Firestore | Request-based free tier 2M/month; $0.40/million beyond at base rate. Compute, memory, egress and other meters separate. Firestore free 50k reads/20k writes/20k deletes daily and 1 GiB; TTL deletes and backups require billing. Closest to earlier Firebase auth design. | Cloud billing account required for Cloud Run; transactional challenge and generation store needed, cost and revocation capacity not proven. |
| Cloudflare Workers + SQLite Durable Objects | Workers free 100k requests/day and 10ms CPU/request; Durable Objects free 100k requests/day, 13k GB-s/day, 100k row writes/day and 5GB total. Paid Workers starts $5/mo plus possible DO/other usage. Mixed limited-view model fits request ceiling, continuous polling does not. | Port Node filesystem and key verification to platform APIs, measure CPU/DO duration and writes; no guarantee of free operation or uninterrupted revocation on quota exhaustion. |
| Fly.io VM + persistent volume | Free plan announced Nov 23, 2026 includes $5 monthly resource usage; moves to paid metering at allowance exhaustion, not a hard cap. Closest to existing Node/transactional local model, but production storage/locking must change. | Single VM/volume availability, backup deletion, TLS, identity adapter, operations and spending exposure. |

Sources: [Cloud Run pricing](https://cloud.google.com/run/pricing), [Google Free tier](https://docs.cloud.google.com/free/docs/free-cloud-features), [Firestore pricing](https://firebase.google.com/docs/firestore/pricing), [Workers pricing](https://www.cloudflare.com/plans/developer-platform-pricing/), [Durable Objects pricing](https://developers.cloudflare.com/durable-objects/platform/pricing/), [Fly Free announcement](https://fly.io/changelog/introducing-the-free-plan/), [Fly volumes](https://fly.io/volumes/). Recheck before provisioning. No estimate is a quote or a spending cap.

Propose evaluating Cloudflare's free plan first for a truly no-paid-billing trial, and Fly as a lower-porting-cost alternative only after reviewing automatic paid metering. Cloud Run remains the managed Firebase-compatible fallback. This is a recommendation, not provider selection. Need a real identity adapter, reviewed device proof, durable transactional state and nonce/generation fences, TLS, authenticated read/write boundary, provider-local scheduled expiry, budget/usage limits, independent revocation capacity, health checks and restore/rollback tests. Alerts are not spending caps. No cloud resources created.

## Private APK preparation — offline field test only

The existing app module is still local-only; the connected emulator lab is NOT the installable private alpha. Keep the Pixel trial package family.tracker.app.pixeltrial separate from the proposed long-term family.tracker.app. The existing CI trial APK uses an ephemeral/debug signer; do not rely on that signer for updates.

On a trusted personal machine with JDK 17/SDK 35/Gradle 8.11.1, build the offline release (gradle --no-daemon :app:assembleRelease). Inspect manifest and unsigned artifact. Create a dedicated release keystore offline using keytool -genkeypair with interactive password prompts; store it outside the repo in encrypted backup, keep alias/password recovery separate, and record certificate SHA-256 through a trusted independent channel. Do not add the keystore or passwords to GitHub Actions, shell history, chat or artifacts. Use SDK zipalign -p -f 4 before apksigner sign --ks <local-keystore> --ks-key-alias <alias> --out <signed-apk> <aligned-apk>; let tools prompt. Do not sign a connected lab or install a release with real network access. Check version and cert before installing:

```sh
bash scripts/verify-offline-apk.sh <signed-apk> family.tracker.app <expected-version-code> <trusted-cert-sha256>
```

The gate requires one expected signer digest, expected package/version, nondebuggable, backup disabled, no Internet or background location permission, and emits an APK hash. CI exercises this verifier on the isolated trial using its own extracted debug certificate only as a packaging smoke check and checks wrong cert/version rejection. Independent trusted certificate pinning is required outside CI. No signed production artifact generated here. Install the verified offline APK with adb install, use adb install -r only for same signer/package and higher version; do not bypass signature mismatch or downgrade protection. Test a signed update with version increment on disposable devices before relying on it. Rollback is a reviewed newer build restoring known-good source; reinstall may erase local state, do not restore old consent or queues. No signing secrets or production configurations committed.

## Verification and next work

Local Node 22.16.0: isolated retention and usage-model checks passed; both files match their committed Git blob hashes (6d68fb7 and 229b281). Retention helper exercised with a minimal SAMPLE_MS dependency, not entire gateway. Node generated the known-answer ciphertext locally. Five added offline tests (two retention integration, one Node wire-vector, two model), expected 72 offline and 95 emulator; full suite, Android compile/vector and APK gate await CI. All five required workflows must pass. No physical Pixel test or cloud service executed.

Next 8C.11D.2: choose provider only after review, implement secure production identity and transactional persistence/cleanup against local or test infrastructure, finish encrypted Android recovery and independent review, implement separately gated connected release candidate, and run both offline physical Pixel trials. No deployment, paid billing, real GPS sharing or private signing without explicit approval.
