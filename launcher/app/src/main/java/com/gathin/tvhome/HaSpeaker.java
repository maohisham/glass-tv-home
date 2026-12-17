package com.gathin.tvhome;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The owner's speaker (a Home Assistant media player) on the home screen's Now Playing card: which entities to
 * watch, the template Home Assistant renders to say what plays on them (also as part of a group), what its
 * answer means, and the button presses sent back. Pure Java: no Android classes.
 */
final class HaSpeaker {
    static final int MAX_ENTITIES = 16;
    static final int MAX_CHOICES = 200;
    static final int MAX_TEXT = 120;

    static final String PLAY_PAUSE = "media_play_pause";
    static final String STOP = "media_stop";
    static final String NEXT = "media_next_track";
    static final String PREVIOUS = "media_previous_track";

    /** Which media the card shows. */
    static final int NONE = 0, LOCAL = 1, SPEAKER = 2;

    private static final Pattern ENTITY = Pattern.compile("media_player\\.[a-z0-9_]{1,200}");

    private HaSpeaker() {}

    /** The {@code media_player.*} ids in the owner's setting, split on commas or spaces; others dropped. */
    static List<String> entities(String setting) {
        List<String> out = new ArrayList<>();
        if (setting == null) return out;
        for (String part : setting.split("[,\\s]+")) {
            if (out.size() >= MAX_ENTITIES) break;
            if (valid(part) && !out.contains(part)) out.add(part);
        }
        return out;
    }

    static boolean valid(String entity) {
        return entity != null && ENTITY.matcher(entity).matches();
    }

    /**
     * A template that picks the player to show: one of {@code entities}, or a player whose
     * {@code group_members} holds one of them, that is playing, paused or buffering. Playing beats paused;
     * then the player with the most group members wins (the group that is playing rather than its member).
     * Renders {@code {}} when nothing matches. The output holds no position, so Home Assistant only sends
     * it again when the track, state or player changes. Null when there is no valid entity.
     */
    static String template(List<String> entities) {
        if (entities == null || entities.isEmpty()) return null;
        StringBuilder list = new StringBuilder("[");
        for (String e : entities) {
            if (!valid(e)) return null;  // never put an unchecked string into a template
            if (list.length() > 1) list.append(',');
            list.append('\'').append(e).append('\'');
        }
        list.append(']');
        return "{%- set watch = " + list + " -%}"
                + "{%- set ns = namespace(best=none, rank=-1) -%}"
                + "{%- for p in states.media_player if p.state in ['playing','paused','buffering'] -%}"
                + "{%- set g = p.attributes.get('group_members') -%}"
                + "{%- set members = g if g is iterable and g is not string else [] -%}"
                + "{%- if p.entity_id in watch or (members | select('in', watch) | list | count) > 0 -%}"
                + "{%- set r = (0 if p.state == 'paused' else 100) + (members | count) -%}"
                + "{%- if r > ns.rank -%}{%- set ns.best = p -%}{%- set ns.rank = r -%}{%- endif -%}"
                + "{%- endif -%}"
                + "{%- endfor -%}"
                + "{%- if ns.best is none -%}{}{%- else -%}{%- set a = ns.best.attributes -%}"
                + "{{ {'entity_id': ns.best.entity_id, 'state': ns.best.state,"
                + " 'name': a.friendly_name | default('', true),"
                + " 'title': a.media_title | default('', true),"
                + " 'artist': a.media_artist | default(a.media_album_artist | default('', true), true),"
                + " 'content_id': a.media_content_id | default('', true) | string,"
                + " 'picture': a.entity_picture_local | default(a.entity_picture | default('', true), true)}"
                + " | tojson }}"
                + "{%- endif -%}";
    }

    /** What the speaker plays, as the card shows it. */
    static final class State {
        final String entity;
        final boolean playing;
        final String title;
        final String subtitle;
        /** A checked path on the Home Assistant host, or null. */
        final String picturePath;

        private State(String entity, boolean playing, String title, String subtitle, String picturePath) {
            this.entity = entity;
            this.playing = playing;
            this.title = title;
            this.subtitle = subtitle;
            this.picturePath = picturePath;
        }

        /** Home Assistant's rendered answer (an object, or its JSON text); null when nothing plays. */
        static State from(Object result) {
            JSONObject o = null;
            if (result instanceof JSONObject) {
                o = (JSONObject) result;
            } else if (result instanceof String && !((String) result).trim().isEmpty()) {
                try {
                    o = new JSONObject((String) result);
                } catch (JSONException e) {
                    return null;
                }
            }
            if (o == null) return null;
            String entity = o.optString("entity_id", "");
            if (!valid(entity)) return null;
            String state = o.optString("state", "");
            boolean playing = state.equals("playing") || state.equals("buffering");
            if (!playing && !state.equals("paused")) return null;
            String name = HaPopupRequest.text(o.opt("name"), MAX_TEXT);
            String title = HaPopupRequest.text(o.opt("title"), MAX_TEXT);
            String artist = HaPopupRequest.text(o.opt("artist"), MAX_TEXT);
            String contentId = o.optString("content_id", "");
            if (title.isEmpty() || bareStreamId(title, contentId)) {
                title = contentId.contains("radio") || !title.isEmpty() ? "Radio stream" : "Playing";
            }
            String subtitle = artist.isEmpty() ? name : artist;
            String picture = HaPopupRequest.imagePath(o.opt("picture"));
            return new State(entity, playing, title, subtitle, picture);
        }
    }

    /** A "title" that is only the last part of the stream's address, such as {@code 7ww2a4tbv4uvv}. */
    private static boolean bareStreamId(String title, String contentId) {
        return !contentId.isEmpty() && title.indexOf(' ') < 0 && contentId.contains("://")
                && contentId.endsWith("/" + title);
    }

    /** A {@code call_service} message for one of the four buttons on a checked entity; null otherwise. */
    static String serviceCall(int id, String service, String entity) {
        if (!valid(entity)) return null;
        if (!PLAY_PAUSE.equals(service) && !STOP.equals(service) && !NEXT.equals(service)
                && !PREVIOUS.equals(service)) return null;
        try {
            return new JSONObject().put("id", id).put("type", "call_service").put("domain", "media_player")
                    .put("service", service).put("target", new JSONObject().put("entity_id", entity)).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The TV's own media or the speaker: one that is playing beats one that is paused; on a tie the TV's own
     * media wins.
     */
    static int choose(boolean localPresent, boolean localPlaying, boolean speakerPresent, boolean speakerPlaying) {
        if (!localPresent && !speakerPresent) return NONE;
        if (!speakerPresent) return LOCAL;
        if (!localPresent) return SPEAKER;
        if (speakerPlaying && !localPlaying) return SPEAKER;
        return LOCAL;
    }

    // ---- picking speakers from a list (Launcher Settings) ----

    /** Renders every media player as a JSON list of {@code id}, {@code name}, {@code group}, {@code offline}. */
    static String listTemplate() {
        return "{%- set ns = namespace(l=[]) -%}"
                + "{%- for p in states.media_player -%}"
                + "{%- set g = p.attributes.get('group_members') -%}"
                + "{%- set ns.l = ns.l + [{'id': p.entity_id, 'name': p.name,"
                + " 'group': (g is iterable and g is not string and (g | count) > 0),"
                + " 'offline': p.state == 'unavailable'}] -%}"
                + "{%- endfor -%}"
                + "{{ ns.l | tojson }}";
    }

    /** One media player Home Assistant knows. */
    static final class Choice {
        final String id;
        final String name;
        final boolean group;
        final boolean offline;

        Choice(String id, String name, boolean group, boolean offline) {
            this.id = id;
            this.name = name;
            this.group = group;
            this.offline = offline;
        }

        /** Two lines: the name with "group" or "offline", then the entity id (names are often shared). */
        String label() {
            return name + (group ? " · group" : "") + (offline ? " · offline" : "") + "\n" + id;
        }

        /** Home Assistant's answer to {@link #listTemplate()} (an array, or its JSON text): checked, sorted by name. */
        static List<Choice> list(Object result) {
            JSONArray a = null;
            if (result instanceof JSONArray) {
                a = (JSONArray) result;
            } else if (result instanceof String) {
                try {
                    a = new JSONArray((String) result);
                } catch (JSONException e) {
                    a = null;
                }
            }
            List<Choice> out = new ArrayList<>();
            if (a == null) return out;
            for (int i = 0; i < a.length() && out.size() < MAX_CHOICES; i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (!valid(id)) continue;
                String name = HaPopupRequest.text(o.opt("name"), MAX_TEXT).replace('\n', ' ');
                out.add(new Choice(id, name.isEmpty() ? id : name, o.optBoolean("group", false),
                        o.optBoolean("offline", false)));
            }
            Collections.sort(out, (x, y) -> {
                int c = x.name.compareToIgnoreCase(y.name);
                return c != 0 ? c : x.id.compareTo(y.id);
            });
            return out;
        }
    }

    /** The list to show: what Home Assistant listed, then chosen ids it no longer lists (so none is lost). */
    static List<Choice> pickerItems(List<Choice> listed, List<String> current) {
        List<Choice> out = new ArrayList<>(listed);
        for (String id : current) {
            boolean found = false;
            for (Choice c : listed) if (c.id.equals(id)) { found = true; break; }
            if (!found && valid(id)) out.add(new Choice(id, id, false, false));
        }
        return out;
    }

    static boolean[] ticked(List<Choice> items, List<String> current) {
        boolean[] t = new boolean[items.size()];
        for (int i = 0; i < t.length; i++) t[i] = current.contains(items.get(i).id);
        return t;
    }

    /** The ticked ids, in list order, as the setting stores them. */
    static String chosen(List<Choice> items, boolean[] ticked) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < items.size() && i < ticked.length; i++) {
            if (!ticked[i]) continue;
            if (b.length() > 0) b.append(',');
            b.append(items.get(i).id);
        }
        return b.toString();
    }

    /** The chosen speakers' names (their ids when Home Assistant did not list them), for the settings row. */
    static String summary(List<Choice> items, List<String> current) {
        StringBuilder b = new StringBuilder();
        for (String id : current) {
            String name = id;
            for (Choice c : items) if (c.id.equals(id)) { name = c.name; break; }
            if (b.length() > 0) b.append(", ");
            b.append(name);
        }
        return b.toString();
    }
}
