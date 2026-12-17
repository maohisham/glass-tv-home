package com.gathin.tvhome;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class HaSpeakerTest {

    // ---- which entities ----

    @Test
    public void entitiesSplitOnCommasAndSpaces() {
        assertEquals(Arrays.asList("media_player.living_room_speaker_ma", "media_player.living_room_speaker"),
                HaSpeaker.entities(" media_player.living_room_speaker_ma,media_player.living_room_speaker "));
        assertEquals(Arrays.asList("media_player.a", "media_player.b"), HaSpeaker.entities("media_player.a  media_player.b"));
    }

    @Test
    public void entitiesDropAnythingThatIsNotAMediaPlayerId() {
        assertEquals(Collections.singletonList("media_player.ok"), HaSpeaker.entities(
                "light.kitchen, media_player.ok, media_player.Bad, media_player.x'], media_player., "
                        + "media_player.a{{b}}, media_player.a-b"));
    }

    @Test
    public void entitiesAreDedupedAndCapped() {
        assertEquals(Collections.singletonList("media_player.a"), HaSpeaker.entities("media_player.a,media_player.a"));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 20; i++) b.append("media_player.s").append(i).append(',');
        assertEquals(HaSpeaker.MAX_ENTITIES, HaSpeaker.entities(b.toString()).size());
    }

    @Test
    public void entitiesOfNothing() {
        assertTrue(HaSpeaker.entities(null).isEmpty());
        assertTrue(HaSpeaker.entities("").isEmpty());
    }

    // ---- template ----

    @Test
    public void templateListsTheEntitiesAndLooksAtGroupMembers() {
        String t = HaSpeaker.template(Arrays.asList("media_player.a", "media_player.b"));
        assertTrue(t.contains("['media_player.a','media_player.b']"));
        assertTrue(t.contains("group_members"));
        assertTrue(t.contains("states.media_player"));
        assertTrue(t.contains("tojson"));
        assertFalse(t.contains("position"));  // a changing position would make HA resend every second
    }

    @Test
    public void templateIsNullWithoutEntitiesAndRefusesUncheckedIds() {
        assertNull(HaSpeaker.template(Collections.emptyList()));
        assertNull(HaSpeaker.template(null));
        assertNull(HaSpeaker.template(Collections.singletonList("media_player.x'] %}{{ 1 }}")));
    }

    // ---- what HA answers ----

    private static JSONObject answer(String json) throws Exception {
        return new JSONObject(json);
    }

    @Test
    public void playingSong() throws Exception {
        HaSpeaker.State s = HaSpeaker.State.from(answer("{\"entity_id\":\"media_player.living_room_speaker\","
                + "\"state\":\"playing\",\"name\":\"Living Room Speaker\",\"title\":\"Song\",\"artist\":\"Band\","
                + "\"content_id\":\"spotify:track:1\",\"picture\":\"/api/media_player_proxy/media_player.living_room_speaker?token=abc&cache=1\"}"));
        assertNotNull(s);
        assertEquals("media_player.living_room_speaker", s.entity);
        assertTrue(s.playing);
        assertEquals("Song", s.title);
        assertEquals("Band", s.subtitle);
        assertEquals("/api/media_player_proxy/media_player.living_room_speaker?token=abc&cache=1", s.picturePath);
    }

    @Test
    public void pausedIsShownButNotPlaying() throws Exception {
        HaSpeaker.State s = HaSpeaker.State.from(answer(
                "{\"entity_id\":\"media_player.a\",\"state\":\"paused\",\"title\":\"Song\"}"));
        assertNotNull(s);
        assertFalse(s.playing);
    }

    @Test
    public void bufferingCountsAsPlaying() throws Exception {
        assertTrue(HaSpeaker.State.from(answer("{\"entity_id\":\"media_player.a\",\"state\":\"buffering\"}")).playing);
    }

    @Test
    public void nothingPlaying() throws Exception {
        assertNull(HaSpeaker.State.from(answer("{}")));
        assertNull(HaSpeaker.State.from(null));
        assertNull(HaSpeaker.State.from(""));
        assertNull(HaSpeaker.State.from(answer("{\"entity_id\":\"media_player.a\",\"state\":\"idle\"}")));
        assertNull(HaSpeaker.State.from(answer("{\"entity_id\":\"media_player.a\",\"state\":\"off\"}")));
        assertNull(HaSpeaker.State.from(answer("{\"entity_id\":\"light.a\",\"state\":\"playing\"}")));
    }

    @Test
    public void answerAsTextIsParsedToo() {
        // HA usually parses the rendered JSON; when it does not, the result is a string.
        HaSpeaker.State s = HaSpeaker.State.from("{\"entity_id\":\"media_player.a\",\"state\":\"playing\",\"title\":\"X\"}");
        assertNotNull(s);
        assertEquals("X", s.title);
        assertNull(HaSpeaker.State.from("not json"));
    }

    @Test
    public void radioStreamIdBecomesRadioStream() throws Exception {
        // What Music Assistant reported for the living room speaker on 2026-12-16.
        HaSpeaker.State s = HaSpeaker.State.from(answer("{\"entity_id\":\"media_player.living_room_speaker_ma\","
                + "\"state\":\"playing\",\"name\":\"Living Room speaker\",\"title\":\"7ww2a4tbv4uvv\",\"artist\":\"\","
                + "\"content_id\":\"builtin://radio/https://stream.rcs.revma.com/7ww2a4tbv4uvv\",\"picture\":\"\"}"));
        assertEquals("Radio stream", s.title);
        assertEquals("Living Room speaker", s.subtitle);
        assertNull(s.picturePath);
    }

    @Test
    public void realTitleThatIsPartOfTheContentIdIsKept() throws Exception {
        HaSpeaker.State s = HaSpeaker.State.from(answer("{\"entity_id\":\"media_player.a\",\"state\":\"playing\","
                + "\"title\":\"Morning Show\",\"content_id\":\"library://Morning Show\"}"));
        assertEquals("Morning Show", s.title);
    }

    @Test
    public void noTitleFallsBackToSpeakerName() throws Exception {
        HaSpeaker.State s = HaSpeaker.State.from(answer(
                "{\"entity_id\":\"media_player.a\",\"state\":\"playing\",\"name\":\"Kitchen\"}"));
        assertEquals("Playing", s.title);
        assertEquals("Kitchen", s.subtitle);
    }

    @Test
    public void pictureOffTheHomeAssistantHostIsIgnored() throws Exception {
        for (String p : new String[] {"https://i.scdn.co/image/x", "//evil.example/x", "/api/../x",
                "/api/%2e%2e/x", "http://ha.local/x"}) {
            HaSpeaker.State s = HaSpeaker.State.from(new JSONObject().put("entity_id", "media_player.a")
                    .put("state", "playing").put("picture", p));
            assertNull(p, s.picturePath);
        }
    }

    @Test
    public void longTextIsCut() throws Exception {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 300; i++) b.append('x');
        HaSpeaker.State s = HaSpeaker.State.from(new JSONObject().put("entity_id", "media_player.a")
                .put("state", "playing").put("title", b.toString()).put("artist", b.toString()));
        assertTrue(s.title.length() <= HaSpeaker.MAX_TEXT);
        assertTrue(s.subtitle.length() <= HaSpeaker.MAX_TEXT);
    }

    // ---- buttons ----

    @Test
    public void stopCall() throws Exception {
        JSONObject o = new JSONObject(HaSpeaker.serviceCall(7, HaSpeaker.STOP, "media_player.a"));
        assertEquals(7, o.getInt("id"));
        assertEquals("call_service", o.getString("type"));
        assertEquals("media_player", o.getString("domain"));
        assertEquals("media_stop", o.getString("service"));
        assertEquals("media_player.a", o.getJSONObject("target").getString("entity_id"));
    }

    @Test
    public void theOtherButtons() throws Exception {
        assertEquals("media_play_pause", new JSONObject(HaSpeaker.serviceCall(1, HaSpeaker.PLAY_PAUSE, "media_player.a")).getString("service"));
        assertEquals("media_next_track", new JSONObject(HaSpeaker.serviceCall(1, HaSpeaker.NEXT, "media_player.a")).getString("service"));
        assertEquals("media_previous_track", new JSONObject(HaSpeaker.serviceCall(1, HaSpeaker.PREVIOUS, "media_player.a")).getString("service"));
    }

    @Test
    public void noCallForOtherServicesOrEntities() {
        assertNull(HaSpeaker.serviceCall(1, "turn_off", "media_player.a"));
        assertNull(HaSpeaker.serviceCall(1, "volume_set", "media_player.a"));
        assertNull(HaSpeaker.serviceCall(1, HaSpeaker.STOP, "lock.front_door"));
        assertNull(HaSpeaker.serviceCall(1, HaSpeaker.STOP, null));
    }

    // ---- TV's own media or the speaker ----

    @Test
    public void chooseSource() {
        assertEquals(HaSpeaker.NONE, HaSpeaker.choose(false, false, false, false));
        assertEquals(HaSpeaker.LOCAL, HaSpeaker.choose(true, false, false, false));
        assertEquals(HaSpeaker.SPEAKER, HaSpeaker.choose(false, false, true, false));
        assertEquals(HaSpeaker.SPEAKER, HaSpeaker.choose(true, false, true, true));   // paused TV, playing speaker
        assertEquals(HaSpeaker.LOCAL, HaSpeaker.choose(true, true, true, false));     // playing TV, paused speaker
        assertEquals(HaSpeaker.LOCAL, HaSpeaker.choose(true, true, true, true));      // both playing: TV's own
        assertEquals(HaSpeaker.LOCAL, HaSpeaker.choose(true, false, true, false));    // both paused: TV's own
    }

    @Test
    public void unusedListIsEmptyNotNull() {
        List<String> none = HaSpeaker.entities("   ");
        assertNotNull(none);
    }

    // ---- picking speakers from a list ----

    @Test
    public void listTemplateRendersEveryMediaPlayerAsJson() {
        String t = HaSpeaker.listTemplate();
        assertTrue(t.contains("states.media_player"));
        assertTrue(t.contains("tojson"));
        assertTrue(t.contains("group_members"));
    }

    private static final String LIST = "[{\"id\":\"media_player.office_nest_speaker\",\"name\":\"Office Nest Speaker\",\"group\":false,\"offline\":false},"
            + "{\"id\":\"media_player.home_speakers_ma\",\"name\":\"Home Speaker Group\",\"group\":true,\"offline\":false},"
            + "{\"id\":\"media_player.living_room_speaker_ma\",\"name\":\"Living Room speaker\",\"group\":false,\"offline\":false},"
            + "{\"id\":\"media_player.nestmini8116_2\",\"name\":\"Living Room speaker\",\"group\":false,\"offline\":true},"
            + "{\"id\":\"light.kitchen\",\"name\":\"Kitchen\"},"
            + "{\"id\":\"media_player.Bad\",\"name\":\"Bad\"}]";

    @Test
    public void choicesAreCheckedAndSortedByName() throws Exception {
        List<HaSpeaker.Choice> c = HaSpeaker.Choice.list(new org.json.JSONArray(LIST));
        assertEquals(4, c.size());
        assertEquals("media_player.home_speakers_ma", c.get(0).id);
        assertEquals("media_player.living_room_speaker_ma", c.get(1).id);  // same name: by id
        assertEquals("media_player.nestmini8116_2", c.get(2).id);
        assertEquals("media_player.office_nest_speaker", c.get(3).id);
        assertTrue(c.get(0).group);
        assertTrue(c.get(2).offline);
    }

    @Test
    public void choicesFromTextOrNothing() {
        assertEquals(4, HaSpeaker.Choice.list(LIST).size());
        assertTrue(HaSpeaker.Choice.list("nope").isEmpty());
        assertTrue(HaSpeaker.Choice.list(null).isEmpty());
        assertTrue(HaSpeaker.Choice.list(new JSONObject()).isEmpty());
    }

    @Test
    public void choiceWithoutNameUsesTheId() throws Exception {
        List<HaSpeaker.Choice> c = HaSpeaker.Choice.list(new org.json.JSONArray("[{\"id\":\"media_player.x\"}]"));
        assertEquals("media_player.x", c.get(0).name);
    }

    @Test
    public void choicesAreCapped() throws Exception {
        org.json.JSONArray a = new org.json.JSONArray();
        for (int i = 0; i < 500; i++) a.put(new JSONObject().put("id", "media_player.p" + i).put("name", "P" + i));
        assertEquals(HaSpeaker.MAX_CHOICES, HaSpeaker.Choice.list(a).size());
    }

    @Test
    public void labelsSayGroupOfflineAndId() throws Exception {
        List<HaSpeaker.Choice> c = HaSpeaker.Choice.list(new org.json.JSONArray(LIST));
        assertEquals("Home Speaker Group · group\nmedia_player.home_speakers_ma", c.get(0).label());
        assertEquals("Living Room speaker · offline\nmedia_player.nestmini8116_2", c.get(2).label());
        assertEquals("Office Nest Speaker\nmedia_player.office_nest_speaker", c.get(3).label());
    }

    @Test
    public void pickerKeepsChosenIdsThatHomeAssistantNoLongerLists() throws Exception {
        List<HaSpeaker.Choice> listed = HaSpeaker.Choice.list(new org.json.JSONArray(LIST));
        List<String> current = Arrays.asList("media_player.living_room_speaker_ma", "media_player.gone");
        List<HaSpeaker.Choice> items = HaSpeaker.pickerItems(listed, current);
        assertEquals(5, items.size());
        assertEquals("media_player.gone", items.get(4).id);
        boolean[] ticked = HaSpeaker.ticked(items, current);
        assertTrue(ticked[1]);
        assertTrue(ticked[4]);
        assertFalse(ticked[0]);
    }

    @Test
    public void chosenIdsInListOrder() throws Exception {
        List<HaSpeaker.Choice> items = HaSpeaker.Choice.list(new org.json.JSONArray(LIST));
        assertEquals("media_player.home_speakers_ma,media_player.living_room_speaker_ma",
                HaSpeaker.chosen(items, new boolean[] {true, true, false, false}));
        assertEquals("", HaSpeaker.chosen(items, new boolean[] {false, false, false, false}));
    }

    @Test
    public void summaryNamesTheChosenSpeakers() throws Exception {
        List<HaSpeaker.Choice> items = HaSpeaker.Choice.list(new org.json.JSONArray(LIST));
        assertEquals("Home Speaker Group, Living Room speaker",
                HaSpeaker.summary(items, Arrays.asList("media_player.home_speakers_ma", "media_player.living_room_speaker_ma")));
        assertEquals("media_player.gone", HaSpeaker.summary(items, Collections.singletonList("media_player.gone")));
        assertEquals("", HaSpeaker.summary(items, Collections.<String>emptyList()));
    }

    @Test
    public void sixteenSpeakersFit() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 16; i++) b.append("media_player.s").append(i).append(',');
        assertEquals(16, HaSpeaker.entities(b.toString()).size());
    }
}
