# Family Tracker · Pixel local trial

This build checks one physical phone at a time. Each participant decides whether to install it, grant access and start a session. The app has no Internet or background-location permission. Android and Google Play services provide fused location and motion signals. The foreground service can keep running with the screen off. It never pairs the phones or sends positions to the other person. The simulator is a separate build.

## Install on the available consenting phone

1. Download **pixel-local-trial** from a successful Build and test run. Use Pixel A first; retain the same verified APK for B if later needed. Extract the ZIP on Windows. It contains Pixel-Local-Trial.apk, SHA256SUMS.txt and this guide. Avoid the other APKs in Actions.
2. In PowerShell, from the extracted folder, run the following. Match the result to the checksum printed by the GitHub Actions packaging step as well as SHA256SUMS.txt. Stop on a mismatch.

```powershell
(Get-FileHash -Algorithm SHA256 -Path .\Pixel-Local-Trial.apk).Hash
Get-Content .\SHA256SUMS.txt
```

3. Transfer just the APK over USB to Downloads. Open it in Files. If the phone permits installation, authorize Files temporarily for this install and restore its prior setting afterward. Keep Play Protect and device policies enabled. Alternatively, on a trusted development PC with an already authorized ADB connection and just one phone connected, use `adb install Pixel-Local-Trial.apk`. No permission grants are needed at installation.
4. Open **Family Tracker · Pixel Trial**. Confirm it opens Local sensor check with tracking stopped. Its application ID is `family.tracker.app.pixeltrial`. The regular preview app and the emulator lab are separate. Stop any other tracker test sessions first.

This non-debuggable test APK uses the workflow runner's temporary debug signing certificate. A future build may require uninstalling only the Pixel Trial package first, which clears its saved preferences. Keep a verified copy for any later B compatibility checks. This is not a production signing or deployment setup.

## Access and stop checks

- Before starting, verify the consent control and Start are disabled while required access is missing. Denying a request must leave tracking stopped. Use Open app settings to review denied access.
- If you opt in, use **Request next permission** for precise location while using the app, physical activity and notifications. Turn on device Location if needed. Keep the Local tracking notification channel enabled. Do not grant always-on location or change battery restrictions.
- Confirm access alone starts nothing. Choose Balanced, read the consent text, check the box and tap **Start local tracking**. Verify the ongoing notification offers Stop. If it is missing, stop in the app.
- Try Stop from the notification. Reopen the trial and check that tracking is stopped, the fix is cleared and counters are zero. A new session requires fresh consent. Repeat using **Pause / stop and clear** in the app. Confirm reopening does not restart collection.

## Save a test snapshot on Pixel A

Screenshots are blocked by design. During a run, scroll just below **Pause / stop and clear** and tap **Collect test logs**. Wait for the saved message. In Files → Downloads, open the newest Pixel-Trial text file. Android may add a number to repeated saves. Check once while waiting for a fix and again after walking when safely stationary. Compare the elapsed seconds and counters. A waiting fix with zero accepted samples is useful evidence. A save failure can be retried while running.

Stop still clears the live session. Verify both files remain readable after Stop and reopening, counters reset and the button disappears. No earlier cleared runs can be recovered. Downloads is shared storage and files can survive uninstall. Keep reports private, review before sharing and delete after use. Never post phone results to public GitHub.

## Compare two independent runs on Pixel A first

On the available Pixel, unplug before starting. Repeat with the same phone; no second phone needed for this initial test. Keep brightness and usage comparable. In a safe outdoor location wait for the first accepted fused fix. Record time to first acceptance and estimated accuracy. This demonstrates a fresh fused fix, not satellite-only positioning. If no fix arrives within two minutes, note it and review Location, precise access and Google Play services. Do not send coordinates or raw device logs.

Try ten minutes stationary with the screen off, then five minutes walking. Check readings only when stationary. Look for a motion or cadence change and fresh accepted samples. Android can delay callbacks. Note missing transitions and unexpectedly old fixes. Read results before Stop, which clears the in-memory session. Repeat with the same duration and conditions before drawing battery conclusions.

| Measurement | Pixel A run 1 | Pixel A run 2 |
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

Charge readings cover the entire phone. Zero can mean a coarse counter. Missing or increasing counter values do not establish zero use. Discard a run if the phone was connected to power, even briefly. Use a same-duration idle baseline for context. Only explicitly saved summaries persist. They contain no route. Preferences can remain on the phone.

## Finish

Stop and verify the notification disappears. Revoke test permissions, restore previous device settings and uninstall **Family Tracker · Pixel Trial** when finished. Delete the downloaded APK if no longer needed. Report only the non-location results above. See [single-Pixel-first field checks](PIXEL_FIELD_CHECK.md) for follow-on controls and two-phone-only acceptance. B compatibility and all peer tests remain separate; this local trial cannot share data.
