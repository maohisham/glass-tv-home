package com.gathin.tvhome;

/**
 * A touch that is pressed, moved and released over time, built from accessibility "continued strokes": each
 * stroke starts where the last ended and may only be sent after the last one completed. Moves that arrive
 * while a stroke runs are merged (the latest position wins), so strokes are never stacked. Plain Java; main
 * thread only. The Android part is the {@link Sink}.
 */
final class DragSession {
    /** The shortest and longest stroke, in ms. */
    static final long MIN_MS = 16;
    static final long MAX_MS = 100;
    /** A press that is let go without moving is held this long in all, so apps see a long press, not a tap. */
    static final long LONG_PRESS_MS = 650;
    /** With no move for this long the touch is let go by itself. */
    static final long IDLE_MS = 10_000;
    private static final long PRESS_MS = 50;

    interface Sink {
        /** Sends one stroke; false when the system refused it. {@code more}: the touch stays down after it. */
        boolean segment(int fromX, int fromY, int toX, int toY, boolean more, long durationMs);
        /** The touch is over (released, cancelled or refused). */
        void finished();
    }

    private final Sink sink;
    private boolean active;
    private boolean running;
    private boolean ending;
    private boolean moved;
    private int lastX, lastY, targetX, targetY;
    private long startedAt;
    private long lastEventAt;

    DragSession(Sink sink) {
        this.sink = sink;
    }

    boolean active() {
        return active;
    }

    /** Presses at x, y. False when a touch is already down or the system refused. */
    boolean start(int x, int y, long nowMs) {
        if (active) return false;
        active = true;
        ending = false;
        moved = false;
        lastX = targetX = x;
        lastY = targetY = y;
        startedAt = lastEventAt = nowMs;
        return send(x, y, true, PRESS_MS);
    }

    void moveTo(int x, int y, long nowMs) {
        if (!active || ending) return;
        targetX = x;
        targetY = y;
        lastEventAt = nowMs;
        if (x != lastX || y != lastY) moved = true;
        flush();
    }

    /** Lets go after the latest position. */
    void end(long nowMs) {
        if (!active || ending) return;
        ending = true;
        lastEventAt = nowMs;
        releaseNow = nowMs;
        flush();
    }

    /** The running stroke completed. */
    void segmentDone(long nowMs) {
        if (!active) return;
        running = false;
        if (finalSent) {
            finish();
            return;
        }
        flush();
    }

    /** The running stroke was cancelled by the system. */
    void cancelled() {
        if (!active) return;
        finish();
    }

    boolean expired(long nowMs) {
        return active && nowMs - lastEventAt >= IDLE_MS;
    }

    /** How long the release stroke lasts: padded so a press that never moved totals a long press. */
    long releaseHoldMs(long nowMs) {
        if (moved) return MIN_MS;
        long left = LONG_PRESS_MS - (nowMs - startedAt);
        return Math.max(MIN_MS, left);
    }

    private long releaseNow;
    private boolean finalSent;

    private void flush() {
        if (!active || running) return;
        if (ending) {
            finalSent = true;
            if (!send(targetX, targetY, false, releaseHoldMs(releaseNow))) return;
        } else if (targetX != lastX || targetY != lastY) {
            int dist = Math.abs(targetX - lastX) + Math.abs(targetY - lastY);
            long ms = Math.max(MIN_MS, Math.min(MAX_MS, dist / 3));
            send(targetX, targetY, true, ms);
        }
    }

    private boolean send(int toX, int toY, boolean more, long ms) {
        int fx = lastX, fy = lastY;
        running = true;
        boolean ok = sink.segment(fx, fy, toX, toY, more, ms);
        if (!ok) {
            finish();
            return false;
        }
        lastX = toX;
        lastY = toY;
        return true;
    }

    private void finish() {
        active = false;
        running = false;
        ending = false;
        finalSent = false;
        sink.finished();
    }
}
