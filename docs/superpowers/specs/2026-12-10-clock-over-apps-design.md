# Clock over apps: Design

**Date:** 2026-12-10

## Intent

The owner wants to tell the time while watching anything: a small clock, text only, in the top-right corner of
the screen, shown over every app and hidden while Glass TV's own home screen is in front (it has its own big
clock). The request said "top eight"; it is read as "top right".

## Route: the accessibility service already running, not a new overlay permission

The first idea was a `SYSTEM_ALERT_WINDOW` window from a new foreground service. It is not used:

- `HomeKeyService` already draws over any app (`TYPE_ACCESSIBILITY_OVERLAY`, for the sleep timer and the Home
  Assistant pop-ups), is started by Android at boot, and is restarted by it if the process dies. It is enabled
  by `build-and-install.sh` on every install.
- An accessibility overlay needs no extra permission, no `appops` grant, no foreground notification, and no new
  service (AGENTS.md: "no new background services").

So the clock is one more window owned by `HomeKeyService`. If the service is off, there is no clock, the same as
for the sleep-timer overlay.

## Behaviour

| Situation | Clock |
|---|---|
| Any app in front (video, Settings, Glass TV's own Settings or Weather screens) | Shown |
| Glass TV's home screen resumed (`MainActivity.onResume` .. `onPause`) | Hidden |
| Screen off, or a screensaver running (`ACTION_DREAMING_STARTED`) | Hidden |
| `"overlay_clock": false` in config.json, or the switch in Launcher Settings → Widgets is off | Hidden |

- Text only: `TextClock`, `h:mm` with a smaller AM/PM beside it on the same baseline (10 sp, "2:48 PM", since 4.5.1) or `HH:mm` following the TV's 12/24-hour setting,
  bold Outfit (wght 700, since 4.5.1), 17 sp (20 sp before 4.5.2), white at 85 %, a soft black shadow so it reads over bright video. No background.
- Top right, 24 dp from the top and 40 dp from the right edge (inside the TV safe area).
- Not focusable, not touchable: the remote keeps driving the app below.
- Burn-in: every hour the window moves by up to 3 dp in a four-step cycle. Nothing else.
- `TextClock` updates itself once a minute from the system's time tick. A 10-minute check while shown applies
  the shift and re-attaches the window if a display-mode change removed it (as the timer overlay does).

## How the service knows Home is in front

`MainActivity.onResume` / `onPause` call `HomeKeyService.setHomeInFront(true/false)`. The flag is static, so it
is right even when the service connects after the launcher (after a boot). `onPause` also re-reads the setting,
so a theme pushed with `tools/theme.sh` takes effect the next time Home goes behind an app.

## Pieces

- `OverlayClock` (plain Java, JVM-tested): the config key and default, the show/hide decision, the burn-in
  shift step.
- `ClockOverlay` (Android): the window, the screen/dream receiver, the 10-minute check.
- `HomeKeyService`: owns one `ClockOverlay`; `setHomeInFront`, `overlayClockChanged`.
- `LauncherSettingsActivity`: "Clock over apps" switch in Widgets.

## Light-weight rules kept

No new service, permission, library or network use. One `TextView` window and one receiver, nothing running
while the screen is off. Version 4.5.0 (versionCode 8).
