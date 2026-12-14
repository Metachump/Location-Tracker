# Synthetic Android network audit

## Inbound accounting comparison

**Finding.** The combined run reproduced the 129-byte residual on both devices. After renewal the inbound gap was 28 bytes. During explicit sharing restart it grew by 181 bytes, the size of a packet on an idle demo Firestore connection immediately followed by a client reset. These aggregate measurements cannot prove which individual packet Android omitted, establish its contents or rule out other destinations.

### Combined validation on 2026-12-13

The 62-minute measured trial on fb9bca7 completed without timing interruptions. Two read-only Tracker35 clients had Location off. The plugged-in Windows host used a temporary system-awake request for the test process, released on exit. Neither power plan nor Android battery settings changed.

Both clients showed live peer markers before the minute 51 outage. The maps cleared when the routes disappeared. UID totals and commit-attempt counts stayed flat through minute 61. After reconnection, the observers confirmed same-account renewal without forcing refresh. Neither map repopulated nor did commit attempts increase until sharing was explicitly enabled on each device. Both clients then showed current peer markers and signed out.

All ten online markers per device matched stable UID readings. The table shows capture minus UID, in packets / bytes.

| Boundary | 5554 inbound | 5556 inbound | Outbound on each |
|---|---:|---:|---:|
| 1–6, initial through minute 51 | 1 / 40 | 1 / 40 | 1 / 40 |
| 7, route restored | 1 / 40 | 1 / 28 | 1 / 40 |
| 8, renewal confirmed while paused | 1 / 28 | 1 / 28 | 1 / 40 |
| 9, fresh peer markers | 2 / 209 | 2 / 209 | 2 / 80 |
| 10, signed out | 2 / 209 | 2 / 209 | 2 / 80 |

Between boundaries 8 and 9, each counter saw one 181-byte idle inbound packet from port 8080 and one immediately following outbound reset on that connection. Neither device had a full-size frame under the diagnostic filter. Final capture and UID received byte totals were 229907 and 229698 on 5554, 229919 and 229710 on 5556. Subtracting the previous two-packet estimate of 80 bytes from 209 leaves 129 on each client. The 12-byte shift during renewal remains an observation without a proven kernel-level cause.

Use the paired setup below with a fresh pair for each trial. Start each Ethernet counter before installing the lab. Run one command for both clients. The longer variants need about 65 uninterrupted minutes and test actual token renewal. The shorter variants use normal Activity launch and do not assert renewal.

| Command | Treatment |
|---|---|
| `node scripts/test-paired-expiry.mjs --measure --connected` | Continuously connected through minute 62 |
| `node scripts/test-paired-expiry.mjs --measure` | Offline from minute 51 to 61 |
| `node scripts/test-paired-expiry.mjs --measure --before-expiry` | Offline from minute 2 to 5, final live check at minute 6 |
| `node scripts/test-paired-expiry.mjs --measure --before-expiry --connected` | Short connected control |

The test opens a temporary marker server on host loopback port 49321. Each online sample brackets one shell connection with two reads of the exact lab UID's cumulative counters. The measurement script prints the corresponding boundary on the outgoing SYN in capture order. The shell connection is outside the lab UID and both demo ports. Match stable online readings in order, separately on each AVD. Discard ambiguous intervals if the number of boundaries differs from the number of online samples or the UID totals changed across the marker. Offline readings have no Ethernet marker. The script uses monotonic elapsed time and checks guest uptime for interruptions. Discard runs affected by sleep or delayed checkpoints for timing comparisons.

The flow table reports the last inbound and outbound phase and any trailing inbound data. Phase 0 precedes the first boundary. The idle table counts inbound packets at least 90 seconds after the last outbound packet on the same connection. The threshold is a diagnostic filter only. The reset counter requires an outbound reset as the very next packet on that connection. No contents, peer IDs or ephemeral ports are saved.

The comparison measures the difference between received demo TCP traffic at the emulator interface and received traffic attributed to the lab UID by Android. The two counters have different scopes. Subtract the UID totals from the capture, then subtract 40 bytes per extra packet to compare with the earlier teardown control. This is a diagnostic estimate, not a packet-by-packet match.

| Connected control | Capture packets / bytes | UID packets / bytes | Difference | Bytes beyond estimate |
|---|---:|---:|---:|---:|
| 5554 minute 51 | 978 / 219800 | 977 / 219760 | 1 / 40 | 0 |
| 5556 minute 51 | 989 / 220250 | 988 / 220210 | 1 / 40 | 0 |
| 5554 after renewal | 1181 / 265367 | 1180 / 265339 | 1 / 28 | −12 |
| 5556 after renewal | 1190 / 265717 | 1189 / 265689 | 1 / 28 | −12 |
| 5554 signed out | 1209 / 270864 | 1208 / 270836 | 1 / 28 | −12 |
| 5556 signed out | 1218 / 271334 | 1217 / 271306 | 1 / 28 | −12 |

Both uninterrupted clients retained a 40-byte difference from the first active readings through minutes 10, 20, 30, 40 and 51. Both renewed and displayed live peer updates through minute 62. Neither showed the earlier positive 129-byte excess. No inbound full-size frames were counted, so this experiment cannot attribute the 12-byte shift to a particular segmentation mechanism.

### Three-minute outage before token expiry

With both clients disconnected from minute 2 through minute 5, both inbound gaps stayed at one packet and 40 bytes through reconnect and the subsequent no-replay check. The Android UID counters stayed flat while offline. After explicitly resuming sharing, both gaps increased by one packet and 181 bytes. The difference persisted through sign-out. Each device had exactly one inbound packet after at least 90 seconds without an outbound packet on that connection. Both such packets were 181 bytes from the demo Firestore port.

| Checkpoint | Capture packets / bytes | UID packets / bytes | Capture minus UID |
|---|---:|---:|---:|
| 5554 before outage | 79 / 15529 | 78 / 15489 | 1 / 40 |
| 5556 before outage | 79 / 15532 | 78 / 15492 | 1 / 40 |
| 5554 reconnected, paused | 91 / 16777 | 90 / 16737 | 1 / 40 |
| 5556 reconnected, paused | 94 / 16891 | 93 / 16851 | 1 / 40 |
| 5554 sharing again | 114 / 21680 | 112 / 21459 | 2 / 221 |
| 5556 sharing again | 117 / 21792 | 115 / 21571 | 2 / 221 |
| 5554 signed out | 123 / 22953 | 121 / 22732 | 2 / 221 |
| 5556 signed out | 126 / 23185 | 124 / 22964 | 2 / 221 |

In a second successful short run, the counter for immediate resets showed one idle inbound packet on each client from port 8080. Each was 181 bytes, occurred between the paused recovery checkpoint and the fresh live update, and was followed on that connection by an outbound TCP reset. Both clients passed the no-replay check, explicit restart and sign-out. The capture and UID byte totals at sign-out were 23050 and 22829 on 5554, 23105 and 22884 on 5556. The difference on both was again 221 bytes. The outbound difference was 80 bytes on both. No payload was inspected.

The connected renewal gap (28 bytes) plus the post-outage change (181 bytes) equals the original 209-byte gap. Subtracting the earlier two-packet estimate (80 bytes) leaves 129 bytes. This is a reconstruction across independent controls. The original capture did not retain packet-level attribution. Attempts to repeat the full combined interval were interrupted by failed requests or host sleep. One interrupted short repeat also showed the idle packet and reset but timed out waiting for fresh peer updates. It is excluded from the two successful runs. The subsequent successful combined run is documented above. Do not use this model as evidence of exclusive demo routing.

In a separate ten-minute outage before token expiry, the difference on each device stayed at one packet and 40 bytes through the recovery checkpoint. Before disconnection the captured and UID byte totals were 15463 and 15423 on 5554, 15532 and 15492 on 5556. After recovery they were 16862 and 16822, 16860 and 16820 respectively. Both clients cleared and resumed after explicit re-enabling. A timing discontinuity invalidated the subsequent final interval. This is partial evidence only. Earlier attempts with a failed request before the planned outage, interrupted timing or unavailable UI snapshots are excluded from the comparison.

## Paired foreground expiry

On 2026-12-13 two fresh Tracker35 devices passed a 61-minute foreground test against local demo Auth and Firestore. The observer ran in each test APK and checked one-hour token lifetimes, unchanged account identity, different tokens, later issuance and expiry, and eventual sign-out. It did not force a refresh. The foreground lab used its existing controls and listeners. No real locations were available.

Both devices displayed current peer markers at startup and again before the minute 51 outage. Both lost their routes, cleared markers and stayed offline through minute 61. Neither reported a renewal while disconnected. After Ethernet returned both observed renewal. Local sharing remained off, markers stayed clear and REST commit attempts did not increase during the observed recovery interval. Explicitly enabling sharing on both restored current A and B markers. Both signed out. These checks sample the UI and counters at checkpoints. They do not continuously assert state between checks.

| AVD | Android UID sent / received (packets, bytes) | Demo Ethernet sent / received (packets, bytes) | Full sent / received | Other device frames |
|---|---|---|---|---|
| 5554 | 1020, 398325 / 1020, 227595 | 1022, 398405 / 1022, 227804 | 0 / 0 | 253 |
| 5556 | 1030, 398674 / 1031, 228145 | 1032, 398742 / 1033, 228354 | 1 / 0 | 222 |

Compared with the cumulative Android UID map, each capture had two extra packets in each direction. The 80 and 68 extra outbound bytes matched the earlier model. Both inbound differences were 209 bytes with no observed full inbound frame, leaving 129 bytes above the two-packet estimate. See the inbound comparison above for follow-up measurements. Other device frames were not attributed to the lab.

### Reproduce the paired test

1. Start local demo Auth and Firestore. Build the debug lab and androidTest APKs. In separate Windows PowerShell terminals run `./scripts/measure-lab-egress.ps1 -EmulatorPort 5554` and then the same command with 5556. Let each pipe connect before starting the next device.
2. For each serial, follow the setup below through route verification, including disabling Location, the tall display and the Alexandria15 archive. Install the test APK on both. Keep the fresh AVDs signed out. Use an English UI and leave the foreground lab undisturbed.
3. With adb and Node 22 on PATH, run `node scripts/test-paired-expiry.mjs` once instead of the single-device test. The script targets only emulator-5554 and emulator-5556. It creates two disposable accounts and an accepted group, drives the two controls independently and restores virtual Ethernet after the outage. Allow about 65 minutes.
4. Read the cumulative UID map in `adb shell dumpsys netstats detail` for the exact lab package on each device. Exclude the test APK UID. Do not save raw dumps. Shut down both read-only AVDs to flush the aggregate counts, then stop the demo services. On interruption discard both disposable instances before retrying.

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

Across the combined forced and expiry run, Ethernet counted 47 sent packets (17,041 bytes) and 41 received (15,886 bytes). Android's cumulative UID map reported 46 sent (17,001 bytes) and 40 received (15,870 bytes). This capture predates the full-frame counter. The 16-byte receive difference remains unresolved. The short lifecycle model should not be applied to this long run. The paired foreground test above covers a separate live-listener scenario.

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
