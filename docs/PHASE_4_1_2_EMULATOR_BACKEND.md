# Phase 4.1–4.2 — Emulator-only backend foundation and mutual pairing

Candidate v0.4.0-alpha.1. The user reported Phase 3 recovery, CI and merge succeeded; authenticated GitHub access is unavailable. Verify the actual source and test count on remote main before applying this package.

## Scope and safety boundary

This package adds a Node 22 REST client, demo Firebase configuration, Firestore rules, synthetic pairing demo, offline checks and emulator integration tests. It deliberately does NOT change Android source, dependencies, manifest, permissions, existing CI or the tracking engine. The Android APK still has no direct Internet permission and cannot share location. No cloud SDK, user sign-in UI, token storage, real GPS upload, production credentials, project creation, rule deployment, notification, billing or persistent history is implemented. The client accepts only synthetic example.test emails and fixed loopback ports; the project ID is demo-family-tracker. Emulators are not production security boundaries; never expose or forward these ports publicly or use real data. No Firebase login is needed. No deployment command is included.

## Schema and pairing protocol

`groups/{randomGroupId}` has exactly four fields: ownerUid, inviteeUid, status (pending/active/revoked), createdAt (server time). The owner needs the invitee's exact Auth UID (shared voluntarily out of band). The owner creates a random ID and pending invitation, gives the ID to the intended invitee, who independently signs in and accepts within 24 hours. Merely knowing the ID does not authorize an outsider. Each party can revoke; revocation is terminal. Neither may change the identities, creation timestamp or add fields. No list queries; the two participants can still read the minimal revoked metadata to verify status. All other paths and location fields are denied. No account profiles, collection of location coordinates or access to actual GPS data. Expired metadata is retained for this disposable emulator; cleanup and account deletion are deferred. Rules enforce exactly two distinct members per group, not a global one-group-per-account limit. A production invite delivery/discovery UX, membership abuse controls, account verification and lifecycle policy are future work. A pending group is not permission to share location; pairing is distinct from explicit device-side sharing consent.

## Run in Codespaces or CI

Use Node 24 and Java 25 to match CI. From the repository root run

```bash
cd firebase
npm ci --ignore-scripts --no-audit --no-fund
npm audit --include=dev --audit-level=moderate
npm test
npm run test:emulator
npm run demo
```

The latter two commands use the locked CLI, download emulator binaries on first use, start local Auth + Firestore, run and shut down. They use demo project only. The integration suite uses actual emulator Auth ID tokens (no production credentials). Only the expired-invitation fixture uses the local emulator's privileged `owner` token to seed synthetic data; all authorization checks use normal Auth identities or no token. Never use a privileged token in the app. The tests check actual rule denial codes, not just client rejection. The demo creates fresh synthetic accounts and prints statuses only. The separate GitHub Actions workflow `Firebase emulator security` runs all three scripts. Existing Android `Build and test` remains unchanged. Both emulator workflows use the same firebase/package-lock.json. The CLI is a development dependency only. The offline Node checks still run without installing the CLI.

## Acceptance gates

- Remote main contains Phase 3 source, not an unapplied patch. Existing Android CI must report 70 checks, successful compile/lint and APK.
- Offline Node checks: 10/10. Emulator integration checks: 27/27; actual rules parsing and Auth/Firestore execution required. Demo status sequence pending, pending, active, revoked. All must be green before merge.
- Inspect the commit diff: only new backend, separate workflow, documentation and status updates. No Android source, no existing workflow changes and no credentials or coordinates.
- Emulator security tests not executed in the authoring environment because package registry DNS is unavailable. Full Android CI not run here. Device validation remains pending.

## Next phase 4.3

Implement a debug-only Android emulator adapter and explicit account/pairing UI, then synthetic current-location synchronization and server-side sharing consent rules, session generation/revocation and bounded offline semantics. Keep production endpoints and actual location upload disabled. Decide on secure credential storage, invitation verification, membership discovery, session/epoch replay protection, stale/offline revocation, server timestamps and read/listener costs. Phase 4.4 adds adversarial tests and approval gate. Do not deploy or connect to real resources until separately authorized and validated.

## Reference
- https://firebase.google.com/docs/emulator-suite/connect_auth
- https://firebase.google.com/docs/emulator-suite/connect_firestore
- https://firebase.google.com/docs/firestore/security/test-rules-emulator
- https://firebase.google.com/docs/reference/rest/auth
- https://firebase.google.com/docs/firestore/reference/rest/v1/Write

## Toolchain maintenance

The December 2026 update pins firebase-tools 15.39.0. Four major-version overrides cover vulnerable dependency ranges. They select tar 8.1.8, glob 14.0.9, uuid 11.1.1 and @opentelemetry/core 2.8.0. They apply only to the older ranges listed in package.json. These choices are tested for the demo emulator commands used here. Do not assume compatibility with other CLI commands. Review each override during CLI upgrades and remove it when the upstream tree is patched. Regenerate the lockfile with npm install --package-lock-only --ignore-scripts, then run the clean install, audit and tests above and the paired Android workflow.

The audit includes development packages and fails at moderate severity or higher. It runs on pushes, pull requests and Mondays at 11:17 UTC. Dependabot is configured to propose weekly npm updates after merge. Review the lockfile, advisories and CI results before merging. No automatic merges are configured.

Two upstream deprecations remain. exegesis requires json-ptr and fetch-blob requires node-domexception. Use npm explain for each package to check current dependency paths. Do not suppress install warnings. The audit covers known npm advisories and does not assess Android dependencies or downloaded emulator binaries.
