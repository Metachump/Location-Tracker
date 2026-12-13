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

Both captures exceeded UID totals by three packets each way, 84 bytes sent and 120 received. Run 2 included 7 outbound Auth packets, 58 Firestore packets and 124 other device frames. No external lab destination was established. Exclusive demo routing remains unverified.

## Follow-up controls

The Ethernet and Android UID counters observe different stages of a connection. Three client-initiated normal closes with no application data produced three additional 40-byte packets each way on Ethernet. Three reset closes matched exactly. The capture showed a final ACK after the server FIN. These measurements support a teardown effect but do not identify the individual packets omitted from UID accounting.

Android's [network accounting source](https://android.googlesource.com/platform/packages/modules/Connectivity/+/refs/heads/main/bpf/progs/netd.c#157) estimates TCP overhead for large writes using a 1500-byte MTU and 12 bytes of TCP options. The capture counted outbound 1500-byte packets with 20-byte IPv4 and TCP headers, without those options. A single small HTTP write matched; one split across two segments counted 12 extra bytes in Android. In the first three-segment control Android counted 64 extra bytes and one extra packet, leaving a 40-byte difference beyond the 24-byte estimate. Do not treat a full frame as proof of segmentation or apply a blanket correction to unrelated traffic.

For comparison, subtract 12 bytes per observed full outbound frame from 40 times the outbound packet difference. Compare the result with the measured outbound byte difference. Expect 40 bytes per extra inbound packet in these runs. This model uses observed packet differences and tests the byte totals. It does not predict how many packets will be attributed to an individual UID.

| Repeat | UID sent / received (packets, bytes) | Demo sent / received (packets, bytes) | Full outbound frames | Capture minus UID (sent, received bytes) |
|---|---|---|---:|---|
| Lifecycle | 69, 19259 / 67, 10448 | 71, 19303 / 69, 10528 | 3 | 44, 80 |
| Reconnection | 84, 24127 / 87, 13025 | 87, 24199 / 90, 13145 | 4 | 72, 120 |

Both predictions matched. The earlier 84-byte gap is consistent with three extra packets and three full frames, but the initial runs did not count full frames. The largest size control reproduced the additional packet and 64 bytes three times. Sending the identical request as three paced writes yielded exactly 7 packets and 3776 bytes sent in both measurements. This isolates write timing and segmentation as relevant factors. It does not identify the kernel mechanism behind the extra 40 bytes. Neither these results nor the aggregate capture prove all traffic was local.

Both outage runs cleared the sender receipt without a route. After virtual Ethernet returned, the UI remained empty and the REST commit-attempt count stayed unchanged until an explicit new send. Both runs then passed live/receipt switching, background clearing, fresh sends and rapid sign-out. These are single-client tests with a synthetic partner. They do not establish that a pending report or peer listener survives token rollover.

## Authentication results

Forced renewal and the hour-long expiry phase both passed. After waiting the original lifetime plus five seconds, the normal SDK request returned a different token with later issuance and expiry. The authenticated invitation read passed. The client rejected a different account and rejected access after sign-out. This verifies token availability on demand, without establishing exactly when the SDK refreshed it. The expiry run used the same test logic before the environment check was shared with the accounting controls. The final test APK passed the forced phase again.

Across the combined forced and expiry run, Ethernet counted 47 sent packets (17,041 bytes) and 41 received (15,886 bytes). Android's cumulative UID map reported 46 sent (17,001 bytes) and 40 received (15,870 bytes). This capture predates the full-frame counter. The 16-byte receive difference remains unresolved. The short lifecycle model should not be applied to this long run. Next test a live peer listener across expiry and reconnect with per-direction segmentation counts and complete accounting buckets.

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
    $labUid = (adb shell pm list packages -U family.tracker.lab |
        Where-Object { $_ -match '^package:family\.tracker\.lab uid:' }) -replace '.*uid:',''
    if (!$labUid -or $labUid -notmatch '^\d+$') { throw 'Check lab installation' }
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

### Additional runs

For the outage run substitute `node scripts/test-map-lifecycle.mjs --reconnect` in the procedure above. For a second independent AVD, start the measurement script with `-EmulatorPort 5556`, set ANDROID_SERIAL to emulator-5556 and pass that serial to the installer and test scripts. Wait for boot completion and the verified Ethernet route before starting tests. Do not use a shared AVD for independent totals.

For the test-only instrumentation, build `:emulatorlab:assembleDebugAndroidTest` alongside the debug lab APK. With the same device checks and demo services, replace the Node step with one of the following phases after installing the test APK. Each run starts a fresh instrumentation process.

```powershell
adb install -r emulatorlab/build/outputs/apk/androidTest/debug/emulatorlab-debug-androidTest.apk
./scripts/test-lab-network.ps1 -Serial $env:ANDROID_SERIAL -Phase accounting
./scripts/test-lab-network.ps1 -Serial $env:ANDROID_SERIAL -Phase renewal
./scripts/test-lab-network.ps1 -Serial $env:ANDROID_SERIAL -Phase renewal-expiry
```

Accounting reports sent packets, sent bytes, received packets and received bytes in that order. Compare with the per-connection table after shutdown. PASS means the probes completed and yielded positive counters. It does not assert equality. The table groups by service and ephemeral port in memory, so port reuse can combine connections. Check SYN counts before interpreting a row.

Renewal uses two generated demo accounts and a pending invitation. The short phase forces a refresh. The expiry phase waits a full token lifetime plus five seconds, then requests a token without forcing refresh. Both require a changed token, later issuance and expiry, a successful authorized group read, rejection of a mismatched account and rejection after sign-out. They do not change clocks, print credentials or enable sharing.
