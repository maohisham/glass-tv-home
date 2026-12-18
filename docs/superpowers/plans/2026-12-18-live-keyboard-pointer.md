# Live keyboard and pointer: Plan

Spec: [../specs/2026-12-18-live-keyboard-pointer-design.md](../specs/2026-12-18-live-keyboard-pointer-design.md).
Tests first (JVM tests in `launcher/app/src/test`).

1. **Parsing and limits in `HaInputCommands`**, behind a `Target` interface; `PointerMath.move` and
   `PointerMath.dotOrigin`. Test: `HaInputCommandsTest`.
2. **`RemoteInput`** implements `Target` with accessibility actions, a glass-look overlay arrow (`PointerArrowView`, tip on the tap point: `PointerMath.tipOrigin`) and `dispatchGesture`.
   `PointerOverlay` holds the one dot window from `addView` until `removeView` (test: `PointerOverlayTest`):
   checking `isAttachedToWindow` added a new window on every fast move, leaving stuck dots.
   `GestureGate` runs one tap or scroll at a time and none after the service stops (test: `GestureGateTest`):
   Android 11's system process crashes if a gesture ends after the service was cut off.
3. **Wiring.** Register `kbd` and `mouse` in `HomeKeyService.onServiceConnected`; hide the dot on unbind.
   `canPerformGestures="true"` in `res/xml/home_key_service.xml`.
3b. **More apps.** `mouse.click` first clicks the clickable item under the pointer (`NodeHit`, test:
   `NodeHitTest`), then falls back to the tap gesture. `kbd.*` also looks for an editable field with
   accessibility focus, and logs when there is no field at all.
3c. **Keyboard.** `ImeTyper` (test: `ImeTyperTest`) + `GlassKeyboardService` + manifest entry; `RemoteInput` tries it
   before accessibility.
3f. **Responsiveness.** Measured on the Shield (`TvHome.Latency`, `LatencyStats`): the TV waits 0.1 to 7 ms and
   handles a move in under 1 ms; the TV to Home Assistant ping is 23 to 33 ms; commands arrive every 40 to 140 ms
   with stalls up to 0.8 s before they reach the TV. So: `PointerSmoother` glides the arrow between moves and
   redraws at most once per frame (test: `PointerSmootherTest`); the text field is found with
   `findFocus` instead of fetching the window tree; the touchpad card sends once per animation frame with a
   timestamp (`age` in the log is how old a command is when the TV acts on it).
3e. **Scroll steps.** `ScrollAccumulator` (test: `ScrollAccumulatorTest`) adds up small `mouse.scroll` steps and sends
   one swipe of at least 70 px (`PointerMath.swipe` moves its start in near a screen edge so it keeps that length): a swipe shorter than the touch slop is a tap to the app under the pointer.
3d. **Automatic keyboard.** `KeyboardSwitch` (test: `KeyboardSwitchTest`) + `SystemKeyboard`; `RemoteInput` engages
   it when typing finds no field (it only ever gives back the user's own keyboard, never the TV's remote-service
   keyboard that took over on the Shield; every switch is logged as `TvHome.Keyboard`) and releases on idle or an OK/Enter press (`HomeKeyService.onKeyEvent`).
4. **Docs** in `docs/home-assistant.md`; **version** 4.13.1 (versionCode 25).
5. **On the Shield:** `adb install -r`, switch the Home key service off and on, then try typing in a search
   field and moving, tapping and scrolling with the pointer.
