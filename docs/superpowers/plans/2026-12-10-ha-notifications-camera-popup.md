# Home Assistant notifications and camera pop-up: Plan

Spec: [../specs/2026-12-10-ha-notifications-camera-popup-design.md](../specs/2026-12-10-ha-notifications-camera-popup-design.md).
Tests first for every task (JVM tests in `launcher/app/src/test`), one commit per task.

1. **Commands keep event data.** `HaMessages.Command.data` holds the event's whole data object (never null).
   Test: `HaMessagesTest.commandKeepsTheWholeEventData`, `commandBuiltWithoutDataHasEmptyData`.
2. **Request validation and URL building.** `HaPopupRequest`: image path rules, camera entity rule, text and
   seconds clamps, `urlFor` / `streamUrl` / `stillUrl` with the same-host re-check, `Notification.from`,
   `Camera.from`. Test: `HaPopupRequestTest` (including `//evil.example/x`, `/api/../x`, encoded forms).
3. **MJPEG frame parser.** `MjpegReader` with both boundary forms, with and without `Content-Length`, and the
   size limits. Test: `MjpegReaderTest`.
4. **Notification handler and text card.** `HaPopupCommands` (`notify.show` / `notify.hide`, warnings without
   payload), `HaHttp` (request, head, chunked, limits), `HaPopups` notification card, registration in
   `HomeKeyService`, Back closes pop-ups. Tests: `HaPopupCommandsTest`, `HaHttpTest`, `HaPopupsTest`.
5. **Live camera card with still fallback.** `HaCameraFeed` (live first, stills on failure, stop on
   401/403/404, backoff), `camera.show` / `camera.hide` in `HaPopupCommands`, camera card in `HaPopups`.
   Tests: `HaCameraFeedTest`, `HaPopupCommandsTest` camera cases.
6. **Docs and version.** `docs/home-assistant.md` (commands, YAML examples), `docs/TROUBLESHOOTING.md`,
   README feature line, version 4.4.0 (versionCode 7).

Done when `./gradlew testReleaseUnitTest assembleRelease` passes in CI, the APK stays under 400 KB, and a PR is
open.
