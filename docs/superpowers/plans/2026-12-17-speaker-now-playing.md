# Speaker now playing on the home screen: Plan

Spec: [../specs/2026-12-17-speaker-now-playing-design.md](../specs/2026-12-17-speaker-now-playing-design.md).
Tests first (JVM tests in `launcher/app/src/test`).

1. **Pure logic, `HaSpeaker`.** `entities(String)` (validate, dedupe, at most 8), `template(List)`,
   `State.from(Object)` (title fallback for bare stream ids, artist or speaker name, picture path checked by
   `HaPopupRequest.imagePath`), `serviceCall(id, service, entity)` (four services only), and
   `choose(localPresent, localPlaying, speakerPresent, speakerPlaying)`. Test: `HaSpeakerTest`.
2. **Messages.** `HaMessages.renderTemplate`, `HaMessages.unsubscribe`, and `parse` returning a `TEMPLATE`
   incoming (id plus result) for `render_template` events. Test: `HaMessagesTest`.
3. **Link.** `HaLink` subscribes while Home is in front and the link is up, unsubscribes otherwise, hands
   each result to one listener on the main thread, and sends button presses. `HomeKeyService.setHomeInFront`
   tells it.
4. **Card.** `MainActivity` keeps the TV's own media and the speaker side by side, picks with
   `HaSpeaker.choose`, routes buttons, shows Stop only for the speaker, loads speaker art off the main thread.
   New `ic_stop` vector.
5. **Setting and docs.** Launcher Settings → Home Assistant → "Speakers to show" (`ha_speakers`);
   `docs/home-assistant.md`, `themes/README.md`; version 4.6.0 (versionCode 13; 12 is taken by PR 5).

Done when `./gradlew testReleaseUnitTest assembleRelease` passes in CI and a PR is open.
