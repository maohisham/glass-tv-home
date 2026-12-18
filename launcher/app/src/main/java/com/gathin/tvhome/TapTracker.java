package com.gathin.tvhome;

/**
 * Tells a second quick tap near the first (a double-tap) from a lone one, so it can be sent as a real touch
 * that apps count as a double-tap. Plain Java; main thread only.
 */
final class TapTracker {
    static final long WINDOW_MS = 350;
    static final int RADIUS_PX = 24;

    private boolean has;
    private int x, y;
    private long at;

    /** Records a tap at x, y; true when it follows another within the window and radius. */
    boolean isDouble(int px, int py, long nowMs) {
        boolean dbl = has && nowMs - at <= WINDOW_MS
                && Math.abs(px - x) <= RADIUS_PX && Math.abs(py - y) <= RADIUS_PX;
        has = !dbl;
        x = px;
        y = py;
        at = nowMs;
        return dbl;
    }
}
