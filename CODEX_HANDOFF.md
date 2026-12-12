# Location Tracker handoff · 12 December 2026

## Start here

Build a private, native Android alternative to the two-person location-sharing features of Life360. The first usable milestone is for two independently consenting people to see each other's authorized, recent location, understand age and accuracy, and pause or revoke sharing reliably without excessive battery use. No public launch or paid service is assumed.

**Current milestone is a synthetic lab demonstration.** The two virtual Pixels exchange fictional samples using manual foreground controls. Real two-phone sharing, physical reliability and private deployment are still open. The user paused here and requested this handoff.

1. Open `C:\Development\Location-Tracker` on this machine. The GitHub repository is `Metachump/Location-Tracker`. Read [AGENTS.md](AGENTS.md), [PROJECT_STATUS.md](PROJECT_STATUS.md) and relevant docs before editing.
2. Run `git status -sb`, `git log -5 --oneline` and `git branch -vv`. At handoff the branch is **codex/alexandria-receipt-overlay**, based on **4612db2** (PR #22 merged into main). The overlay and handoff are local. No PR has been opened for them. A fresh clone of main will lack these commits until published. Keep the original untracked `phase52.bundle` untouched.
3. **Next review task when the user resumes** — refresh with `git fetch --no-tags origin main`, review `git diff origin/main...HEAD` and run `git diff --check origin/main...HEAD`. Check GitHub for an existing PR first. When authorized, push the feature branch, open a draft PR to main and monitor Build and test, Android synthetic emulator lab and Firebase emulator security on both push and pull_request. Verify the current head SHA. Mark ready once green. The user usually merges personally. Do not merge without explicit authorization.
4. After the user confirms merge, fetch, verify the merge, fast-forward local main and branch from it for the next small phase. Keep the status and changelog current with actual results and gaps.

## What works

| Area | State and source |
|---|---|
| Android and tracking | Native app, local foreground service, permissions and adaptive timing policies exist. Physical acceptance is incomplete. See [roadmap](docs/DEVELOPMENT_ROADMAP.md) and [tracking design](docs/TRACKING_ENGINE.md). |
| Synthetic backend | Local Firebase Auth and Firestore only. Pairing, one current receipt per publisher, idempotent retries, terminal revocation and atomic viewer challenges. See [receipt protocol](docs/SYNTHETIC_RECEIPT_EMULATOR.md). |
| Android integration | PRs #18–22 added durable delivery, elapsed-time expiry, peer challenges, recovery messaging and network tests. The v3 journal saves challenge identity and version alongside capture timing, and reads v1/v2. See [Android test steps](docs/ANDROID_SYNTHETIC_RECEIPTS.md). |
| Street maps | Offline MapLibre and reviewed public Alexandria zoom 14/15 extracts. The current branch adds **Show Alexandria receipt map** for verified receipts on zoom 15. **Show live synthetic street map** still uses the earlier sharing stream. See [overlay procedure](docs/LIVE_SYNTHETIC_STREET_MAP.md). |
| Physical tests | One Pixel 11 Pro XL had preliminary offline map benchmarks. Reverse-order repeats and a second physical Pixel remain pending. Do not infer tracking battery life from those runs. See [benchmark notes](docs/ALEXANDRIA_PIXEL_BENCHMARK.md). |

## Latest verification on this branch

- Passed 174 core checks, 15 lab unit tests, debug lab assembly and lint with zero errors and nine warnings.
- Two Tracker35 virtual Pixels with Location off passed simultaneous network loss, reconnection without replay, fresh exchange, offline peer pairing revocation, current-to-stale-to-expired transitions and independent receipt revocations. After the first publisher revoked, only the other member remained on both maps. After both revoked, neither receipt was readable by its peer.
- Checked receipt labels, server reads and accessibility descriptions after MapLibre reported a complete render and the overlay draw callback ran. Android screenshot protection produced black captures. Pixel colors, exact placement and legibility remain unverified. Keep that protection enabled.
- Full Firebase regression, physical devices, packet capture and GitHub CI were not run for this branch. Both virtual devices and the local Firebase emulators were stopped. No production changes.

## Important behavior to preserve

- In `core`, inspect `SyntheticOutbox.kt`, `ReceiptMarker.kt` and `PeerReceiptTrial.kt`. In `emulatorlab/src/main/java/family/tracker/lab`, start with `LabActivity.kt`, `ReceiptTrial.kt`, `LabClient.kt`, `PeerReceiptView.kt`, `LiveRegionalMap.kt` and `RegionalMarkerOverlay.kt`.
- A is always the local publisher, B the peer. The owner uses fictional point 3 and the guest point 2. Both users start a session, request a sample, queue an answer, send, then show the peer answer. Opening the street map consumes the same marker lists without initiating new reads or writes.
- The viewer's monotonic deadline starts before issuing a challenge. The publisher reads the challenge before capture. Firestore verifies commit ordering, not capture time. A retry must never refresh the deadline or attach an old report to a new challenge. Markers become stale at 90 seconds and expire at 120 seconds.
- Disconnection clears displayed markers. Reconnection alone does not republish. An offline revoke clears the local queue, but the peer may read the last receipt until expiry or server confirmation. Reopen the same pairing and tap **Revoke receipt session** again. A terminal session needs a fresh pairing. A denied read alone does not establish expiry.

## Local setup

PowerShell 7 on the Windows host has a local helper. The sandbox profile may lack the SDK, Gradle cache and Git credential manager. Use the configured host tools with normal permission handling. Do not commit local binaries or archives.

```powershell
$tools = "$env:LOCALAPPDATA\LocationTrackerTools"
. "$tools\AndroidEnv.ps1"
gradle --offline :core:check :emulatorlab:testDebugUnitTest :emulatorlab:assembleDebug :emulatorlab:lintDebug
```

The helper selects JDK 17, Gradle 8.11.1 and the Android SDK. In a separate shell for Firebase, use the installed Node 22 and JDK 21.

```powershell
$tools = "$env:LOCALAPPDATA\LocationTrackerTools"
$env:JAVA_HOME = "$tools\jdk-21.0.13.1+2"
$env:Path = "$env:JAVA_HOME\bin;$tools\node-v22.24.0-win-x64;$env:Path"
Set-Location firebase
npm test
npm run test:emulator
# For interactive Android testing after the suite exits
npx --yes firebase-tools@15.4.0 emulators:start --only auth,firestore --project demo-family-tracker
```

Use two read-only copies of the Tracker35 AVD on free ports 5554 and 5556. Start each in its own Android shell, changing the port for the second. Verify the serial and disable Location on each **virtual device only** before launching the lab.

```powershell
emulator -avd Tracker35 -no-window -no-audio -no-snapshot -read-only -port 5554 -gpu swiftshader_indirect
```

After both have booted, run the following in a separate Android shell at the repo root.

```powershell
foreach ($device in 'emulator-5554','emulator-5556') {
    if ((adb -s $device emu avd name | Select-Object -First 1).Trim() -ne 'Tracker35') { throw 'Check AVD' }
    adb -s $device shell cmd location set-location-enabled false
    if ((adb -s $device shell cmd location is-location-enabled).Trim() -ne 'false') { throw 'Check Location' }
    adb -s $device install -r emulatorlab/build/outputs/apk/debug/emulatorlab-debug.apk
    ./scripts/install-monaco.ps1 -Region Alexandria15 -Serial $device
    adb -s $device shell am start -n family.tracker.lab/.LabActivity
}
```

The installer checks the pinned archive at `.gradle/alexandria/alexandria-z15.pmtiles`. It is local and ignored. The app uses the emulator host alias to reach loopback Auth (9099) and Firestore (8080). Use new synthetic accounts ending in `@example.test`. Follow the linked test procedures. Temporary UI automation under ignored `build/` is machine-specific and disposable. Do not rely on it being present. Shut down the two disposable AVDs and demo services after testing.

## Later work and boundaries

Suggested next engineering step after review is to test switching between map sources, background/return, rapid sign-out, delayed callbacks and missing-archive fallback. Verify no receipt appears on the older stream, no stale marker returns, and geographic fallback remains usable. Inspect network traffic separately. Plan physical acceptance with the user before any real sharing. Geofence alerts, history, extended two-device battery/latency testing and private signed deployment remain later roadmap items.

Keep Location off in the simulator. Never collect or transmit real locations without each user's explicit opt-in, visible controls and tested authorization. Keep real coordinates, traces, credentials and signing keys out of source, fixtures, logs, CI and Git. Preserve screenshot protection, Android permissions and force-stop/battery restrictions. Do not deploy Firebase rules or enable billing without explicit approval. Keep backend work on the demo project.
