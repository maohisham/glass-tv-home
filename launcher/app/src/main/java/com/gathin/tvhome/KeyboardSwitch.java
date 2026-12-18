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
        /** The keyboard to give back while a switch is in force; null when none is. */
        String previous();
        void savePrevious(String id);
        /** The user's own keyboard as last seen, kept for good (not a system keyboard that took over). */
        String lastGood();
        void saveLastGood(String id);
    }

    private final Ime ime;
    private final Store store;
    private final String glassId;
    private final long idleMs;
    private final String[] avoid;
    private long lastUse;

    /** {@code avoid}: id prefixes of system keyboards that must never be remembered as the user's own. */
    KeyboardSwitch(Ime ime, Store store, String glassId, long idleMs, String... avoid) {
        this.ime = ime;
        this.store = store;
        this.glassId = glassId;
        this.idleMs = idleMs;
        this.avoid = avoid;
    }

    private boolean usable(String id) {
        if (id == null || id.equals(glassId)) return false;
        for (String a : avoid) if (id.startsWith(a)) return false;
        return true;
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
        if (cur == null) return false;
        // Go back to the user's own keyboard, never to a system one that happens to be current right now.
        String back = usable(cur) ? cur : store.lastGood();
        if (!usable(back) || !ime.select(glassId)) return false;
        if (usable(cur)) store.saveLastGood(cur);
        store.savePrevious(back);
        lastUse = nowMs;
        return true;
    }

    /**
     * For when the service starts: if the Glass TV keyboard or a system one is left current (an update replaced
     * the app while it was in use, or the TV's remote service took over) and the user's own keyboard is known,
     * put it back. A keyboard the user chose is left alone. True when it switched.
     */
    boolean recover() {
        String cur = ime.current();
        String saved = store.previous();
        if (saved != null) {
            if (glassId.equals(cur)) return false; // a switch of ours is still in force; release undoes it
            // The Glass TV keyboard is gone (an update replaced it and Android fell back to its default):
            // forget the stale switch, and give the user's keyboard back unless they chose another.
            store.savePrevious(null);
            if (cur == null || usable(cur)) return false;
            String back = usable(saved) ? saved : store.lastGood();
            return usable(back) && ime.select(back);
        }
        String good = store.lastGood();
        if (cur == null || usable(cur) || !usable(good)) return false;
        return ime.select(good);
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
        if (!usable(prev)) prev = store.lastGood();
        if (usable(prev) && glassId.equals(ime.current())) ime.select(prev);
        store.savePrevious(null);
    }
}
