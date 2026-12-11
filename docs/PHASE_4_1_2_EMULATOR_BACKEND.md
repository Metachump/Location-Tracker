# Phase 4.1–4.2 — Emulator-only backend foundation and mutual pairing

Candidate v0.4.0-alpha.1. The user reported Phase 3 recovery, CI and merge succeeded; authenticated GitHub access is unavailable. Verify the actual source and test count on remote main before applying this package.

## Scope and safety boundary

This package adds a Node 22 REST client, demo Firebase configuration, Firestore rules, synthetic pairing demo, offline checks and emulator integration tests. It deliberately does NOT change Android source, dependencies, manifest, permissions, existing CI or the tracking engine. The Android APK still has no direct Internet permission and cannot share location. No cloud SDK, user sign-in UI, token storage, real GPS upload, production credentials, project creation, rule deployment, notification, billing or persistent history is implemented. The client accepts only synthetic example.test emails and fixed loopback ports; the project ID is demo-family-tracker. Emulators are not production security boundaries; never expose or forward these ports publicly or use real data. No Firebase login is needed. No deployment command is included.

## Schema and pairing protocol

`groups/{randomGroupId}` has exactly four fields: ownerUid, inviteeUid, status (pending/active/revoked), createdAt (server time). The owner needs the invitee's exact Auth UID (shared voluntarily out of band). The owner creates a random ID and pending invitation, gives the ID to the intended invitee, who independently signs in and accepts within 24 hours. Merely knowing the ID does not authorize an outsider. Each party can revoke; revocation is terminal. Neither may change the identities, creation timestamp or add fields. No list queries; the two participants can still read the minimal revoked metadata to verify status. All other paths and location fields are denied. No account profiles, collection of location coordinates or access to actual GPS data. Expired metadata is retained for this disposable emulator; cleanup and account deletion are deferred. Rules enforce exactly two distinct members per group, not a global one-group-per-account limit. A production invite delivery/discovery UX, membership abuse controls, account verification and lifecycle policy are future work. A pending group is not permission to share location; pairing is distinct from explicit device-side sharing consent.

## Run in Codespaces or CI

Node 22+ and Java 21 required for the pinned Firebase CLI 15.4.0. From repository root:

```bash
cd firebase
npm test
npm run test:emulator
npm run demo
```

The latter two commands download CLI/emulator dependencies on first use, start local Auth + Firestore, run and shut down. They use demo project only. The integration suite uses actual emulator Auth ID tokens (no production credentials). Only the expired-invitation fixture uses the local emulator's privileged `owner` token to seed synthetic data; all authorization checks use normal Auth identities or no token. Never use a privileged token in the app. The tests check actual rule denial codes, not just client rejection. The demo creates fresh synthetic accounts and prints statuses only. The separate GitHub Actions workflow `Firebase emulator security` runs all three scripts. Existing Android `Build and test` remains unchanged. No lockfile needed for the dependency-free Node client; the CLI version is pinned but its transitive dependencies are resolved by npm, so lock/pin the toolchain before production hardening.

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
