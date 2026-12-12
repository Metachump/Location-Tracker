# Phase 5.2 — Offline geographic overview

Candidate 0.5.0-alpha.2. Phase 5.1 CI and merge were reported by the user; the private repository was not independently inspected. This release provides a geographic renderer foundation, not street-level maps or live location sharing.

## Implementation
- `GeoBasemapProvider` defines an offline polygon data contract. `BundledOutlineProvider` parses a local asset; the Compose renderer owns display. A future tile SDK will need its own adapter, not merely a URL change.
- Web Mercator, longitude wrapping, latitude clipping, fit-to-visible-members, center, follow, north-up, world view, touch pan/pinch, zoom buttons and approximate scale. Accuracy circles are based on synthetic meter values and drawn at their actual projected scale (may be subpixel at overview zoom). Map rotation intentionally disabled.
- Real generalized country outlines and coastlines from Natural Earth low-resolution data, bundled as text. No street/terrain data, routing, reverse geocoding, external map tiles, API keys or billing. The original fictional grid remains selectable. If the map asset cannot load, an error is displayed and the grid remains available.
- Synthetic coordinates are deterministic public-region examples, not device or user locations. The map consumes only existing privacy-filtered preview samples. Paused, revoked, expired, offline and missing samples are not converted into geographic markers; availability changes reframe an unselected view. Stale samples remain visually distinct within the existing demo lease.
- No new Android permissions, network dependencies, Firebase changes or real location transmission. The existing GPS service remains separate.

## Bundled data provenance
`app/src/main/assets/maps/world-outline.txt` was generated from the Natural Earth low-resolution country polygons distributed as `naturalearth_lowres` in the local Pyogrio test fixture (177 features; exact Natural Earth release unknown). WGS84 exterior and interior rings were simplified individually using 0.10-degree tolerance, preserving topology, rounded to four decimals, and serialized as `longitude,latitude` pairs separated by `;`, rings by `|`, one polygon per line. 288 polygons, 8,385 ring vertices. This is a generalized cartographic illustration; boundaries are not legal determinations and not suitable for navigation. Data is public domain under https://www.naturalearthdata.com/about/terms-of-use/ . Attribution displayed: Made with Natural Earth.

## Local validation
144 standalone Kotlin checks (119 existing + 25 new); 27 existing Node checks. 52 existing Firebase integration checks expected in CI, not run locally. Kotlin includes parsing the actual bundled asset. Android SDK compile/lint and gesture behavior not executed locally. No changes to the three CI workflows.

## Device acceptance (still open)
1. Open default geographic map; verify outlines, attribution, labels, both synthetic markers, scale, and no network permission or request. Check light/dark, landscape and small display.
2. Drag and pinch; verify map interaction vs parent scrolling. Test zoom buttons, World, Fit both, center by card/tap and follow. At high zoom inspect meter ring and verify north remains up.
3. Advance sample and time; test stale, expired, pause, offline and revoke. Ensure hidden markers and telemetry disappear, follow cancels when its target disappears, and no stale marker remains. Toggle fictional grid and verify controls.
4. Exercise existing local tracking start/stop and ensure tracking controls stay accessible. Inspect accessibility semantics and gesture alternatives. Verify original app lacks INTERNET permission; emulator lab remains synthetic.
5. Before Phase 5.3, plan event-driven synthetic map adapter and validate on Android emulator. Before production, choose a licensed street-level provider, review tile privacy and network requests, cost, credentials, and obtain explicit authorization. Real GPS/production remain disabled.

## Provider evaluation
Google Maps Android SDK requires enabled billing and restricted credentials: https://developers.google.com/maps/documentation/android-sdk/usage-and-billing . MapLibre Native is open source but needs a separate data source and review of tile usage terms: https://github.com/maplibre/maplibre-native . Public OSM raster tiles prohibit offline use: https://operations.osmfoundation.org/policies/tiles/ . Prefer evaluating MapLibre with a licensed or self-hosted dataset for street-level maps; no provider enabled yet.
