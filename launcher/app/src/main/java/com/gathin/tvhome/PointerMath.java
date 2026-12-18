package com.gathin.tvhome;

/** Keeps the on-screen pointer inside the screen. Plain Java so it can be tested without a device. */
final class PointerMath {
    private PointerMath() {}

    /** Returns {x, y} after moving by dx, dy, never outside 0..width-1 and 0..height-1. */
    static int[] move(int x, int y, int dx, int dy, int width, int height) {
        int maxX = Math.max(0, width - 1);
        int maxY = Math.max(0, height - 1);
        return new int[] {
                Math.max(0, Math.min(maxX, x + dx)),
                Math.max(0, Math.min(maxY, y + dy))};
    }

    /** Where to put a pointer window's top-left corner so that its tip, {@code tipOffset} in from it, is on {@code point}. */
    static int tipOrigin(int point, int tipOffset) {
        return point - tipOffset;
    }

    /**
     * The start and end y of a vertical swipe of {@code dy} pixels (positive: the finger moves up) at height
     * {@code y} on a screen {@code height} tall. Near an edge the start moves back so the swipe keeps its full
     * length: a swipe cut short is a tap, not a scroll.
     */
    static int[] swipe(int y, int dy, int height) {
        int max = Math.max(0, height - 1);
        int len = Math.max(-max, Math.min(max, dy));
        int start = Math.max(0, Math.min(max, y));
        int end = start - len;
        if (end < 0) {
            start -= end;
            end = 0;
        } else if (end > max) {
            start -= end - max;
            end = max;
        }
        return new int[] {start, end};
    }
}
