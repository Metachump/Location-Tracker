# Synthetic Android network audit

## Results on 2026-12-12

The packaged tracker had foreground service, foreground location, activity recognition and notification permissions, with no Internet or background location. The lab had Internet, network state and READ_GSERVICES, with no coarse, fine or background location. Both declared an app-specific receiver permission. The tracker CI gate accepted its APK and rejected simulated additions of Internet and background location independently.

All three lifecycle runs passed with Location off. The Wi-Fi capture lacked the expected demo packets and was excluded. The Ethernet totals below count IP bytes. The second run stopped the lab after sign-out and waited six seconds before polling.

| Run | Source | Sent packets / bytes | Received packets / bytes |
|---|---|---:|---:|
| 1 | Lab UID | 63 / 19,019 | 67 / 10,457 |
| 1 | Demo TCP | 66 / 19,103 | 70 / 10,577 |
| 2 | Lab UID | 62 / 18,979 | 63 / 10,294 |
| 2 | Demo TCP | 65 / 19,063 | 66 / 10,414 |

Both captures exceeded UID totals by three packets each way, 84 bytes sent and 120 received. Run 2 included 7 outbound Auth packets, 58 Firestore packets and 124 other device frames. The difference remains unexplained. No external lab destination was established. Exclusive demo routing remains unverified. Next correlate connection open and close events with UID accounting using aggregate header counts, then cover peer listeners, reconnect and token refresh. Keep payloads and identifiers out of logs.

## Physical readiness

The next offline physical test can use only the permission-free map benchmark described in [the Pixel plan](ALEXANDRIA_PIXEL_BENCHMARK.md). Repeat the archive order in reverse and compare a second Pixel. This measures rendering only. Keep the lab emulator-only. Before any real tracking, agree on a separate consented test with both users, verify authorization, visible stop and revocation controls, permission denial and force-stop behavior. No production deployment is part of this audit.

## Scope

Use a disposable API 35 Tracker35 on Windows with the pinned offline archive and local demo Auth and Firestore. Never run this procedure on a phone or with real accounts. The tracker and synthetic lab remain separate. The lab has Internet access. Its cleartext exception covers only the emulator host, but that setting does not restrict all encrypted traffic. LabSdk routes both SDK clients to the demo host. LabClient checks the REST host and ports.

## Repeat

Use the Android and Node environment from CODEX_HANDOFF.md. Start only the local demo services, build both debug APKs and check the packaged permissions with aapt. In a dedicated PowerShell 7 terminal run `./scripts/measure-lab-egress.ps1`. This starts a read-only AVD and consumes Ethernet frames through a current-user-only Windows pipe. It prints aggregate counts after shutdown. Never substitute a disk path. The script counts IPv4 TCP between the virtual Ethernet interface and the two demo ports. Other frames include Android system traffic and cannot be attributed by this capture alone.

In a second shell after boot, verify the device before changing any settings. Virtual Wi-Fi must be off because the emulator Ethernet capture missed known demo traffic on Wi-Fi.

```powershell
$env:ANDROID_SERIAL = 'emulator-5554'
if ((adb emu avd name | Select-Object -First 1).Trim() -ne 'Tracker35') { throw 'Wrong AVD' }
adb shell cmd location set-location-enabled false
if ((adb shell cmd location is-location-enabled).Trim() -ne 'false') { throw 'Location still enabled' }
adb shell wm size 1080x6400
adb shell wm density 240
adb install -r emulatorlab/build/outputs/apk/debug/emulatorlab-debug.apk
./scripts/install-monaco.ps1 -Region Alexandria15 -Serial emulator-5554
adb shell svc wifi disable
Start-Sleep -Seconds 4
adb shell ip route get 10.0.2.2
# Require eth0 with source 10.0.2.15.
function Show-LabTotals {
    $labUid = (adb shell pm list packages -U family.tracker.lab) -replace '.*uid:',''
    if ($labUid -notmatch '^\d+$') { throw 'Check lab installation' }
    adb shell dumpsys netstats --poll | Select-Object -First 1
    adb shell dumpsys netstats detail | Select-String "uid=$labUid\b" -Context 0,2 |
        ForEach-Object { $_.Context.PostContext | Select-String ' rb=' }
}
Show-LabTotals
node scripts/test-map-lifecycle.mjs
adb shell am force-stop family.tracker.lab
Start-Sleep -Seconds 6
Show-LabTotals
adb emu kill
```

Stop the demo services. Compare changes in foreground and default UID packet and byte totals with the capture. Use a fresh AVD and a short run within a single accounting bucket. Inspect all untagged buckets separately if the interval crosses a boundary. Missing traffic, unexplained differences or a failed UI scenario leave the audit incomplete. Even matching aggregate totals cannot prove destination attribution for every packet.
