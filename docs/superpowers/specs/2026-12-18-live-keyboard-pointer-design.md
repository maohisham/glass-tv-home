# Live keyboard and pointer from Home Assistant: Design

**Date:** 2026-12-18
**Builds on:** [2026-11-20-home-assistant-link-design.md](2026-11-20-home-assistant-link-design.md)

## Intent

The owner wants to type to the Shield from a Home Assistant dashboard on every keystroke, and move a pointer
like the Shield phone app does. Typing through ADB, one key per call, was too slow. No extra box (Raspberry
Pi, NUC) and no copy of the Shield app's protocol.

## What the owner sees

A keyboard and touchpad page in Home Assistant's TV pop-up (`/config/www/tv-keyboard.html`, outside this
repo). Each keystroke replaces the text of the field focused on the TV. Swiping on the pad moves an arrow
cursor on the TV (frosted glass like the rest of Glass TV: soft translucent fill, light rim, faint dark edge and shadow so it shows on bright and dark screens); a tap
clicks where the arrow's tip is, two fingers scroll. It hides 6 seconds after the last move.

## How

- Commands arrive over the existing link as `glasstv_command` events, routed by `HaCommandRouter` prefix:
  `kbd.set {text}`, `kbd.enter`, `kbd.back`, `mouse.move {dx,dy}`, `mouse.click`, `mouse.scroll {dy}`,
  `mouse.show`, `mouse.hide`.
- `HaInputCommands` (plain Java, tested) checks the data: text must be a string, cut at 500 characters; steps
  must be finite numbers, rounded and clamped to ±400. Bad data is ignored and logged **without** the text,
  which can be a password.
- `RemoteInput` (in `HomeKeyService`, the accessibility service already enabled for the Home key and the
  overlays) does the Android part: `ACTION_SET_TEXT` on the input-focused node, `ACTION_IME_ENTER` (Android
  11+), the global Back action, an accessibility-overlay arrow (`PointerArrowView`), and `dispatchGesture` taps and swipes.
- `PointerMath` keeps the pointer on screen and puts the arrow's tip, not its centre, on the tap point.
- `GlassKeyboardService` (4.9.0) is a keyboard with no keys on screen. Selected once, it gives `kbd.set`,
  `kbd.enter` the app's real input connection (`ImeTyper`), so typing works in apps that draw their own screen.
  Tried first by `RemoteInput`; the accessibility route stays as the fallback. `KeyboardSwitch` (4.10.0)
  makes it automatic: when typing finds no field, switch to it with `SoftKeyboardController.switchToInputMethod`
  (API 30, no permission), then give the user's keyboard back after 45 s idle or an OK/Enter press on the remote. Mau chose this over an ADB
  fallback. It is an extra service, which this repo discourages, and the remote can't type while it is selected.
- No new network use, no new Android permission (the keyboard service is declared with the system's
  `BIND_INPUT_METHOD` permission, which only the system holds). The accessibility service config gains
  `canPerformGestures`, a capability of that service, which Android asks the owner to grant by switching the
  service off and on once after the update.

## Limits

- Fields that refuse `ACTION_SET_TEXT` (some games, custom keyboards) ignore typing.
- Enter needs Android 11 or newer (the Shield runs 11).
- Taps and scrolls are touch gestures: they work only in apps that take touch input. The pointer is drawn,
  not a real mouse cursor, so apps see no hover.
- On Android 11, if the accessibility service is cut off while a gesture is running (for example by
  `uiautomator`, switching the service off, or an update), the system process can crash and restart
  (`MotionEventInjector.notifyService`, an Android bug). Gestures are kept short and never stacked to make this
  rare; don't run `uiautomator` on the TV while using the pointer.
