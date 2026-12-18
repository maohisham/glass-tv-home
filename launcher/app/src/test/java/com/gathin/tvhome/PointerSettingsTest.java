package com.gathin.tvhome;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class PointerSettingsTest {
    @Test public void defaultsWhenNothingIsSet() {
        PointerSettings s = PointerSettings.from(null);
        assertEquals(100, s.speed);
        assertEquals(100, s.size);
        assertEquals(100, s.opacity);
        s = PointerSettings.from(new JSONObject());
        assertEquals(100, s.speed);
    }

    @Test public void valuesAreReadAndClamped() throws Exception {
        PointerSettings s = PointerSettings.from(new JSONObject(
                "{\"pointer_speed\":180,\"pointer_size\":5000,\"pointer_opacity\":-3}"));
        assertEquals(180, s.speed);
        assertEquals(PointerSettings.SIZE_MAX, s.size);
        assertEquals(PointerSettings.OPACITY_MIN, s.opacity);
    }

    @Test public void wrongTypesFallBackToDefaults() throws Exception {
        PointerSettings s = PointerSettings.from(new JSONObject("{\"pointer_speed\":\"fast\",\"pointer_size\":true}"));
        assertEquals(100, s.speed);
        assertEquals(100, s.size);
    }

    @Test public void stepsScaleAndKeepTheirSign() throws Exception {
        PointerSettings fast = PointerSettings.from(new JSONObject("{\"pointer_speed\":200}"));
        assertEquals(20, fast.scale(10));
        assertEquals(-20, fast.scale(-10));
        PointerSettings slow = PointerSettings.from(new JSONObject("{\"pointer_speed\":50}"));
        assertEquals(5, slow.scale(10));
        assertEquals(1, slow.scale(1));    // never rounds a real move to nothing
        assertEquals(-1, slow.scale(-1));
        assertEquals(0, slow.scale(0));
    }
}
