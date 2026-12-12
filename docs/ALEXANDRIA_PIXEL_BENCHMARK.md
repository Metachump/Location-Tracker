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

The script alternates the archive ordering across three pairs. Android's activity duration and the benchmark's elapsed time from `onCreate` to a fully rendered MapLibre callback are separate. Each PSS value is the complete app process at that callback. The device filesystem cache remains warm between process restarts.

For battery, choose an archive, unplug the Pixel and tap **Run 5-minute unplugged workload**. The same sequence of camera pans and zooms repeats on each archive. Keep brightness fixed, leave the app in front, and use the same network settings and battery level range. Record the charge delta in µAh, let the phone cool, then repeat for the other archive. Reverse the order on another pass. Charge delta is a whole-device reading and can be coarse or unavailable. Compare repeated readings and avoid ranking archives when the difference is within run-to-run variation.

## Emulator preflight

On Tracker35 in airplane mode, both archives passed three cold launches each. Zoom 14 reported 1,128–1,297 ms from `onCreate` to render and 88,283–91,812 KiB PSS. Zoom 15 reported 1,115–1,178 ms and 86,913–90,363 KiB PSS. The APK refused to start a battery workload while externally powered. The preflight does not measure physical Pixel battery or establish a meaningful performance difference.

No physical Pixel was visible to ADB during the preflight. One Pixel is available for the first comparison and a second-device repeat remains pending.
