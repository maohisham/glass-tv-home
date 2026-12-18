# Pointer settings, drag, long-press and double-tap: Design

**Date:** 2026-12-18
**Builds on:** [2026-12-18-live-keyboard-pointer-design.md](2026-12-18-live-keyboard-pointer-design.md)

## Intent

Mau wants three additions to the live pointer: settings for how it feels, click-and-drag (so sliders and seek
bars work), and long-press and double-tap.

## What the owner sees

- **Launcher Settings, "Pointer":** three sliders, applied at once (the arrow shows while a slider moves):
  speed 50 to 300 % (default 100), size 70 to 200 % (default 100), opacity 30 to 100 % (default 100).
  Stored in `config.json` as `pointer_speed`, `pointer_size`, `pointer_opacity`.
- **Touchpad card:** hold a finger still for about 0.45 s (a short buzz where the phone allows), then move: that
  drags. Lifting without moving is a long press. Two quick taps are a double-tap.

## How

- New commands (prefix `mouse`, same router): `mouse.down`, `mouse.drag {dx,dy}`, `mouse.up`, `mouse.longclick`,
  `mouse.doubleclick`. Numbers are validated like `mouse.move` (finite, rounded, clamped to ±400).
- `DragSession` (plain Java, tested) is a state machine over accessibility "continued strokes"
  (`StrokeDescription.willContinue`, API 26): `down` starts a stroke that does not end; each next stroke
  continues it, dispatched only after the previous one completed; `up` sends the last one. Moves that arrive
  while a stroke is running are merged into one (latest position wins), so a fast finger never stacks gestures.
- A `down` that is released without moving is held for at least 650 ms in total, so apps see a long press and
  not a tap.
- While a drag is on, `mouse.click`, `mouse.scroll` and a second `mouse.down` are ignored, and the pointer
  moves with the drag. No `mouse.drag` for 10 s lets go by itself, so a lost `mouse.up` cannot leave the
  finger "down". Stopping the service lets go first.
- `mouse.longclick` is one stroke held 700 ms at the pointer. `mouse.doubleclick` is one gesture with two 50 ms
  strokes 120 ms apart. A plain `mouse.click` that follows another within 350 ms and 24 px skips the "click
  the item" shortcut and is sent as a real touch, so two quick taps from the card are a double-tap to apps.
- Speed scales `mouse.move` and `mouse.drag` steps on the TV (`PointerSettings`); size and opacity redraw the
  arrow. `HomeKeyService.pointerSettingsChanged()` (as the clock switch does) applies them live.
- Scroll-vs-tap rule stays: scroll still goes through `ScrollAccumulator` (70 px), and drag never starts a
  tap-length stroke on its own (the first stroke is the "press", then moves of any size continue it).

## Approaches considered

1. **Continued strokes (chosen).** Real touch drag; works in any app that takes touch. Needs one stroke at a time.
2. One long swipe sent at `up` (from the down point to the up point). Simple, but the drag only happens after the
   finger lifts and sliders cannot follow it live. Rejected.
3. Node actions (`ACTION_SET_PROGRESS`, scroll-forward). Works only on apps that expose them. Not general.

## Limits

- Needs a touch-capable app. Apps built only for the remote ignore touch drags, as with taps.
- Each stroke is 16 to 100 ms; very fast flicks lag a little behind the finger.
- Android 11's accessibility gesture crash (see the first spec) is why strokes are never stacked and a drag
  always ends.
- No new permission, service or network use.
