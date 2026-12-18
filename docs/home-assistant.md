# Home Assistant link

Glass TV can keep one connection open to your own Home Assistant (HA). Through it, HA can start, change and
cancel the **sleep timer** and see what the timer is doing, show a **notification card** on the TV, and pop up
a **live camera** (for example the front door when someone rings), and show what a **speaker** is playing on
the home screen with buttons to pause or stop it. You set it up once.

It is **off by default**. With it off or not set up, the launcher makes no connection to anything but the
weekly places pictures. When it is on, the only place it talks to is the HA address you typed in: the
notification pictures and the camera also come from that address, and nothing else.

## What you need

- The **Home key service** switched on (it is the always-running part that holds the connection and draws the
  timer over other apps). Install with `HOME_KEY_SERVICE=1 launcher/build-and-install.sh`, or switch it on in the
  TV's Accessibility settings.
- A **long-lived access token** from a Home Assistant user. Create it in HA: your profile → **Security** →
  **Long-lived access tokens** → **Create token**. The user needs to be an **administrator**, because HA only
  lets administrators fire and listen to custom events over the connection.

## Set it up on the TV

1. On the TV open Glass TV's **Launcher Settings** (long-press the Settings pill) → **Home Assistant**.
2. **Address**: where HA is on your network, for example `http://homeassistant.local:8123`, or an
   `https://` address. Without a port, `http` addresses use HA's usual `8123`. You can paste the address from
   your browser: anything after the host (a dashboard page, a query) is dropped. Plain `http://` is only accepted for addresses inside your home network (a private IP,
   `localhost`, or a name ending in `.local` or `.lan`); anything on the internet must use `https://`.
3. **Access token**: type it, or put it in a file and push it so you do not have to type about 180
   characters with a remote. Save the token as the only text in `ha-token.txt`, then push it into the app's files
   folder:

   ```sh
   adb push ha-token.txt /sdcard/Android/data/com.gathin.tvhome/files/ha-token.txt
   ```

   The launcher reads the file the next time the link starts or settings change, keeps the token in its own
   private storage, and **deletes the file**. The token is never written into `config.json`, never logged, and
   never shown in full on screen.
4. **Device name** (optional): a name for this TV, `tv` by default. Use it when you have several TVs.
5. Switch on **Link to Home Assistant**. The **Status** line shows *Connecting…* and then *Connected*.

## Commands: Home Assistant to the TV

Fire the event `glasstv_command` (from a script, an automation, or **Developer tools → Events**):

| `command` | `minutes` | What happens |
| --- | --- | --- |
| `timer.start` | 1 to 720 | Starts a countdown of that length. A running timer is restarted at that length. |
| `timer.cancel` | not used | Stops the timer and removes the countdown from the screen. |
| `timer.add` | 1 to 720 | Adds time to the running timer. If none is running, starts one of that length. Never above 720 minutes. |
| `timer.subtract` | 1 to 720 | Removes time from the running timer, never below 1 minute left, and never ends it. Does nothing if no timer is running. |
| `timer.status` | not used | The TV reports its timer state right now. |

Add `"device": "<name>"` to talk to one TV only; without it every linked TV obeys. Names are compared ignoring
upper and lower case. `minutes` must be a whole number (`30` or `30.0` are both fine). Commands with a missing, zero, negative,
fractional (`4.5`) or text `minutes`, and commands the
launcher does not know, are ignored.

When the timer reaches zero the TV goes to sleep, even if you are in another app.

Example scripts (**Settings → Automations & scenes → Scripts → Add script → Edit in YAML**):

```yaml
sleep_tv_30:
  alias: Sleep TV in 30 minutes
  sequence:
    - event: glasstv_command
      event_data:
        command: timer.start
        minutes: 30

tv_timer_more:
  alias: TV timer plus 15 minutes
  sequence:
    - event: glasstv_command
      event_data:
        command: timer.add
        minutes: 15

tv_timer_less:
  alias: TV timer minus 15 minutes
  sequence:
    - event: glasstv_command
      event_data:
        command: timer.subtract
        minutes: 15

tv_timer_off:
  alias: Cancel TV sleep timer
  sequence:
    - event: glasstv_command
      event_data:
        command: timer.cancel
```

## Notifications on the TV

Fire `glasstv_command` with `command: notify.show` to show a small card in the bottom-right corner, over any app. It does not dim or cover the picture: about 280 dp wide, a bold title line, up to two lines of message, and the image as a small thumbnail on the left.

| Field | | |
| --- | --- | --- |
| `title` | optional | Up to 80 characters, in bold. |
| `message` | optional | Up to 400 characters. |
| `image` | optional | A picture **on your Home Assistant**, given as a path that starts with `/`: `/local/door.jpg` (a file in HA's `www` folder) or `/api/camera_proxy/camera.front_door` (a camera's current picture). |
| `seconds` | optional | How long it stays: 3 to 120, 10 by default. |

It needs at least a title, a message or an image. A new card replaces the one on screen; `notify.hide` removes
it, and so does **Back** on the remote.

The picture is fetched with your access token, so the launcher only accepts a path on your own Home Assistant:
a full address (`https://…`), a path starting with `//`, or one with `..` in it is refused, and the card is
shown without the picture (`logcat -s TvHome.HomeKey` says why).

```yaml
tv_washing_done:
  alias: Tell the TV the washing is done
  sequence:
    - event: glasstv_command
      event_data:
        command: notify.show
        title: Washing machine
        message: The washing is done.
        image: /local/washing.jpg
        seconds: 15
```

## Camera pop-up

`command: camera.show` opens a small picture-in-picture (320 × 180 dp, about a third of the screen's width) in the bottom-right corner with the live picture of a camera in Home
Assistant, over any app. The launcher reads HA's own camera stream itself, so no other app is needed on the TV.
If the camera has no live stream, or it breaks, the card shows the camera's still picture instead, refreshed
every couple of seconds (it says **Snapshot** rather than **Live**). When a notification and the camera show together, the notification sits just above the camera.

| Field | | |
| --- | --- | --- |
| `entity` | required | The camera, for example `camera.front_door`. |
| `title` | optional | Shown in a thin line over the bottom of the picture, with Live or Snapshot. |
| `seconds` | optional | How long it stays: 5 to 300, 30 by default. |

`camera.hide` closes it, and so does **Back** on the remote. While no card is shown the launcher fetches
nothing; the stream stops the moment the card closes.

The door-bell automation (**Settings → Automations & scenes → Create automation → Edit in YAML**). Change the
two entity names to yours:

```yaml
alias: Show the front door on the TV
triggers:
  - trigger: state
    entity_id: binary_sensor.front_door_motion
    to: "on"
actions:
  - event: glasstv_command
    event_data:
      command: camera.show
      entity: camera.front_door
      title: Front door
      seconds: 30
mode: single
```

`notify.*` and `camera.*` take `device` like the timer commands, to show on one TV only.

## Speaker on the home screen

When a speaker that Home Assistant knows is playing, the home screen's **Now Playing** card (below the weather
pill) shows it: picture, title, artist, and Previous, Play/Pause, Next and **Stop**. Go down from the top
bar to reach the buttons with the remote. It shows on the Glass TV home screen only, not over other apps.

1. In **Launcher Settings → Home Assistant → Speakers to show**, tick the speakers in the list of every
   media player your HA knows (name, "group" or "offline", and the entity id below it, since several devices
   can share a name), then **Save**. Tick both the Google Cast and the Music Assistant entity of the same
   speaker if you have both. Without a connection to HA the row opens a text box instead, where you type the
   `media_player` ids separated by commas. A theme can also set `"ha_speakers"` in its `config.json`.
2. A group counts when its `group_members` include one of those ids (Music Assistant groups, Sonos and other
   groups that list their members). **Google Cast groups do not list their members**: add the Cast group's own
   id to the list if you play to it.
3. If several match, a playing one beats a paused one, then the group beats its member. **Stop on a group stops
   the whole group.**

Nothing is shown when the speaker is idle, off or stopped, or when the **Now Playing** widget is switched off.
When the TV itself plays something too, the one that is playing wins; if both play, the TV's own media wins.

The TV only watches the speaker while the home screen is in front (one `render_template` subscription that HA
updates when a media player changes), and the buttons call `media_player.media_play_pause`, `media_stop`,
`media_next_track` and `media_previous_track` on that player only. Pictures are only loaded when they are on your
HA address; a picture on another site (a streaming service's art) is not fetched, so the token never leaves
your HA. A radio stream whose title is only its address shows as *Radio stream*.

## Type and point from Home Assistant

Home Assistant can type into the field that is focused on the TV, one keystroke at a time, and move a small
pointer you can tap and scroll with. It uses the same `glasstv_command` event, so the link above must be on.
The Home key service must be switched on, and after updating the launcher, switch the service off and on once
in Accessibility settings: the pointer's taps need the **gestures** permission it now asks for.

| `command` | Data | What happens |
| --- | --- | --- |
| `kbd.set` | `text` | Replaces the whole text of the focused field with `text` (up to 500 characters) and puts the cursor at the end. Send the full text every time, so a dropped message fixes itself. |
| `kbd.enter` | not used | Presses the keyboard's action key (Enter, Search or Go) in the focused field. Android 11 or newer. |
| `kbd.back` | not used | The remote's Back button. |
| `mouse.move` | `dx`, `dy` | Moves the pointer by that many pixels (up to 400 each), keeping it on screen. It appears on the first move and hides itself after 6 seconds. |
| `mouse.click` | not used | Clicks the item under the pointer; where there is none it can click, taps there instead. |
| `mouse.scroll` | `dy` | Swipes at the pointer so the content scrolls by about `dy` pixels (positive: down). |
| `mouse.down` | not used | Presses and holds a finger at the pointer (the start of a drag). Ignored while a drag is already on. |
| `mouse.drag` | `dx`, `dy` | Moves the pointer like `mouse.move`, and drags the held finger with it. Moves that arrive faster than the TV can draw them are merged. |
| `mouse.up` | not used | Lets go. Without any move since `mouse.down` the press is held to about 0.65 s in all, so apps see a **long press**, not a tap. A drag with no `mouse.drag` for 10 seconds lets go by itself. |
| `mouse.longclick` | not used | A long press at the pointer (0.7 s). |
| `mouse.doubleclick` | not used | Two quick taps at the pointer. A `mouse.click` that follows another within 0.35 s and 24 px is also sent as a real touch, so two quick taps are a double-tap to apps. |
| `mouse.show`, `mouse.hide` | not used | Shows or hides the pointer. |

**Pointer settings.** Launcher Settings → Pointer has three sliders, applied at once (the arrow shows while you
move one): speed 50 to 300 % (scales every `mouse.move` and `mouse.drag` step on the TV), size 70 to 200 % and
opacity 30 to 100 %. They are stored as `pointer_speed`, `pointer_size` and `pointer_opacity` in `config.json`.

**Drag, long press and double-tap.** The touchpad card (`www/tv-remote-card.js`, resource `?v=8`) sends them:
hold one finger still for about half a second (the pad lights up and the phone buzzes), then move to drag
(sliders, seek bars, reordering); lift to let go. Lift without moving for a long press. Two quick taps are a
double-tap. While a drag is on, clicks and scrolls are ignored, one gesture runs at a time, and Glass TV lets go
by itself if Home Assistant goes quiet. Drags are real touch strokes (Android 8 or newer), so they work in apps
that take touch input; apps that only answer the remote ignore them, as they ignore taps.

**Typing into apps with no text field (YouTube, Nuvio).** Those draw their own screen, so the accessibility route
finds nothing to type into. For them Glass TV has a keyboard with no keys on screen, **Glass TV keyboard**. Enable
it once (Settings → Device Preferences → Keyboard → Manage keyboards, or over adb
`ime enable com.gathin.tvhome/.GlassKeyboardService`) and keep your usual keyboard (Gboard) as the current one.
Then it is automatic: when `kbd.set` finds no text field to type into, Glass TV switches to its keyboard, types
into the app, and gives your keyboard back after 45 seconds without typing from Home Assistant, or as soon as
you press OK or Enter on the remote. A keyboard you picked by hand in the meantime is left alone. No extra
permission: it uses the accessibility service's own keyboard switch (Android 11 or newer; both keyboards must
be enabled). If Glass TV keyboard is already the current keyboard, nothing is switched back. Password fields
are skipped by this route.

A field that does not allow text to be set from outside (some games and custom keyboards) ignores `kbd.set`,
and apps that draw their whole screen themselves, like YouTube on Android TV, have no field to type into.
Clicks reach apps that expose their items to accessibility or take touch input; scrolls need touch input. Typed text is never written to the log.

## State: the TV to Home Assistant

The TV fires the event `glasstv_state` when it connects, whenever the timer starts, changes, is cancelled or
ends, in answer to `timer.status`, and about once a minute while a timer runs:

```json
{ "device": "tv", "timer": { "active": true, "minutes": 45, "remaining_seconds": 2310 } }
```

Turn it into sensors with a trigger-based template (add to `configuration.yaml`, or use a template helper):

```yaml
template:
  - triggers:
      - trigger: event
        event_type: glasstv_state
    sensor:
      - name: TV sleep timer remaining
        unique_id: glasstv_timer_remaining
        unit_of_measurement: s
        device_class: duration
        state: "{{ trigger.event.data.timer.remaining_seconds }}"
    binary_sensor:
      - name: TV sleep timer active
        unique_id: glasstv_timer_active
        state: "{{ trigger.event.data.timer.active }}"
```

The remaining time is updated about once a minute, not every second. Use it to show roughly how long is left;
it is not a live clock.

## If it does not connect

See [Home Assistant link](TROUBLESHOOTING.md#home-assistant-link-does-not-connect) in the troubleshooting guide.
