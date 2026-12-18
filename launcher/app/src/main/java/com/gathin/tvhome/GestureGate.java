package com.gathin.tvhome;

/**
 * Lets one gesture run at a time, and none once the service is stopping. On Android 11 the system process
 * crashes (MotionEventInjector.notifyService) when a gesture finishes after the accessibility service was cut
 * off, so we keep gestures short and never stacked. A gesture whose callback never comes stops blocking after
 * {@code timeoutMs}. Plain Java; main thread only.
 */
final class GestureGate {
    private final long timeoutMs;
    private boolean busy;
    private long startedAt;
    private boolean stopped;

    GestureGate(long timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    /** True when a gesture may start now (and marks it running). */
    boolean tryStart(long nowMs) {
        if (stopped) return false;
        if (busy && nowMs - startedAt < timeoutMs) return false;
        busy = true;
        startedAt = nowMs;
        return true;
    }

    /** The running gesture completed, was cancelled, or was not accepted. */
    void finished() {
        busy = false;
    }

    void stop() {
        stopped = true;
    }
}
