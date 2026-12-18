# Alexandria Pixel benchmark

The debug benchmark APK renders the reviewed Alexandria archives through MapLibre with no Internet or location permission. It has no account, sharing controls or Firebase dependency. The signed-in synthetic lab remains emulator-only.

## Physical device setup

1. On an available Pixel, leave location and sharing off. Connect by USB, unlock it, enable USB debugging if needed, and approve the computer prompt. Use the serial returned by `adb devices` in place of `PIXEL_SERIAL`.
2. Build with `gradle :mapbenchmark:assembleDebug` or use the local APK at `mapbenchmark/build/outputs/apk/debug/mapbenchmark-debug.apk`.
3. Run:

   ```powershell
   adb -s PIXEL_SERIAL install -r mapbenchmark/build/outputs/apk/debug/mapbenchmark-debug.apk
   ./scripts/install-monaco.ps1 -Benchmark -Region Alexandria14 -Serial PIXEL_SERIAL
   ./scripts/install-monaco.ps1 -Benchmark -Region Alexandria15 -Serial PIXEL_SERIAL
   ./scripts/measure-alexandria.ps1 -Serial PIXEL_SERIAL
   ```

The script checks Location before every launch and alternates the archive ordering across three pairs. The default order is 14/15, 15/14, 14/15. For a counterbalanced second pass run `./scripts/measure-alexandria.ps1 -Serial PIXEL_SERIAL -FirstZoom 15` to obtain 15/14, 14/15, 15/14. Use the same APK and display settings on both passes where possible. Android's activity duration and the benchmark's elapsed time from `onCreate` to a fully rendered MapLibre callback are separate. Each PSS value is the complete app process at that callback. The device filesystem cache remains warm between process restarts.

For battery, choose an archive, unplug the Pixel and tap **Run 5-minute unplugged workload**. The same sequence of camera pans and zooms repeats on each archive. Keep brightness fixed, leave the app in front, and use the same network settings and battery level range. Record the charge delta in µAh, let the phone cool, then repeat for the other archive. Reverse the order on another pass. Charge delta is a whole-device reading and can be coarse or unavailable. Compare repeated readings and avoid ranking archives when the difference is within run-to-run variation.

## Emulator preflight

On Tracker35 in airplane mode, both archives passed three cold launches each. Zoom 14 reported 1,128–1,297 ms from `onCreate` to render and 88,283–91,812 KiB PSS. Zoom 15 reported 1,115–1,178 ms and 86,913–90,363 KiB PSS. The APK refused to start a battery workload while externally powered. The preflight does not measure physical Pixel battery or establish a meaningful performance difference.

During the preflight no physical Pixel was connected. The first-device results follow below.

## Pixel 11 Pro XL

Three paired process-cold launches per archive completed over USB with Location disabled. The benchmark APK has no sharing feature. The original Location setting was restored after these measurements.

| Archive | On-create to rendered, median (range) | Process PSS, median (range) |
| --- | ---: | ---: |
| Zoom 14 | 231 ms (227–280) | 267.7 MiB (264.8–268.8) |
| Zoom 15 | 234 ms (214–249) | 268.0 MiB (259.2–270.5) |

The ranges overlap and the sample is small. Neither archive showed a clear cold-start or memory advantage in this run.

### Reverse launch order · 2026-12-14

Both launch orders passed on a disposable Tracker35 in airplane mode with Location off. The physical Pixel ran the reverse order with Location disabled for the six launches and restored afterward. The installed benchmark did not match the local APK hash, so the current build was installed before this pass. Both archive hashes matched the reviewed files. The APK declared only its app-specific receiver permission.

| Pair | Zoom | Android activity (ms) | Render (ms) | Process PSS (KiB) |
|---|---:|---:|---:|---:|
| 1 | 15 | 213 | 301 | 274,464 |
| 1 | 14 | 179 | 241 | 279,298 |
| 2 | 14 | 166 | 227 | 278,560 |
| 2 | 15 | 178 | 216 | 270,144 |
| 3 | 15 | 172 | 291 | 276,860 |
| 3 | 14 | 171 | 240 | 282,120 |

| Archive | Reverse render, median (range) | Reverse PSS, median (range) |
|---|---:|---:|
| Zoom 14 | 240 ms (227–241) | 272.8 MiB (272.0–275.5) |
| Zoom 15 | 291 ms (216–301) | 268.0 MiB (263.8–270.4) |

Zoom 15 rendered faster in the middle pair and slower in the other two. Its process PSS was lower in all three reverse pairs. Across both passes, median render times were 235.5 and 241.5 ms and median PSS was 270.4 and 268.0 MiB for zooms 14 and 15 respectively. These pooled numbers are descriptive only. The passes were in different sessions and identical builds were not established. The small samples do not justify selecting an archive or inferring tracking battery life.

### Unplugged workload

The user reported one five-minute run per archive, in zoom 15 then zoom 14 order.

| Archive | Charge delta | End-of-run process PSS |
| --- | ---: | ---: |
| Zoom 14 | 20,000 µAh | 291,230 KiB (284.4 MiB) |
| Zoom 15 | 20,000 µAh | 284,972 KiB (278.3 MiB) |

### Unplugged repeat · 2026-12-14

The user confirmed the Pixel 11 Pro XL repeat ran zoom 14 first, then zoom 15.

| Archive | Charge delta | End-of-run process PSS |
| --- | ---: | ---: |
| Zoom 14 | 20,000 µAh | 289,510 KiB (282.7 MiB) |
| Zoom 15 | 20,000 µAh | 297,715 KiB (290.7 MiB) |

Both Alexandria archives reported 20,000 µAh per run in both pairs. Zoom 15 used 6.1 MiB less process memory in the first pair and 8.0 MiB more in the second. Neither archive has a consistent advantage. The whole-device charge counter may mask small differences. These measurements cover offline rendering only. Under the user-approved [single-Pixel-first policy](PIXEL_FIELD_CHECK.md), A's repeated results can inform provisional archive selection without waiting for B. Here neither archive has a measured consistent advantage. Repeat on B only for B-specific compatibility/performance evidence or to investigate model-dependent differences.

CI builds, lints and uploads the debug benchmark independently of the emulator lab APK. It checks the packaged benchmark manifest for Internet and location permissions.
