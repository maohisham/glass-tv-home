package com.gathin.tvhome;

import org.json.JSONObject;

/**
 * When the small clock over other apps shows, and where (see {@link ClockOverlay}). Plain Java so it is tested
 * on the JVM.
 */
final class OverlayClock {
    /** config.json key; on unless it is the JSON value {@code false}. */
    static final String KEY = "overlay_clock";

    private static final long HOUR_MS = 60 * 60_000L;
    /** Burn-in shift, in dp: one step an hour, round a 3 dp square. */
    private static final int[][] SHIFTS = {{0, 0}, {3, 0}, {3, 3}, {0, 3}};

    private OverlayClock() {}

    static boolean enabled(JSONObject config) {
        return config == null || !Boolean.FALSE.equals(config.opt(KEY));
    }

    /** Shown over any app with the screen on; hidden on Glass TV's own home screen and under a screensaver. */
    static boolean visible(boolean enabled, boolean homeInFront, boolean screenOn, boolean dreaming) {
        return enabled && !homeInFront && screenOn && !dreaming;
    }

    /** How far left and down the clock moves from its place at this time, {x, y} in dp. */
    static int[] shiftDp(long nowMs) {
        int step = (int) Math.floorMod(Math.floorDiv(nowMs, HOUR_MS), (long) SHIFTS.length);
        return SHIFTS[step].clone();
    }
}
