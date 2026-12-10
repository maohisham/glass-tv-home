package com.gathin.tvhome;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public class HaPopupRequestTest {
    private static final String BASE = "http://homeassistant.local:8123";

    // ---- image paths: only paths on the Home Assistant host, so the token never leaves it ----

    @Test
    public void acceptsPathsOnTheHomeAssistantHost() {
        String[] ok = {
                "/api/camera_proxy/camera.front_door",
                "/local/doorbell.jpg",
                "/api/camera_proxy/camera.front?token=abc123",
                "/media/local/snap%20shot.jpg",
                "/api/image_proxy/image.door",
        };
        for (String p : ok) assertEquals(p, p, HaPopupRequest.imagePath(p));
    }

    @Test
    public void rejectsPathsThatCouldLeaveTheHost() {
        String[] bad = {
                "//evil.example/x",
                "///evil.example/x",
                "/api/../x",
                "/..",
                "/api/./x",
                "/api/x/..",
                "/api/%2e%2e/x",
                "/api/%2E%2E/x",
                "/api/.%2e/x",
                "/api/%252e%252e/x",
                "/%2f/evil.example/x",
                "/%2F%2Fevil.example/x",
                "/\\evil.example/x",
                "/api\\..\\x",
                "/api/%5c../x",
                "http://evil.example/x",
                "https://evil.example/x",
                "HTTPS://evil.example/x",
                "evil.example/x",
                "api/camera_proxy/camera.front",
                "/api/x y",
                "/api/x\ny",
                "/api/x\ty",
                "/api/x\u0000",
                "/api/x#frag",
                "/api/%zz",
                "/api/%",
                "",
                "/",
        };
        for (String p : bad) assertNull(p, HaPopupRequest.imagePath(p));
        assertNull(HaPopupRequest.imagePath(null));
        assertNull(HaPopupRequest.imagePath(42));
        assertNull(HaPopupRequest.imagePath(new JSONObject()));
    }

    @Test
    public void rejectsOverlongPaths() {
        StringBuilder b = new StringBuilder("/local/");
        while (b.length() <= HaPopupRequest.MAX_PATH) b.append('a');
        assertNull(HaPopupRequest.imagePath(b.toString()));
    }

    // ---- camera entities ----

    @Test
    public void cameraEntityMustBeACameraId() {
        assertEquals("camera.front_door", HaPopupRequest.cameraEntity("camera.front_door"));
        assertEquals("camera.door2", HaPopupRequest.cameraEntity(" camera.door2 "));
        String[] bad = {"camera.", "light.kitchen", "camera.front/../x", "camera.front?x=1", "camera.Front",
                "camera.front door", "/api/camera_proxy/camera.front", "camera.a.b", ""};
        for (String e : bad) assertNull(e, HaPopupRequest.cameraEntity(e));
        assertNull(HaPopupRequest.cameraEntity(null));
        assertNull(HaPopupRequest.cameraEntity(5));
    }

    // ---- URLs ----

    @Test
    public void urlForJoinsBaseAndPath() {
        assertEquals(BASE + "/api/camera_proxy/camera.front",
                HaPopupRequest.urlFor(BASE, "/api/camera_proxy/camera.front"));
        assertEquals("https://ha.example.com/local/a.jpg",
                HaPopupRequest.urlFor("https://ha.example.com", "/local/a.jpg"));
    }

    @Test
    public void urlForRefusesBadBaseOrPath() {
        assertNull(HaPopupRequest.urlFor(null, "/local/a.jpg"));
        assertNull(HaPopupRequest.urlFor("", "/local/a.jpg"));
        assertNull(HaPopupRequest.urlFor("ftp://ha.local", "/local/a.jpg"));
        assertNull(HaPopupRequest.urlFor("http://ha.local:8123/sub", "/local/a.jpg"));
        assertNull(HaPopupRequest.urlFor("http://user@ha.local:8123", "/local/a.jpg"));
        assertNull(HaPopupRequest.urlFor(BASE, "//evil.example/x"));
        assertNull(HaPopupRequest.urlFor(BASE, "/api/../x"));
        assertNull(HaPopupRequest.urlFor(BASE, null));
    }

    @Test
    public void cameraUrls() {
        assertEquals(BASE + "/api/camera_proxy_stream/camera.front",
                HaPopupRequest.streamUrl(BASE, "camera.front"));
        assertEquals(BASE + "/api/camera_proxy/camera.front", HaPopupRequest.stillUrl(BASE, "camera.front"));
        assertNull(HaPopupRequest.streamUrl(BASE, "camera.front/../../x"));
        assertNull(HaPopupRequest.stillUrl(null, "camera.front"));
    }

    // ---- text and seconds ----

    @Test
    public void textIsTrimmedCleanedAndCut() {
        assertEquals("Door", HaPopupRequest.text("  Door  ", 80));
        assertEquals("ab", HaPopupRequest.text("a\u0000\u0007b", 80));
        assertEquals("a b", HaPopupRequest.text("a\tb", 80));
        assertEquals("line1\nline2", HaPopupRequest.text("line1\nline2", 80));
        assertEquals("abc", HaPopupRequest.text("abcdef", 3));
        assertEquals("", HaPopupRequest.text(null, 80));
        assertEquals("", HaPopupRequest.text(12, 80));
    }

    @Test
    public void secondsAreClampedWithADefault() {
        assertEquals(10, HaPopupRequest.seconds(null, 10, 3, 120));
        assertEquals(10, HaPopupRequest.seconds("20", 10, 3, 120));
        assertEquals(10, HaPopupRequest.seconds(4.5, 10, 3, 120));
        assertEquals(20, HaPopupRequest.seconds(20, 10, 3, 120));
        assertEquals(20, HaPopupRequest.seconds(20.0, 10, 3, 120));
        assertEquals(3, HaPopupRequest.seconds(1, 10, 3, 120));
        assertEquals(120, HaPopupRequest.seconds(100000, 10, 3, 120));
        assertEquals(10, HaPopupRequest.seconds(-5, 10, 3, 120));
    }

    // ---- requests built from event data ----

    @Test
    public void notificationFromData() throws Exception {
        HaPopupRequest.Notification n = HaPopupRequest.Notification.from(new JSONObject()
                .put("title", "Front door").put("message", "Someone is at the door")
                .put("image", "/api/camera_proxy/camera.front").put("seconds", 15));
        assertNotNull(n);
        assertEquals("Front door", n.title);
        assertEquals("Someone is at the door", n.message);
        assertEquals("/api/camera_proxy/camera.front", n.imagePath);
        assertEquals(15, n.seconds);
        assertFalse(n.imageRejected);
    }

    @Test
    public void notificationDropsABadImageButKeepsTheText() throws Exception {
        HaPopupRequest.Notification n = HaPopupRequest.Notification.from(new JSONObject()
                .put("message", "Hi").put("image", "//evil.example/x"));
        assertNotNull(n);
        assertNull(n.imagePath);
        assertTrue(n.imageRejected);
        assertEquals(HaPopupRequest.NOTIFY_DEFAULT_SECONDS, n.seconds);
    }

    @Test
    public void notificationWithNothingToShowIsNull() throws Exception {
        assertNull(HaPopupRequest.Notification.from(new JSONObject()));
        assertNull(HaPopupRequest.Notification.from(new JSONObject().put("title", "   ")));
        assertNull(HaPopupRequest.Notification.from(new JSONObject().put("image", "/api/../x")));
        assertNull(HaPopupRequest.Notification.from(null));
        assertNotNull(HaPopupRequest.Notification.from(new JSONObject().put("image", "/local/a.jpg")));
    }

    @Test
    public void cameraFromData() throws Exception {
        HaPopupRequest.Camera c = HaPopupRequest.Camera.from(new JSONObject()
                .put("entity", "camera.front_door").put("title", "Front door").put("seconds", 45));
        assertNotNull(c);
        assertEquals("camera.front_door", c.entity);
        assertEquals("Front door", c.title);
        assertEquals(45, c.seconds);
        HaPopupRequest.Camera d = HaPopupRequest.Camera.from(new JSONObject().put("entity", "camera.x"));
        assertEquals(HaPopupRequest.CAMERA_DEFAULT_SECONDS, d.seconds);
        assertEquals("", d.title);
    }

    @Test
    public void cameraWithoutAValidEntityIsNull() throws Exception {
        assertNull(HaPopupRequest.Camera.from(new JSONObject()));
        assertNull(HaPopupRequest.Camera.from(new JSONObject().put("entity", "camera.x/../y")));
        assertNull(HaPopupRequest.Camera.from(null));
    }
}
