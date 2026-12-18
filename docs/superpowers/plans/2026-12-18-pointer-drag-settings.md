# Pointer settings, drag, long-press and double-tap: Plan

Spec: [../specs/2026-12-18-pointer-drag-settings-design.md](../specs/2026-12-18-pointer-drag-settings-design.md).
Tests first.

1. `PointerSettings` (test: `PointerSettingsTest`): parse and clamp the three values, scale a step.
2. `DragSession` (test: `DragSessionTest`): down, merged moves, up, long-press hold, cancel, idle timeout.
3. `HaInputCommands` + tests: `mouse.down/drag/up/longclick/doubleclick`.
4. `RemoteInput`: sink for `DragSession`, long/double gestures, settings applied; `PointerArrowView` size/opacity.
5. `LauncherSettingsActivity` "Pointer" section; `HomeKeyService.pointerSettingsChanged()`.
6. HA card `www/tv-remote-card.js` (backed up first, resource `?v=N` bumped).
7. Docs (`docs/home-assistant.md`), version 4.14.0 (versionCode 26).
8. Install on the Shield (check `default_input_method` first), PR, Mau tries it before merging.
