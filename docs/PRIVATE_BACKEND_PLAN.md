# 8C · Proposed private sharing design

**Planning only.** Keep the trial offline and the lab fictional. No provider selection, real accounts, billing, rule deployment or sharing is authorized by this plan.

## First connected milestone

Evaluate Firebase Auth and Firestore against the existing emulator tests. Start with one current report per participant and no history. Keep the lab's testShares, testOutbox and testChallenges isolated. Never switch the lab endpoint to production.

| Transition | Proposed behavior | Required synthetic evidence |
|---|---|---|
| Pair | Authenticate two distinct identities. Bind a short-lived single-use invitation to the intended recipient. Require explicit acceptance. Sharing starts off. | Reject expired, replayed, self and third-party invitations, including concurrent claims. |
| Start | Require separate opt-in per publisher and a visible stop control. Bind each session to its authenticated owner and current pair generation. | Deny impersonation, access before acceptance and writes by a stopped session. |
| Publish | Serialize policy events using elapsed time. Persist session changes and queued report atomically. Keep capture and server receipt times distinct. | Duplicate retries have one effect. Reject reordered reports and old generations after reconnect. |
| Lose connectivity | Mark disconnected immediately. Show last update age while permitted. Hide expired data. | A cached or delayed report cannot become live just because it arrived late. |
| Stop or unpair | Stop local collection and discard pending positions immediately. Persist revocation ahead of retries. Show pending until server confirmation. Invalidate old sessions and clear peer state on confirmation. | Race offline Stop against reconnect. Verify no queued position uploads, no further authorized reads after revocation and bounded visibility while disconnected. |
| Replace phone | Require reauthentication, invalidate previous device access and obtain fresh consent. | A replaced phone cannot resume using an old queue or invitation. |

Before live testing, decide whether the service may read coordinates or needs end-to-end encryption. Document key storage, recovery, rotation, deletion and device loss. Define server expiry, actual deletion timing and cache cleanup separately. Exclude sensitive payloads from logs, analytics and backups. Review access rules and deletion tests before requesting deployment approval.

## Usage and freshness

Run `node firebase/usage-report.mjs` from the repository root with Node 24. The mixed day assumes each phone walks 60 minutes at 30-second intervals, drives 60 minutes at 15-second intervals and stays still for 22 hours. Each phone receives every peer update and starts its listener four times unless indicated.

| Scenario | Daily reads | Daily writes |
|---|---:|---:|
| Mixed, stationary every minute | 16,816 | 3,360 |
| Mixed, every 10 minutes while still | 4,936 | 984 |
| Mixed, every 15 minutes while still | 4,496 | 896 |
| Mixed, 10 minutes while still, 100 starts each | 5,320 | 984 |
| Driving cadence all day | 57,616 | 11,520 |

The [Firestore pricing table](https://firebase.google.com/docs/firestore/pricing) lists 50,000 daily reads and 20,000 daily writes for an eligible free database. Continuous driving exceeds the read allowance in this model. These estimates omit other account activity, denied requests, group changes, storage, deletes, transfer, authentication and maps. Measure bytes in both directions and actual reconnect and rule reads before projecting cost. Keep billing off. Propose usage warnings at 70% and 90% and test graceful degradation on quota failure. Preserve local Stop and prioritize revocation.

**Resolve freshness first.** The lab marks reports stale at 90 seconds and expires them at 120 seconds. A ten-minute stationary cadence leaves eight minutes with no visible point under that policy. Test a clearly labeled last-known stationary state with an explicit age and bounded expiry against the existing behavior. Never extend live status solely because the last report said stationary. Simulate movement immediately after a still report, missed wakeup, lost connection and offline revocation before choosing a cadence.

Next implementation should use fictional events to test those boundaries, including the exact stale and expiry instants. Review the two [physical trials](PIXEL_FIELD_CHECK.md) before tuning. Real exchange requires tested authorization, approved deployment and independent consent.
