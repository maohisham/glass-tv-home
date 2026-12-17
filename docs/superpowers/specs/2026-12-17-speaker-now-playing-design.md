# Speaker now playing on the home screen: Design

**Date:** 2026-12-17
**Builds on:** [2026-11-20-home-assistant-link-design.md](2026-11-20-home-assistant-link-design.md)
**Mockup approved:** variant C, "on the Glass TV home screen only"
(https://claude.ai/artifact/KV88zodaKmtRXbhFmjdBxw).

## Intent

When the living room speaker plays, the owner wants to see it on the TV and stop it from the remote. The
owner chose the home-screen-only variant: nothing is drawn over other apps, and the remote reaches the
controls with normal D-pad focus. It must also show when the speaker plays as part of a speaker group.

## What the owner sees

The home screen already has a Now Playing card (below the weather pill) for media playing on the TV itself.
The speaker uses that same card:

- Art (when Home Assistant has a picture on its own host), title, and a second line: the artist, or the
  speaker's name when there is no artist.
- Previous, Play/Pause, Next, and a new **Stop** button. Stop shows only for the speaker.
- A radio stream whose title is only the stream's id (what Music Assistant reports) shows "Radio stream".
- Hidden when the speaker is idle, off, stopped or unavailable, and when the "Now Playing" widget switch is off.
- When both the TV and the speaker have something: a source that is playing beats a paused one; on a tie the
  TV's own media wins.

## Which speaker

A new Home Assistant setting, **Speakers to show** (`ha_speakers` in `config.json`): one or more
`media_player.*` entity ids, separated by commas or spaces. Empty (the default) turns the feature off. A
player counts when it is one of those entities **or** its `group_members` attribute contains one of them, so a
Music Assistant or Sonos-style group that includes the speaker counts too. Google Cast groups do not list
their members in Home Assistant; to include one, add the group's own entity id to the list.

When several players match: playing beats paused, then the one with the most group members (the group rather
than its member, since the group is what is playing). Stop and Pause act on that player, so stopping a group
stops the whole group.

## How it works

- One Home Assistant `render_template` subscription over the existing WebSocket link. The template (built in
  `HaSpeaker`, from entity ids that passed `media_player\.[a-z0-9_]+`) picks the player and renders a small
  JSON object (entity, state, name, title, artist, content id, picture path). Home Assistant re-renders it
  when a media player changes and only sends it when the result changes, so nothing is polled.
- Subscribed only while the Glass TV home screen is in front; unsubscribed when another app opens, so nothing
  runs while another app is in front.
- Buttons send `call_service` for `media_player.media_play_pause`, `media_stop`, `media_next_track` or
  `media_previous_track`, only to the matched entity, only on the link to the owner's Home Assistant.
- `render_template` and `call_service` need the token's user to be an administrator, like the existing
  `fire_event`; a refusal is logged once and the card stays hidden.

## Security

- The token goes only to the configured Home Assistant host (the existing link, and picture fetches built by
  `HaPopupRequest.urlFor`).
- A picture is used only when it is a path on the Home Assistant host passing `HaPopupRequest.imagePath`
  (`//host`, `..`, schemes and the rest are refused). A full URL to another host is ignored, not fetched:
  no token and no traffic leave the home network for album art.
- The template only contains validated entity ids; nothing from Home Assistant's answer is ever put back into
  a template or a service call except the entity id, which is validated again.

## Light-weight rules kept

No new service, permission, library, manifest change or app the TV depends on. Network use only on the
existing link, only while Home is in front, plus one picture fetch per track change.
