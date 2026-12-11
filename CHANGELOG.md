# Changelog
## 0.1.0 — 2026-12-10
- Added requirements, architecture, tracking policy, security plan, test gates and cost estimates.
- Implemented standalone adaptive Kotlin engine, balanced and responsive presets, event transitions, heartbeat and location separation, history deduplication, pause behavior and low-battery cadence.
- Ran 37 standalone checks successfully; captured output.
- Drafted Android Compose offline simulator, Gradle configuration and GitHub CI. Android build/device tests pending; no live tracking, hosting or cloud integration.

## 0.2.0 — Phase 2 local tracking candidate (2026-12-11)
- User reported successful 0.1.0 CI build after explicit core State import and workflow fixes. Preserve existing root CI and pinned toolchain.
- Add native consent-gated foreground location service, Fused Location Provider, motion transition and periodic activity callbacks, permission/notification gates, local-only diagnostics and stop/clear behavior. Keep simulator.
- Add LocalSession adapter and 12 checks; 49 total standalone checks passed. No Android build or physical device validation in authoring environment.
- No cloud, location database, background permission, auto-start, quiet hours, geofencing or live boost in native mode. See Phase 2 acceptance checklist.
