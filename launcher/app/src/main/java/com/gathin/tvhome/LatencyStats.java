package com.gathin.tvhome;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Counts, averages and maxima of a few named delays (in nanoseconds), read out as one short line. Used to see
 * where time goes between Home Assistant sending a pointer move or keystroke and the TV drawing it. It never
 * records what was typed. Plain Java; main thread only.
 */
final class LatencyStats {
    private static final class Channel {
        int n;
        long sum;
        long max;
    }

    private final Map<String, Channel> channels = new LinkedHashMap<>();
    private long windowStart = -1;

    void record(String channel, long nanos) {
        Channel c = channels.get(channel);
        if (c == null) {
            c = new Channel();
            channels.put(channel, c);
        }
        c.n++;
        c.sum += nanos;
        if (nanos > c.max) c.max = nanos;
    }

    /** True when something was recorded and the window, which starts at the first call after that, is over. */
    boolean due(long nowMs, long intervalMs) {
        if (channels.isEmpty()) return false;
        if (windowStart < 0) windowStart = nowMs;
        return nowMs - windowStart >= intervalMs;
    }

    /** One line such as {@code queue n=2 avg=2.0ms max=3.0ms | handle ...}, then starts over; null when empty. */
    String summary() {
        if (channels.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Channel> e : channels.entrySet()) {
            Channel c = e.getValue();
            if (sb.length() > 0) sb.append(" | ");
            sb.append(String.format(Locale.ROOT, "%s n=%d avg=%.1fms max=%.1fms",
                    e.getKey(), c.n, c.sum / (double) c.n / 1e6, c.max / 1e6));
        }
        channels.clear();
        windowStart = -1;
        return sb.toString();
    }
}
