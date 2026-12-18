package com.gathin.tvhome;

import org.json.JSONObject;

/**
 * How the pointer feels and looks, from config.json (Launcher Settings → Pointer): speed scales the steps
 * Home Assistant sends, size and opacity restyle the arrow. All in percent. Plain Java, tested on the JVM.
 */
final class PointerSettings {
    static final String KEY_SPEED = "pointer_speed";
    static final String KEY_SIZE = "pointer_size";
    static final String KEY_OPACITY = "pointer_opacity";
    static final int SPEED_MIN = 50, SPEED_MAX = 300;
    static final int SIZE_MIN = 70, SIZE_MAX = 200;
    static final int OPACITY_MIN = 30, OPACITY_MAX = 100;

    final int speed;
    final int size;
    final int opacity;

    private PointerSettings(int speed, int size, int opacity) {
        this.speed = speed;
        this.size = size;
        this.opacity = opacity;
    }

    static PointerSettings from(JSONObject config) {
        return new PointerSettings(
                read(config, KEY_SPEED, SPEED_MIN, SPEED_MAX),
                read(config, KEY_SIZE, SIZE_MIN, SIZE_MAX),
                read(config, KEY_OPACITY, OPACITY_MIN, OPACITY_MAX));
    }

    private static int read(JSONObject c, String key, int min, int max) {
        Object v = c == null ? null : c.opt(key);
        if (!(v instanceof Number)) return 100;
        return (int) Math.max(min, Math.min(max, Math.round(((Number) v).doubleValue())));
    }

    /** A step scaled by the speed; a real step never becomes 0. */
    int scale(int step) {
        if (step == 0) return 0;
        int s = (int) Math.round(step * speed / 100.0);
        return s != 0 ? s : (step > 0 ? 1 : -1);
    }
}
