# Pick speakers from a list: Plan

Spec: [../specs/2026-12-17-speaker-picker-design.md](../specs/2026-12-17-speaker-picker-design.md).
Tests first (JVM tests in `launcher/app/src/test`).

1. **Pure logic in `HaSpeaker`.** `listTemplate()`, `Choice.list(Object)` (JSON array or its text; checked,
   sorted, capped), `Choice.label()`, `pickerItems(choices, current)` (adds chosen ids HA no longer lists),
   `ticked(items, current)`, `chosen(items, ticked)`, `summary(items, current)`; `MAX_ENTITIES` 16.
   Test: `HaSpeakerTest`.
2. **Link.** `HaLink.listSpeakers(callback)`: one `render_template`, unsubscribe after the first answer;
   false when the link is not connected.
3. **Settings.** The "Speakers to show" row opens a multi-choice dialog; falls back to the text box when the
   link is down or no answer comes within 8 s.
4. **Version** 4.7.0 (versionCode 14); `docs/home-assistant.md`.
