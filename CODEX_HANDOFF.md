# Location Tracker handoff · Pixel trial · 14 December 2026

**Next step — test local tracking independently on both physical Pixels.** [PR #42](https://github.com/Metachump/Location-Tracker/pull/42) merged into [main at 4bb74d3](https://github.com/Metachump/Location-Tracker/commit/4bb74d369e730b2c8b79de602618d05347abe605). The Android 35 emulators demonstrated two-way exchange using fictional reports. Real phone-to-phone location sharing remains disabled. No physical trial readings were supplied at this checkpoint.

Build a private, native Android alternative to the two-person location-sharing features of Life360. The first usable milestone is for two independently consenting people to see each other's authorized, recent location, understand age and accuracy, and pause or revoke sharing reliably without excessive battery use. No public launch or paid service is assumed.

## Resume in a new chat

> Continue Metachump/Location-Tracker from the merged Pixel local trial, PR #42. Verify current main, open PRs and CI. Read AGENTS.md, CODEX_HANDOFF.md, PROJECT_STATUS.md, CHANGELOG.md and docs/PIXEL_LOCAL_TRIAL.md. Check for newer physical results before repeating tests. If results are available, compare both phones, identify reproducible issues and propose a small fix with acceptance checks. If they are missing, help run the local trial first. Keep real sharing off and all Firebase work on demo-family-tracker. Use a feature branch and leave merging to me.

## Choose the right build

| Build | Use it for | Data boundary |
|---|---|---|
| **Pixel Trial** · `family.tracker.app.pixeltrial` | The next physical test. Opens Local sensor check directly. | Consented local fused location and motion only. No Internet or background-location permission. A visible foreground service can run with screen off. |
| **Family Tracker** · `family.tracker.app` | Offline Map, Places, History and Settings. Local diagnostics are separate. | Fictional family preview. No phone pairing. |
| **Synthetic lab** · `family.tracker.lab` | Two disposable Android emulators with Location off. | Fictional points via demo Firebase Auth and Firestore. Never install this build for the physical trial. |

## Install and measure

[Download the tested Pixel trial ZIP](https://github.com/Metachump/Location-Tracker/actions/runs/49361984539/artifacts/16795273891) while signed into GitHub. It expires **28 December 2026 at 18:40 UTC**. [Build log and artifacts](https://github.com/Metachump/Location-Tracker/actions/runs/49361984539) · [Full installation and stop checks](docs/PIXEL_LOCAL_TRIAL.md).

The SHA-256 of the extracted **Pixel-Local-Trial.apk** from this run is `2f9d802e58599a97c58bcf9cf73130c3a6f0af6da2d01b87ae7adef4751bdf7a`. This hash applies only to that APK. After expiry, use a successful [Build and test run](https://github.com/Metachump/Location-Tracker/actions/workflows/ci.yml) containing the trial. Verify that run's checksum and use its same APK on both phones. A new runner signing certificate can require uninstalling the previous trial first. Do not uninstall the normal preview app.

1. Extract the ZIP on Windows. Run `Get-FileHash -Algorithm SHA256 .\Pixel-Local-Trial.apk`. Check against the packaging log and SHA256SUMS.txt. Stop on a mismatch. Transfer only the APK over USB and open it in Files. Restore prior install permissions afterward. Keep Play Protect and normal battery restrictions enabled.
2. Each person chooses whether to participate. Verify a denied request leaves collection off. If proceeding, grant precise location while using the app, physical activity and notifications. Enable device Location for this physical test. Confirm that granting access alone starts nothing.
3. Choose Balanced, consent and tap **Start local tracking**. Verify the ongoing notification. Test **Stop** from the notification and **Pause / stop and clear** from the app in separate sessions. Confirm the screen clears, the notification disappears and reopening stays stopped. If a stop control fails, end the trial, revoke access and investigate before continuing.
4. Start a fresh unplugged run. In a safe outdoor location record the first accepted fused fix and accuracy. Note if no fix arrives within two minutes. Try ten minutes stationary with screen off, then five minutes walking. Review the phone only while stationary. **Record readings before stopping.** Never supply coordinates, routes, account details or raw device logs.

| Measurement | Pixel A | Pixel B |
|---|---|---|
| Android version and preset | | |
| Notification visible and both stop controls work | | |
| First accepted fix, seconds | | |
| Accuracy and fix age, meters and seconds | | |
| Stationary and walking mode, target seconds | | |
| Accepted and rejected sample counts | | |
| Session duration, minutes | | |
| Battery start and end, percent | | |
| Observed whole-phone charge change, µAh | | |
| Cleared on stop and stayed stopped on reopen | | |

Charge readings cover the entire phone. Zero can mean a coarse counter. Missing or increasing counter values do not establish zero use. Discard a run if the phone was connected to power, even briefly. Use a same-duration idle baseline for context. The trial does not save measurements or reconstruct a route. Preferences can remain on the phone.

Stop, confirm the notification disappears and restore prior settings. The reported fix may use multiple location sources. For timing, use the first accepted fix after session start. Compare like-for-like presets and durations. Repeat unexpected results before attributing a difference to a phone. Prioritize any collection without consent, failure to stop, or remaining data after stop. Then investigate missed motion changes, stale fixes and battery drain. Record only approved, non-location summaries in the project.

## Verification at PR #42

All five checks passed on [3339f33](https://github.com/Metachump/Location-Tracker/commit/3339f3348797e7f72b24836c9c15f53c450cd067), the reviewed build before merge.

| Workflow | Evidence |
|---|---|
| [Build and test](https://github.com/Metachump/Location-Tracker/actions/runs/49361984539) | 241 core checks, Android lint, signature, trial identity and packaged permission checks passed. |
| [Family preview UI](https://github.com/Metachump/Location-Tracker/actions/runs/49361984733) | Six Compose tests plus trial launch with Location off and no automatic tracking service. |
| [Android synthetic emulator lab](https://github.com/Metachump/Location-Tracker/actions/runs/49361984639) | Lab build and checks passed. |
| [Firebase emulator security](https://github.com/Metachump/Location-Tracker/actions/runs/49361984651) | Locked toolchain, audit, offline and emulator checks, and pairing demo passed. |
| [Paired family exchange](https://github.com/Metachump/Location-Tracker/actions/runs/49361984693) | Two virtual phones exchanged fictional reports, showed activity and cleared it after pause. |

The UI suite checks the permission gate on an emulator. It cannot verify physical sensor accuracy, notification delivery, screen-off reliability, battery use or TalkBack on either Pixel.

## Changes since the benchmark handoff

- **PRs #30–38** added adaptive navigation, member cards, freshness and battery indicators, movement playback, editable places, trip replay, alert controls and UI automation.
- **PRs #39–40** connected the shared cards and route diagram to the confirmed peer stream in the lab. A is local and B is the peer. While local sharing is enabled, consecutive confirmed peer reports drive activity. Gaps restart observation. Keep up to 24 reports and 12 alerts in foreground memory. Pausing, lost access, staleness or backgrounding clears activity. Clock-skew verification hides the panel and allows continuity only on matching confirmation within four seconds. See [paired trials](docs/LIVE_SYNTHETIC_STREET_MAP.md).
- **PR #41** pinned Firebase CLI 15.39.0 and added a lockfile, four scoped dependency overrides, weekly audits and Dependabot configuration. The audit found zero known npm vulnerabilities at that checkpoint. Two transitive deprecations remain for `json-ptr` and `node-domexception`. Recheck the overrides during upgrades. See [backend setup](docs/PHASE_4_1_2_EMULATOR_BACKEND.md).
- **PR #42** added the isolated trial. In `app/src/main/java/family/tracker/app`, inspect MainActivity, NativeTrackingScreen, TrackingAccess, LocalTrackingService and TrackingStatus. In `core/src/main/kotlin/family/tracker/core`, inspect LocalTrialStats and LocalSession. The map build and the trial use separate app IDs.

## Continue on another computer

Clone [the private repository](https://github.com/Metachump/Location-Tracker) if needed. In an existing checkout inspect local changes first. Keep the original untracked `phase52.bundle` private and untouched. If clean, update main with a fast-forward and branch from the updated tip for any new code. The user merges PRs personally.

```powershell
git status -sb
git fetch origin
git log -5 --oneline origin/main
git switch main
git pull --ff-only origin main
```

Read [AGENTS.md](AGENTS.md), [project status](PROJECT_STATUS.md), [changelog](CHANGELOG.md), [roadmap](docs/DEVELOPMENT_ROADMAP.md) and [tracking policy](docs/TRACKING_ENGINE.md). Check for changes since this checkpoint. Use GitHub Actions if the local machine has only VS Code and Git. SDKs, AVDs, ignored archives, credentials and helper scripts do not transfer with Git.

### Android shell

Use JDK 17, Gradle 8.11.1 and Android SDK 35. The original Windows host used this optional PowerShell 7 helper.

```powershell
$helper = "$env:LOCALAPPDATA\LocationTrackerTools\AndroidEnv.ps1"
if (Test-Path $helper) { . $helper }
gradle --no-daemon :core:check :app:assembleDebug :app:assemblePixelTrial :app:lintDebug :app:lintPixelTrial
gradle --no-daemon :emulatorlab:testDebugUnitTest :emulatorlab:assembleDebug :emulatorlab:lintDebug
```

### Firebase shell

Use a separate shell with Node 24 and Java 25 to match CI. From the repository root run the following. No production credentials are needed.

```powershell
Set-Location firebase
npm ci --ignore-scripts --no-audit --no-fund
npm audit --include=dev --audit-level=moderate
npm test
npm run test:emulator
npm run demo
# Optional interactive session after the suites exit
.\node_modules\.bin\firebase.cmd emulators:start --only auth,firestore --project demo-family-tracker
```

### Optional two-emulator setup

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
    # Optional for the street map only, after verifying the archive
    # ./scripts/install-monaco.ps1 -Region Alexandria15 -Serial $device
    adb -s $device shell am start -n family.tracker.lab/.LabActivity
}
```

The installer checks the pinned archive at `.gradle/alexandria/alexandria-z15.pmtiles`. It is local and ignored. The app uses the emulator host alias to reach loopback Auth (9099) and Firestore (8080). Use new synthetic accounts ending in `@example.test`. Follow the linked test procedures. Temporary UI automation under ignored `build/` is machine-specific and disposable. Do not rely on it being present. Shut down the two disposable AVDs and demo services after testing.

## Earlier validation and open work

| Area | State and source |
|---|---|
| Android and tracking | Native app, local foreground service, permissions and adaptive timing policies exist. Physical acceptance is incomplete. See [roadmap](docs/DEVELOPMENT_ROADMAP.md) and [tracking design](docs/TRACKING_ENGINE.md). |
| Synthetic backend | Local Firebase Auth and Firestore only. Pairing, one current receipt per publisher, idempotent retries, terminal revocation and atomic viewer challenges. See [receipt protocol](docs/SYNTHETIC_RECEIPT_EMULATOR.md). |
| Android integration | PRs #18–22 added durable delivery, elapsed-time expiry, peer challenges, recovery messaging and network tests. The v3 journal saves challenge identity and version alongside capture timing, and reads v1/v2. See [Android test steps](docs/ANDROID_SYNTHETIC_RECEIPTS.md). |
| Street maps | Offline MapLibre and reviewed public Alexandria zoom 14/15 extracts. PRs #23–24 added **Show Alexandria receipt map** for verified receipts on zoom 15. **Show live synthetic street map** still uses the earlier sharing stream. See [overlay procedure](docs/LIVE_SYNTHETIC_STREET_MAP.md). |
| Physical tests | Both cold-start orders completed on a Pixel 11 Pro XL. Two unplugged pairs are recorded. Repeat both orders on a second Pixel before selecting an archive. Do not infer tracking battery life from those runs. See [benchmark notes](docs/ALEXANDRIA_PIXEL_BENCHMARK.md). |

### Separate map benchmark

The user confirmed the Pixel 11 Pro XL repeat ran zoom 14 first, then zoom 15. Repeat both orders on a second Pixel before selecting an archive.

Use the same benchmark APK and archives. With Location off and the phone unplugged, run the five-minute workload in both orders (14 then 15, and 15 then 14). Keep brightness fixed and the app visible, allow cooling between runs, and record order, charge delta and end-of-run PSS in the [benchmark notes](docs/ALEXANDRIA_PIXEL_BENCHMARK.md). Restore the original Location setting afterward.

### Receipt protocol and earlier checks

The manual receipt experiment is separate from the cadence-based paired map. These are historical results and constraints.

- In `core`, inspect `SyntheticOutbox.kt`, `ReceiptMarker.kt` and `PeerReceiptTrial.kt`. In `emulatorlab/src/main/java/family/tracker/lab`, start with `LabActivity.kt`, `ReceiptTrial.kt`, `LabClient.kt`, `PeerReceiptView.kt`, `LiveRegionalMap.kt` and `RegionalMarkerOverlay.kt`.
- A is always the local publisher, B the peer. The owner uses fictional point 3 and the guest point 2. Both users start a session, request a sample, queue an answer, send, then show the peer answer. Opening the street map consumes the same marker lists without initiating new reads or writes.
- The viewer's monotonic deadline starts before issuing a challenge. The publisher reads the challenge before capture. Firestore verifies commit ordering, not capture time. A retry must never refresh the deadline or attach an old report to a new challenge. Markers become stale at 90 seconds and expire at 120 seconds.
- Disconnection clears displayed markers. Reconnection alone does not republish. An offline revoke clears the local queue, but the peer may read the last receipt until expiry or server confirmation. Reopen the same pairing and tap **Revoke receipt session** again. A terminal session needs a fresh pairing. A denied read alone does not establish expiry.
- PRs #25–27 covered outages and authentication renewal. In a 62-minute combined trial both synthetic clients renewed after offline token expiry, stayed paused until explicit restart and signed out. Both reproduced the 129-byte inbound residual. Packet attribution, the 12-byte renewal shift and exclusive routing remain open. See the [network audit](docs/LAB_EGRESS.md).
- Checked receipt labels, server reads and accessibility descriptions after MapLibre reported a complete render and the overlay draw callback ran. Android screenshot protection produced black captures. Pixel colors, exact placement and legibility remain unverified. Keep that protection enabled.

## Boundaries for later phases

Keep Location off in the simulator. Never collect or transmit real locations without each user's explicit opt-in, visible controls and tested authorization. Keep real coordinates, traces, credentials and signing keys out of source, fixtures, logs, CI and Git. Preserve screenshot protection, Android permissions and force-stop/battery restrictions. Do not deploy Firebase rules or enable billing without explicit approval. Keep backend work on the demo project.

Real sharing, long-duration two-device reliability, production hosting and private release signing remain open. Successful physical sensor testing alone does not authorize transmission. Review two-party consent, access checks, freshness, revocation, data retention and deployment with the user before real sharing.
