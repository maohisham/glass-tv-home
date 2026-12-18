package com.gathin.tvhome;

/**
 * Keeps at most one pointer window on screen. A window that was just added is not attached until the next
 * frame, so "is it attached?" is the wrong test: fast moves from Home Assistant would add a new window each
 * time and leak them. This holds the window from the moment it is added until it is removed. Plain Java so it
 * can be tested without a device; main thread only.
 */
final class PointerOverlay<W> {
    interface Windows<W> {
        /** Adds a pointer window centred on x, y; null when it could not be added. */
        W add(int x, int y);
        void move(W window, int x, int y);
        void remove(W window);
    }

    private final Windows<W> windows;
    private W window;

    PointerOverlay(Windows<W> windows) {
        this.windows = windows;
    }

    /** Shows the pointer at x, y, adding its window only when there is none. */
    void showAt(int x, int y) {
        if (window == null) {
            window = windows.add(x, y);
        } else {
            windows.move(window, x, y);
        }
    }

    void hide() {
        if (window == null) return;
        W w = window;
        window = null;
        windows.remove(w);
    }

    boolean isShown() {
        return window != null;
    }
}
