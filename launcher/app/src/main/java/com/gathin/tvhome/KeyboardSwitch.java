package com.gathin.tvhome;

/**
 * Switches the TV's keyboard to the Glass TV keyboard only while Home Assistant is typing into an app that
 * needs it (see {@link GlassKeyboardService}), and puts the user's own keyboard back afterwards, so the remote
 * can still type with its usual keyboard. The user's keyboard is remembered in a {@link Store} so it survives a
 * restart of the service. A keyboard the user picks by hand in the meantime is never overridden. Plain Java;
 * main thread only.
 */
final class KeyboardSwitch {
    interface Ime {
        /** The id of the current keyboard, or null when unknown. */
        String current();
        /** Makes this keyboard the current one; false when Android refused. */
        boolean select(String id);
    }

    interface Store {
        String previous();
        /** Remembers the user's keyboard; null forgets it. */
        void savePrevious(String id);
    }

    private final Ime ime;
    private final Store store;
    private final String glassId;
    private final long idleMs;
    private long lastUse;

    KeyboardSwitch(Ime ime, Store store, String glassId, long idleMs) {
        this.ime = ime;
        this.store = store;
        this.glassId = glassId;
        this.idleMs = idleMs;
    }

    /**
     * Makes sure the Glass TV keyboard is current. True when it was switched just now, so the caller should
     * give the app a moment to start it before typing; false when it already was, or could not be switched.
     */
    boolean engage(long nowMs) {
        String cur = ime.current();
        if (glassId.equals(cur)) {
            lastUse = nowMs;
            return false;
        }
        if (cur == null || !ime.select(glassId)) return false;
        store.savePrevious(cur);
        lastUse = nowMs;
        return true;
    }

    /** True while a switch made by this class is waiting to be undone. */
    boolean engaged() {
        return store.previous() != null && glassId.equals(ime.current());
    }

    /** True when nothing used the keyboard for the idle time. */
    boolean idle(long nowMs) {
        return nowMs - lastUse >= idleMs;
    }

    /** Puts the user's keyboard back, unless they have chosen another one since. */
    void release() {
        String prev = store.previous();
        if (prev == null) return;
        if (glassId.equals(ime.current())) ime.select(prev);
        store.savePrevious(null);
    }
}
