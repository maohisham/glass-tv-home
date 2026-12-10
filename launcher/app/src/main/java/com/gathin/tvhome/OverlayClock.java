package com.gathin.tvhome;

import org.json.JSONObject;

/**
 * When the small clock over other apps shows, and where (see {@link ClockOverlay}). Plain Java so it is tested
 * on the JVM.
 */
final class OverlayClock {
    /** config.json key; on unless it is the JSON value {@code false}. */
    static final String KEY = "overlay_clock";
    /** The digits; the TV's 12/24-hour setting picks the format. */
    static final String FORMAT_12H = "h:mm";
    static final String FORMAT_24H = "HH:mm";
    /** AM/PM, in a smaller text beside the digits ("2:48 PM"), only in 12-hour mode. */
    static final String AMPM_12H = "a";
    static final String AMPM_24H = "";
    /** Distance from the top and right edges, in dp, before the burn-in shift (which only moves it inwards). */
    static final int TOP_DP = 16;
    static final int RIGHT_DP = 24;
    static final float TIME_SP = 17f;
    static final float AMPM_SP = 10f;
    /** Bold Outfit (a variable font), so the thin strokes still read over bright video. */
    static final String FONT_WEIGHT = "'wght' 700";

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
