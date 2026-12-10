# Home Assistant notifications and camera pop-up: Design

**Date:** 2026-12-10
**Builds on:** [2026-11-20-home-assistant-link-design.md](2026-11-20-home-assistant-link-design.md), section 7
("Leaving room for the camera").

> The approved design and plan were written in an earlier session and did not reach the repository. This file
> records the design as built, from that session's summary: six tasks, tests first, the HA token never sent
> off-host, and a live camera that depends on no other app.

## Intent

Home Assistant (HA) can already drive the sleep timer over the launcher's WebSocket link. The owner wants HA to
put things on the TV screen over any app: a short notification card, and a pop-up of a camera (the front door
when motion is detected).

## Commands (event `glasstv_command`, optional `device` as before)

| `command` | Data | Effect |
|---|---|---|
| `notify.show` | `title`, `message`, `image` (path on HA), `seconds` (3–120, default 10) | Small card bottom-right (280 dp, thumbnail left, 2 message lines); needs at least one of title, message, image. A new card replaces the old one. |
| `notify.hide` | — | Removes the card. |
| `camera.show` | `entity` (`camera.*`, required), `title`, `seconds` (5–300, default 30) | Picture-in-picture bottom-right, 320 × 180 dp; the notification moves just above it. |
| `camera.hide` | — | Closes it and stops the stream. |

Back on the remote closes any shown pop-up; with none shown it goes to the app as before.

## Security

- Every URL is the validated HA base (`HaAddress.toHttpBase`) plus a checked path, built in `HaPopupRequest`.
- `image` must start with exactly one `/`. Refused: `//host`, any scheme, backslashes, whitespace and control
  characters, `#`, broken or double percent-encoding, and `.` / `..` segments, also when percent-encoded
  (`/api/%2e%2e/x`). The joined URL is parsed again and must name the same host and port.
- A refused image drops the picture, keeps the text, and logs a warning without the payload.
- `camera.*` entity IDs must match `camera.[a-z0-9_]+`.
- Requests never follow redirects, so the `Authorization` header cannot be carried to another host.

## Transport

- `HaHttp`: a minimal blocking HTTP/1.1 GET over a plain or TLS socket, like `WebSocketClient`. Using a raw
  socket keeps the app's cleartext policy unchanged (a LAN HA on `http://` still works, as for the link; public
  hosts are `https://` only, enforced by `HaAddress`). Handles `Content-Length`, chunked, and read-to-close.
- `MjpegReader`: reads frames from `multipart/x-mixed-replace`. Accepts both `--boundary` and HA's own form
  (HA declares `boundary=--frameboundary` and writes `--frameboundary`). Uses `Content-Length` when present,
  otherwise reads from JPEG SOI to EOI. Bounded: 4 MB per frame, 64 KB of junk between parts.
- `HaCameraFeed`: live `/api/camera_proxy_stream/<entity>` first; on refusal, a non-MJPEG answer, or a broken
  stream, falls back to `/api/camera_proxy/<entity>` every 2 s (backing off to 15 s while failing). 401, 403 or
  404 on the still stops it with "Camera unavailable". HLS was ruled out earlier: a video library would break
  the 400 KB limit, and handing off to another app would make the pop-up depend on it.

## UI

`HaPopups`, owned by `HomeKeyService`, draws two `TYPE_ACCESSIBILITY_OVERLAY` windows (not focusable, not
touchable) like the timer overlay. Pictures are decoded off the main thread, sampled down to the card width,
RGB_565, at most about 10 live frames a second. Nothing runs while no card is shown; closing a card stops its
thread and socket.

## Light-weight rules kept

No new service, permission, library or manifest change. Network use only to the owner's HA, only while a
card is shown (plus the existing link).

## Revision after the first try on the Shield

The owner found the first cards (360 dp notification with a full-width picture, 480 dp camera top-right) too big and
intrusive. Both are now small bottom-right corner cards with no dimming; sizes are constants in `HaPopups`.
