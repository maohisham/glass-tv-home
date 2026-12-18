package com.gathin.tvhome;

/**
 * Glides the drawn pointer towards where Home Assistant last put it, so moves that arrive every 40 to 100 ms
 * look continuous, and the pointer window is updated at most once per screen frame however fast they arrive.
 * Taps still use the true target. Exponential approach with time constant {@code tauMs}: never overshoots.
 * Plain Java; main thread only.
 */
final class PointerSmoother {
    private final double tauMs;
    private double cx, cy, tx, ty;

    PointerSmoother(double tauMs) {
        this.tauMs = tauMs;
    }

    void jumpTo(int x, int y) {
        cx = tx = x;
        cy = ty = y;
    }

    void setTarget(int x, int y) {
        tx = x;
        ty = y;
    }

    /** Advances by {@code dtMs}; true while the pointer is still on its way (another frame is needed). */
    boolean step(double dtMs) {
        if (cx == tx && cy == ty) return false;
        double a = 1 - Math.exp(-Math.max(0, dtMs) / tauMs);
        cx += (tx - cx) * a;
        cy += (ty - cy) * a;
        if (Math.abs(tx - cx) < 0.5 && Math.abs(ty - cy) < 0.5) {
            cx = tx;
            cy = ty;
            return false;
        }
        return true;
    }

    int x() {
        return (int) Math.round(cx);
    }

    int y() {
        return (int) Math.round(cy);
    }
}
