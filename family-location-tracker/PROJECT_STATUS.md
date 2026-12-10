# Project status — 2026-12-10
Phase 0 documentation and repository scaffold drafted. Phase 1 Android build scaffold drafted, NOT verified. A dependency-free portion of Phase 3 (adaptive tracking policy) implemented early because the Android SDK is unavailable in this environment. No actual GPS or Firebase integration.

## Verified
37 standalone Kotlin engine checks passed with kotlinc 1.9.0 and JDK 21. See docs/CORE_TEST_RESULTS.txt. No Android SDK, Gradle installation or connected GitHub repository confirmed. No GitHub Actions run, emulator/device test, APK, cloud deployment or security rules test.

## Next task
1. Push/extract repository and run GitHub Actions or local Android build. Fix any toolchain issues; generate official Gradle wrapper. Re-run core checks with pinned Kotlin/JDK. Verify offline simulator on a Pixel. Do not mark Phase 1 accepted until these pass.
2. Implement Android adapter in a separate branch, initially local-only: explicit consent, runtime permission flow, foreground notification, lifecycle-safe location requests and activity transitions. Validate on two Pixels before cloud.
3. Implement private pairing, backend security emulator tests and offline queue with revocation. No live cloud use until approved.

## Open decisions
Pixel models/Android versions unknown; confirm tracking presets and quiet hours, history retention (30 vs 90 days), pairing flow, map/API billing setup, and notification behavior. Balanced is default (15s driving/30s walking/10min stationary); responsive is optional (5s/10s/60s) and not user-confirmed. No inference of sleep from motion alone. Initial app ID is a placeholder; choose permanent ID before distributing signed APKs.
