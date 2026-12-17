# 8C.11B · Interactive connected synthetic mode

Update: [Android encrypted sharing](ANDROID_ENCRYPTED_SHARING.md) now supersedes the original plaintext interactive flow below. Both endpoints must offer and independently confirm fingerprints before Start. Android 13+ required. The original setup and constraints remain applicable; old plaintext runs must be replaced.

This is an interactive **debug-emulator-only** screen in the existing emulator lab, not the offline Pixel trial or a production app. PR #63 merged at 1e5857e; all five workflows passed on ec9cc59. No real accounts, coordinates, GPS access, new permissions, production endpoint, cloud deployment, billing or signing changes.

## Try the interactive screen

Use two disposable Android emulators, the existing debug lab APK, and a local host with Node 22+ (CI uses 24). Ensure both emulators have Location off. From the repository root, create a private disposable directory and run the existing bridge; these are commands for a local development machine, not deployment.

```sh
work=$(mktemp -d)
chmod 700 "$work"
node -e "process.stdout.write(require('node:crypto').randomBytes(16).toString('hex'))" > "$work/run-id"
node firebase/gateway/ci-bridge.mjs "$work"
```

In a second terminal on the same machine, privately read the generated run-id, alice and bob files from that directory. Never share or commit these values, screenshots or logs. The bridge binds to host loopback port 8787, and the emulator connects only to 10.0.2.2:8787. Start the bridge immediately before enrollment: credentials expire after five minutes and initial enrollment requires authentication less than 60 seconds old. If you miss that window, end the disposable bridge and begin a fresh run with new identifiers; there is no production credential refresh flow.

1. Launch the existing Synthetic Lab on each emulator and select **Open connected synthetic gateway**.
2. Enter alice on one and bob on the other, the same run ID, and the corresponding disposable credential. Select **Enroll new synthetic device** once per role/run. Both devices must enroll before either invites. For a reopened screen with the same bridge and enrolled key, enter the same values and choose **Reconnect enrolled device** instead.
3. Invite the partner on one screen, wait for the other screen to show the pending invitation, and explicitly accept on the invited screen. Sharing stays off on both.
4. Independently select **Start fictional sharing** and a motion mode. The foreground loop generates fictional slots and sends signed reports at five-second moving targets or 60/75-second stationary targets. Confirmed local and peer reports appear on the actual shared family map. The status and map age update while visible.
5. Use **Stop fictional sharing** or the map's Pause control. Local consent and markers clear immediately, then the serialized worker retires the exact durable scope. Pending Stop is reconciled on foreground polling. **Retry pending Stop** explicitly retries; **Unpair (online confirmation required)** separately retires the pair. Leaving the screen also requests Stop. Never assume remote Stop or unpair succeeded without confirmation. If a Start is ambiguous and a lower server session remains, sharing stays fenced until explicit unpair.
6. Finish both sessions and stop the disposable host bridge with Ctrl-C. Delete its temporary directory and clear the disposable emulator app data or discard the emulators to remove the run-specific key aliases and journal files. Do not run this bridge on a public interface or a real phone.

## Implementation boundaries

- Non-exported InteractiveGatewayActivity is reachable from the existing lab. Runtime checks require an emulator and Location off. No additions to the permission set, app module, legacy Firebase data path, or release variants.
- InteractiveGateway uses the existing signed challenge/execute contract with an AndroidKeyStore P-256 key. Credential entry is masked, excluded from view-state and autofill, cleared after submission, and held only in memory; no real identity provider, persistent credentials, enrollment attestation, device replacement screen or key migration.
- InteractiveSharing owns the journal, outbox, consent and map on one shared serialized worker. A retirement scope is persisted before network Start. Reopen never interprets the scope as consent; it retires the local queue and reconciles signed server status/Stop. A confirmed mismatched or revoked pair/session can retire the old local scope. A lower server session after an ambiguous Start requires explicit unpair rather than unsafe reuse. A local outbox without its matching scope fails closed. A network or authorization failure discards the report and ends local consent rather than silently retrying publication. Stop is available while a request is in flight; an already dispatched publication can still commit before server Stop. Unpair requires online confirmation and is not a durable independent offline group-level operation.
- Existing LabReportSchedule, SyntheticOutbox, LabReplayCheckpoint, LabMap and PairedFamilyMap are reused. Peer reads and status poll on a five-second foreground floor, and UI age updates once per second, stale at 90 and hidden by 120 seconds. Duplicate peer reports cannot restore a cleared marker or extend the original lease. On observed error or lifecycle departure, clear visible markers. Foreground polling is not an accepted production transport or cost estimate. There is no background location service or real location collection.
- The existing 8C.11A instrumentation transport and retirement journal are separate from the interactive variants; shared abstraction/refactoring, actual radio loss, crash windows between local files, ambiguous Start recovery, both-role interruptions, and durable independent offline unpair remain open. The interactive screen has no production replacement or sign-in recovery workflow.

## Automated acceptance

The existing Paired family exchange workflow also launches a fresh bridge and two disposable emulator UI sessions via scripts/interactive-gateway-trial.sh. It drives the actual enrollment/invite/accept/Start/Stop/unpair buttons and asserts both map markers, peer disappearance after the other publisher stops, both confirmed local stops and revoked pairing. The existing scripted 8C.11A force-stop exercise stays in the workflow. Location stays off. The interactive smoke checks native status/map projection labels, not pixel-perfect rendering, actual radio loss or physical-device recovery.

Require all five workflows on the final PR head, including `interactive_gateway=PASS both Android emulators`. Expected Node and Firebase emulator counts remain 60 and 95; no new Node checks. New Android compile and instrumentation have not been executed locally. Production readiness remains blocked on real identity and key recovery, reviewed encryption and key verification, hosting/cost, transactional storage, retention, signing/rollback, and physical Pixel acceptance. No deployment or real-data authorization implied.

Next: 8C.11C, end-to-end encryption proof and peer-key verification; review outstanding integration recovery gates before private deployment.
