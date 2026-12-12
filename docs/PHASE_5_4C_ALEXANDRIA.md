# Alexandria, Virginia offline map evaluation

Alexandria is the approved public test region. The test rectangle covers the city and neighboring tiles. It includes no device traces, private addresses selected for testing, or member overlays. Both extracts use the same [Protomaps Basemap](https://docs.protomaps.com/basemaps/downloads) daily build as the Monaco trial (20261210), with [OpenStreetMap attribution](https://www.openstreetmap.org/copyright) under ODbL.

| Zoom levels | Archive size | Extract time on the development machine |
| --- | ---: | ---: |
| 11–14 | 1,891,214 bytes | 4.39 seconds |
| 11–15 | 4,572,733 bytes | 5.35 seconds |

Both passed structural verification with go-pmtiles 1.31.2. The archives are in the ignored local directory `.gradle/alexandria`. Extract timings include request latency and local writes. The zoom 15 archive is roughly 2.4 times the size of the zoom 14 archive.

## Android lab comparison

Install the debug lab on Tracker35 with device location off. With Android platform-tools on PATH, run `./scripts/install-monaco.ps1 -Region Alexandria14` and again with `-Region Alexandria15`. Both options appear on the signed-out screen. The installer checks the pinned SHA-256 on the host and emulator before replacing the file. The app verifies it again before rendering.

On Android 15, both archives rendered with airplane mode enabled, Wi-Fi and data disabled, and an empty IP route table. At the same camera zoom both showed road and building detail and returned Seminary Road on tap. Zoom 15 preserved more small building footprints and more detailed water geometry. Repeated pans toward all four edges on each archive exposed blank background beyond available tiles and preserved the controls. The rectangular bounds and tile coverage differ at the edges.

| Archive | Warm tap to detailed screenshot, 3 runs | Cold lab launch to detailed screenshot, 1 run | Process PSS during warm runs |
| --- | --- | --- | --- |
| Zoom 14 | 0.83–1.34 s | 4.32 s | 124–135 MiB |
| Zoom 15 | 0.83–1.11 s | 4.05 s | 137–141 MiB |

Timings include ADB and screenshot overhead. The screen captures used a file-size threshold as a proxy for rendered detail. Zoom 15 ran after zoom 14 in the same process for the warm sequence, so these memory readings cannot isolate the archives' memory costs. Physical Pixel timing, battery and packet capture remain open.

Local checks passed for 156 Kotlin checks, six lab unit tests, 27 offline Node tests, debug lab assembly and lint (nine warnings, zero errors). Firebase integration was not rerun.

## Synthetic marker preview

The signed-out Alexandria previews have four controls. Show demo issues two fictional samples through the existing LabMap policy. Pause B removes the peer sample. Expire advances the simulated elapsed time by the lease duration. Revoke clears the scenario. Backgrounding clears the samples and returning leaves the map empty. The position of each marker comes from the fictional slot and the public archive extent.

On Tracker35, both archives passed the empty, show, peer pause, expire, revoke and background-return checks in airplane mode. The final APK also passed a show/revoke smoke test. The build, 156 core checks, eight lab unit tests and 27 offline Node checks passed. Lint reported nine warnings and zero errors. No physical Pixel was connected. The demo exercises local scenarios. A two-client MapLibre integration test still needs to verify live synthetic events, disconnects and late updates.
