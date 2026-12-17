# Pick speakers from a list: Design

**Date:** 2026-12-17
**Builds on:** [2026-12-17-speaker-now-playing-design.md](2026-12-17-speaker-now-playing-design.md)

## Intent

Typing `media_player.living_room_speaker_ma` with a TV remote is hard. The owner wants **Speakers to show** to
be a list of the speakers Home Assistant knows, with a checkbox each.

## What the owner sees

Launcher Settings → Home Assistant → **Speakers to show** opens a list of every `media_player` in Home
Assistant, sorted by name. Each line is the name, with "group" for a player that lists members and
"offline" for one that is unavailable, and the entity id on a second line (several devices share one
name, such as three "Bedroom Smart Clock"). The ones already chosen are ticked. **Save** stores the ticked
ids in the same setting as before (`ha_speakers`); **Cancel** changes nothing. The row's subtitle shows the
names of the chosen speakers.

When the link to Home Assistant is not connected, or Home Assistant does not answer within 8 seconds, the
row says so and opens the old text box instead, so it still works without the link.

## How the list is fetched

Over the existing WebSocket link: one `render_template` that renders the players as JSON
(`id`, `name`, `group`, `offline`), then `unsubscribe_events` right after the first answer. No new
connection, no REST call, the token stays on the link to the owner's Home Assistant. The answer is
checked like everything else: ids must match `media_player\.[a-z0-9_]+`, names are cleaned and cut, at most
200 players.

Ids that are already chosen but that Home Assistant no longer lists are kept (shown ticked at the end of the
list, named by their id), so a speaker that is briefly missing is not dropped silently. Up to 16 speakers.
