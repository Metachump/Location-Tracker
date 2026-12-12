# Phase 5.4 · Street map evaluation

## Approved prototype

The user approved MapLibre Native for a fictional, offline debug prototype only. In the signed-out synthetic lab on an Android emulator, tap **Explore fictional streets offline**. No Firebase emulator or account is needed. Pan, use the zoom buttons and reset the view. Back returns to the lab. Opening the prototype is unavailable during a signed-in session. The Phase 5.3 member map is unchanged.

The prototype uses MapLibre Native Android 13.8.0 in offline mode. Kotlin generates inline GeoJSON and a local style. Android draws the labels with the system font. No PMTiles archive, real street data, external tiles, provider credentials or member samples are involved. The lab manifest removes the location and Wi-Fi state permissions added by the library. The lab retains Internet permission for the existing Firebase emulator.

## Dataset decision still open

Choose the renderer separately from the data supplier. A request for a street tile can reveal the area being viewed even when it contains no member identifiers. Keep the map offline by default. Preserve the geographic overview when street data is absent or unusable.

| Option | Implications for this project |
| --- | --- |
| [MapLibre Native with a local PMTiles archive](https://maplibre.org/maplibre-native/android/examples/data/PMTiles/) | The Android renderer can load an archive from local storage or app assets. Local styles, fonts, sprites and data avoid routine tile requests. The archive must be supplied and updated separately. Test storage and memory on both Pixels. |
| MapLibre with a hosted tile service | Reduces on-device storage, but the service can observe viewport requests. Requires separate terms, privacy, retention, credential and usage-cost review. |
| [Google Maps SDK for Android](https://developers.google.com/maps/documentation/android-sdk/usage-and-billing) | Requires an enabled billing account and credentials. Excluded from the current offline trial. |

Do not populate an archive from the [public OpenStreetMap raster service](https://operations.osmfoundation.org/policies/tiles/). Its policy prohibits offline use. For any future OSM-derived dataset, verify the supplier's redistribution terms, [attribution and ODbL requirements](https://www.openstreetmap.org/copyright) before packaging.

## Validation and next gates

Android 15 AOSP on Tracker35 rendered the neighborhood in airplane mode with Wi-Fi, mobile data and location off and no IP route. Pan, zoom buttons, reset, portrait to landscape rotation, resuming the activity and Back worked. APK inspection confirmed no coarse or fine location permission in the lab and no Internet permission in the main app. This is an offline functional check, not a packet capture. The universal lab debug APK was approximately 90 MB. Measure device-specific delivery size before considering integration in the main app.

Run `:emulatorlab:testDebugUnitTest` to check that style sources are inline, layers resolve and polygon rings close. Before testing a real archive, select a licensed data source and obtain separate approval. The remaining gates are:

- Test missing or corrupt local archives and return to the offline overview. Preserve the existing sharing controls.
- Keep synthetic member rendering subject to the same authorization and expiry policy. Never infer a member's location from the camera or street dataset.
- Before adopting a real dataset, measure storage, launch time and memory on both phones, verify attribution, audit outbound traffic and document how a user replaces or removes the archive.
