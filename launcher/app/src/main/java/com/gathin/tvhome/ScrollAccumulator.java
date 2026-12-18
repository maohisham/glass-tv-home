package com.gathin.tvhome;

/**
 * Turns the small scroll steps Home Assistant sends into swipes long enough to be a scroll. A swipe shorter than
 * the touch slop counts as a tap for the app under the pointer, so tiny steps are added up first and sent as one
 * swipe once they reach {@code minPx}. Steps in opposite directions cancel; a leftover older than
 * {@code staleMs} is dropped. Plain Java; main thread only.
 */
final class ScrollAccumulator {
    /** The longest single swipe, in pixels. */
    static final int MAX = 1000;

    private final int minPx;
    private final long staleMs;
    private int sum;
    private long last = Long.MIN_VALUE / 2;

    ScrollAccumulator(int minPx, long staleMs) {
        this.minPx = minPx;
        this.staleMs = staleMs;
    }

    /** Adds a step; returns the swipe length to make now (signed), or 0 to wait for more. */
    int add(int dy, long nowMs) {
        if (nowMs - last > staleMs) sum = 0;
        last = nowMs;
        sum += dy;
        if (Math.abs(sum) < minPx) return 0;
        int out = Math.max(-MAX, Math.min(MAX, sum));
        sum = 0;
        return out;
    }
}
