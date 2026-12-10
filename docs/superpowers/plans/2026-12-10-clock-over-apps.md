# Clock over apps: Plan

Spec: [../specs/2026-12-10-clock-over-apps-design.md](../specs/2026-12-10-clock-over-apps-design.md).
Tests first (JVM tests in `launcher/app/src/test`).

1. **Decision logic.** `OverlayClock.enabled(JSONObject)` (default on, only a JSON `false` turns it off),
   `OverlayClock.visible(enabled, homeInFront, screenOn, dreaming)`, `OverlayClock.shiftDp(nowMs)` (hourly
   four-step cycle within 0..3 dp). Test: `OverlayClockTest`.
2. **The window.** `ClockOverlay`: `TextClock` in a `TYPE_ACCESSIBILITY_OVERLAY` window, top right; screen
   off/on and dream start/stop receiver; 10-minute re-attach and shift check while shown.
3. **Wiring.** `HomeKeyService` owns it; `MainActivity.onResume`/`onPause` report Home in front; Launcher
   Settings switch "Clock over apps" saves `overlay_clock` and tells the service.
4. **Docs and version.** README feature line, `themes/README.md` key, USER_GUIDE, TROUBLESHOOTING entry,
   version 4.5.0 (versionCode 8).

Done when `./gradlew testReleaseUnitTest assembleRelease` passes in CI and a PR is open.
