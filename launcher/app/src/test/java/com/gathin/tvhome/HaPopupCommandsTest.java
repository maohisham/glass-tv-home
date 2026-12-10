package com.gathin.tvhome;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class HaPopupCommandsTest {
    private static final String BASE = "http://homeassistant.local:8123";

    private final List<String> calls = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();
    private HaPopupRequest.Notification shown;
    private String shownImageUrl;
    private String base = BASE;
    private HaPopupRequest.Camera camera;
    private String cameraLive, cameraStill;
    private HaPopupCommands commands;

    @Before
    public void setUp() {
        HaPopupCommands.Popups fake = new HaPopupCommands.Popups() {
            @Override public void showNotification(HaPopupRequest.Notification n, String imageUrl) {
                calls.add("showNotification");
                shown = n;
                shownImageUrl = imageUrl;
            }
            @Override public void hideNotification() { calls.add("hideNotification"); }
            @Override public void showCamera(HaPopupRequest.Camera c, String liveUrl, String stillUrl) {
                calls.add("showCamera");
                camera = c;
                cameraLive = liveUrl;
                cameraStill = stillUrl;
            }
            @Override public void hideCamera() { calls.add("hideCamera"); }
        };
        commands = new HaPopupCommands(() -> base, fake, warnings::add);
    }

    private static HaMessages.Command cmd(String name, JSONObject data) {
        return new HaMessages.Command(name, -1, "", data);
    }

    @Test
    public void notifyShowShowsTheCard() throws Exception {
        commands.handle(cmd("notify.show", new JSONObject().put("title", "Door").put("message", "Ding dong")));
        assertEquals(List.of("showNotification"), calls);
        assertEquals("Door", shown.title);
        assertEquals("Ding dong", shown.message);
        assertNull(shownImageUrl);
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void notifyImageBecomesAUrlOnTheHomeAssistantHost() throws Exception {
        commands.handle(cmd("notify.show", new JSONObject().put("message", "x")
                .put("image", "/api/camera_proxy/camera.front")));
        assertEquals(BASE + "/api/camera_proxy/camera.front", shownImageUrl);
    }

    @Test
    public void offHostImageIsDroppedAndWarnedWithoutThePayload() throws Exception {
        commands.handle(cmd("notify.show", new JSONObject().put("message", "x")
                .put("image", "//evil.example/steal")));
        assertEquals(List.of("showNotification"), calls);
        assertNull(shownImageUrl);
        assertEquals(1, warnings.size());
        assertFalse(warnings.get(0).contains("evil"));
    }

    @Test
    public void imageWithoutAnAddressIsDropped() throws Exception {
        base = null;
        commands.handle(cmd("notify.show", new JSONObject().put("message", "x").put("image", "/local/a.jpg")));
        assertEquals(List.of("showNotification"), calls);
        assertNull(shownImageUrl);
    }

    @Test
    public void emptyNotificationIsIgnored() throws Exception {
        commands.handle(cmd("notify.show", new JSONObject().put("seconds", 5)));
        assertTrue(calls.isEmpty());
        assertEquals(1, warnings.size());
    }

    @Test
    public void notifyHideHidesTheCard() {
        commands.handle(cmd("notify.hide", null));
        assertEquals(List.of("hideNotification"), calls);
    }

    @Test
    public void unknownCommandIsIgnored() {
        commands.handle(cmd("notify.explode", null));
        assertTrue(calls.isEmpty());
        assertEquals(1, warnings.size());
    }

    @Test
    public void cameraShowOpensTheCardWithHomeAssistantUrls() throws Exception {
        commands.handle(cmd("camera.show", new JSONObject().put("entity", "camera.front_door")
                .put("title", "Front door").put("seconds", 20)));
        assertEquals(List.of("showCamera"), calls);
        assertEquals("camera.front_door", camera.entity);
        assertEquals("Front door", camera.title);
        assertEquals(20, camera.seconds);
        assertEquals(BASE + "/api/camera_proxy_stream/camera.front_door", cameraLive);
        assertEquals(BASE + "/api/camera_proxy/camera.front_door", cameraStill);
    }

    @Test
    public void cameraShowWithABadEntityIsIgnored() throws Exception {
        commands.handle(cmd("camera.show", new JSONObject().put("entity", "camera.x/../../evil")));
        commands.handle(cmd("camera.show", new JSONObject()));
        assertTrue(calls.isEmpty());
        assertEquals(2, warnings.size());
        for (String w : warnings) assertFalse(w.contains("evil"));
    }

    @Test
    public void cameraShowWithoutAnAddressIsIgnored() throws Exception {
        base = null;
        commands.handle(cmd("camera.show", new JSONObject().put("entity", "camera.front")));
        assertTrue(calls.isEmpty());
        assertEquals(1, warnings.size());
    }

    @Test
    public void cameraHideHidesTheCard() {
        commands.handle(cmd("camera.hide", null));
        assertEquals(List.of("hideCamera"), calls);
    }
}
