# Location Tracker handoff · 14 December 2026

## Start here

Build a private, native Android alternative to the two-person location-sharing features of Life360. The first usable milestone is for two independently consenting people to see each other's authorized, recent location, understand age and accuracy, and pause or revoke sharing reliably without excessive battery use. No public launch or paid service is assumed.

**Current milestone is a synthetic lab demonstration.** The two virtual Pixels exchange fictional samples using manual foreground controls. Real two-phone sharing, physical reliability and private deployment are still open.

## Continue on another computer

1. In VS Code, clone the private repository `https://github.com/Metachump/Location-Tracker.git` and open its root. PR #27 merged at `a4daa1b`. Until the benchmark review merges, run `git fetch origin` and `git switch codex/pixel-benchmark-repeat` to get the repeat measurements in `67d33e4` and this handoff. After merge, use an updated main.
2. Check `git status -sb` and `git log -5 --oneline`. Read [AGENTS.md](AGENTS.md), [PROJECT_STATUS.md](PROJECT_STATUS.md), [CHANGELOG.md](CHANGELOG.md) and the relevant docs. Keep the original untracked `phase52.bundle` private and untouched.
3. Use GitHub Actions for builds on a machine with only VS Code and Git. The Windows setup below is specific to the original computer. SDKs, emulator images, offline archives and local helpers do not transfer with Git.
4. Check Build and test, Android synthetic emulator lab and Firebase emulator security for the current review commit. The user merges personally. After merge, update main with a fast-forward and start a new feature branch for the next phase.

## Next measurements

With Location off, unplug the Pixel 11 Pro XL. Tap **Run 5-minute unplugged workload** with Alexandria 14 first, let the phone cool, then repeat with Alexandria 15. Keep brightness fixed and the app visible. Record charge delta in µAh and process memory (PSS) for each run, then restore the original Location setting. The earlier 15-first comparison reported 20,000 µAh for each archive.

Add the readings to the [benchmark notes](docs/ALEXANDRIA_PIXEL_BENCHMARK.md) and update status and changelog. Repeat on a second Pixel before choosing a map. These workloads measure offline rendering only.

## What works

| Area | State and source |
|---|---|
| Android and tracking | Native app, local foreground service, permissions and adaptive timing policies exist. Physical acceptance is incomplete. See [roadmap](docs/DEVELOPMENT_ROADMAP.md) and [tracking design](docs/TRACKING_ENGINE.md). |
| Synthetic backend | Local Firebase Auth and Firestore only. Pairing, one current receipt per publisher, idempotent retries, terminal revocation and atomic viewer challenges. See [receipt protocol](docs/SYNTHETIC_RECEIPT_EMULATOR.md). |
| Android integration | PRs #18–22 added durable delivery, elapsed-time expiry, peer challenges, recovery messaging and network tests. The v3 journal saves challenge identity and version alongside capture timing, and reads v1/v2. See [Android test steps](docs/ANDROID_SYNTHETIC_RECEIPTS.md). |
| Street maps | Offline MapLibre and reviewed public Alexandria zoom 14/15 extracts. PRs #23–24 added **Show Alexandria receipt map** for verified receipts on zoom 15. **Show live synthetic street map** still uses the earlier sharing stream. See [overlay procedure](docs/LIVE_SYNTHETIC_STREET_MAP.md). |
| Physical tests | Both cold-start orders completed on a Pixel 11 Pro XL. The 14-first battery run and second phone remain pending. Do not infer tracking battery life from those runs. See [benchmark notes](docs/ALEXANDRIA_PIXEL_BENCHMARK.md). |

## Verification by phase

- The benchmark repeat passed 174 core checks, debug assembly, lint (zero errors, 46 warnings), archive hash and packaged permission checks, invalid zoom rejection, 12 emulator launches and six physical launches. Location was off during testing and restored on the phone. Median render times were 240 ms at zoom 14 and 291 ms at zoom 15. Build equivalence across sessions is uncertain.
- PRs #25–27 covered outages and authentication renewal. In a 62-minute combined trial both synthetic clients renewed after offline token expiry, stayed paused until explicit restart and signed out. Both reproduced the 129-byte inbound residual. Packet attribution, the 12-byte renewal shift and exclusive routing remain open. See the [network audit](docs/LAB_EGRESS.md).
- Earlier lab validation passed 18 Android lab tests and 27 offline Node tests. The physical benchmark did not exercise the tracker or Firebase.
- Two Tracker35 virtual Pixels with Location off passed simultaneous network loss, reconnection without replay, fresh exchange, offline peer pairing revocation, current-to-stale-to-expired transitions and independent receipt revocations. After the first publisher revoked, only the other member remained on both maps. After both revoked, neither receipt was readable by its peer.
- Checked receipt labels, server reads and accessibility descriptions after MapLibre reported a complete render and the overlay draw callback ran. Android screenshot protection produced black captures. Pixel colors, exact placement and legibility remain unverified. Keep that protection enabled.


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

Map lifecycle, fallback and network testing are documented in [project status](PROJECT_STATUS.md). Plan physical acceptance with the user before any real sharing. Geofence alerts, history, extended two-device battery/latency testing and private signed deployment remain later roadmap items.

Keep Location off in the simulator. Never collect or transmit real locations without each user's explicit opt-in, visible controls and tested authorization. Keep real coordinates, traces, credentials and signing keys out of source, fixtures, logs, CI and Git. Preserve screenshot protection, Android permissions and force-stop/battery restrictions. Do not deploy Firebase rules or enable billing without explicit approval. Keep backend work on the demo project.
