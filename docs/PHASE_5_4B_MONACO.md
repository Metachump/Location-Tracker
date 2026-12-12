# Phase 5.4B · Offline Monaco trial

The approved scope is one public sample in the signed-out debug lab. The app opens no remote style, glyph server or tile URL. It does not import arbitrary user maps or read a device location. The main app and the two-member synthetic map remain separate.

## Source and licensing

- [Protomaps Basemap](https://docs.protomaps.com/basemaps/downloads), build 20261210, metadata version 4.15.2. Protomaps describes this as an ODbL Produced Work. Map data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright) under the Open Database License. The visible credit stays outside the moving viewport. Review attribution and redistribution terms again before shipping data.
- The [Geofabrik Monaco polygon](https://download.geofabrik.de/europe/monaco.html) includes a long maritime section. The full polygon extract opened at sea. The trial uses a bounding rectangle spanning the western 28% and northern 11.5% of the polygon envelope. It includes adjacent terrain. This is a cartographic sample, not a political boundary.
- [go-pmtiles 1.31.2](https://github.com/protomaps/go-pmtiles/releases/tag/v1.31.2) extracted zooms 11 through 15 directly from the daily build with range requests. The CLI archive checksum and PMTiles structure were verified. The final file is 761,425 bytes. SHA-256 is `61d9fb6f16e561d865cce0ec2bad6aa208f06ab5098b9401fce25508586acf0a`. Daily builds rotate. A new build or boundary file can change the digest and requires review.
- [MapLibre Native](https://maplibre.org/maplibre-native/android/examples/data/PMTiles/) reads the archive directly from private files. No public raster tile downloads, hosted map account or paid service are required.

## Repeat on the development machine

1. Use PowerShell 7 with Android platform-tools on PATH. Boot an isolated Tracker35 emulator with location off. Install the debug lab APK and remain signed out. Switch the virtual device to airplane mode and disable Wi-Fi and mobile data.
2. Run `./scripts/install-monaco.ps1 -Serial emulator-5580` from the checkout. The default input is the ignored local file `.gradle/monaco54/urban.pmtiles`. Use `-Archive` for an identical copy elsewhere. Neither Git nor the APK contains the sample. Without that file the signed-out preview falls back to fictional streets.
3. Tap **Explore Monaco offline**. Tap a named road, pan, zoom, reset, rotate, then return to the lab. The viewport resets on recreation. Coverage ends at the sample boundaries. Street names appear on tap, and overzoom above level 15 cannot add detail.
4. To replace the sample, return to the signed-out lab and rerun the installer. It verifies the digest on the host and the device before renaming the temporary file. To remove it, close the read-only emulator instance. On a persistent instance, Android Settings → Apps → Family Tracker Synthetic Lab → Storage → Clear storage removes all lab data including synthetic sign-in state. The host file is separate.

## Results on Tracker35

- Android 15, software rendering, no network route. Verified valid rendering, street lookup, map navigation, rotation, Back and repeated opens. Missing and same-size corrupted files both displayed a notice and the fictional map. A verified reinstall restored the sample.
- Three warm taps to a detailed screen capture took 888, 899 and 924 ms, including ADB and PNG capture overhead. The timing stopped at the first screenshot above 800,000 bytes on this display. This is a rough smoke test, not a first-frame benchmark.
- Total lab process PSS was about 121 MiB on the initial map and 138–141 MiB across five later opens after rotation and fallback tests. These are whole-process readings, not incremental tile memory. Universal debug APK size was 90,986,480 bytes.
- Both debug builds and lint passed (8 app warnings, 9 lab warnings). Passed 156 Kotlin checks, six lab unit tests including three new archive tests, and 27 offline Node checks. Packaged permissions excluded location in the lab and Internet in the main app.

## Recommendation

Continue evaluating local vector maps. This sample does not establish storage or performance for a large region. Before expanding coverage, select a separately approved region and dataset, measure representative downloads, cold start, battery and memory on both Pixels, inspect outbound traffic and test coverage-edge behavior. Keep member overlays separate until authorization and expiry are verified on this renderer.
