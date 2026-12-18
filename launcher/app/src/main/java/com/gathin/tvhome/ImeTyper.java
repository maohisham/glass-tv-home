package com.gathin.tvhome;

/**
 * Where typed text from Home Assistant goes when Glass TV is the TV's selected keyboard. The keyboard service
 * ({@link GlassKeyboardService}) registers the text field the focused app opened; {@link RemoteInput} tries it
 * first, because it works in apps that draw their own screen (YouTube on Android TV) where accessibility finds
 * no text field. Plain Java behind {@link Field}; main thread only.
 */
final class ImeTyper {
    interface Field {
        /** Replaces the whole text of the field; false when the app refuses. */
        boolean replaceAll(String text);
        /** Deletes this many characters before the cursor (Backspace); false when the app refuses. */
        boolean deleteBack(int count);
        /** Types text at the cursor; false when the app refuses. */
        boolean commit(String text);
        /** Presses the keyboard's action key (Enter, Search, Go). */
        boolean enter();
        boolean back();
    }

    private static Field active;
    /** The text last sent into the active field, or null before the first send. */
    private static String last;

    private ImeTyper() {}

    /** Called whenever an app opens a field: what we know about its text is no longer valid. */
    static void attach(Field f) {
        active = f;
        last = null;
    }

    /** Detaches {@code f}; null detaches whatever is active. A newer field is kept. */
    static void detach(Field f) {
        if (f == null || active == f) {
            active = null;
            last = null;
        }
    }

    static boolean isActive() {
        return active != null;
    }

    /**
     * Sets the field's text to {@code text}. Home Assistant sends the whole text on every keystroke; the first
     * send replaces the field, then only the difference is typed (Backspace for what was removed, then the new
     * letters), which also works in apps that turn typing into key presses and ignore select-all.
     */
    static boolean setText(String text) {
        if (active == null) return false;
        boolean ok;
        if (last == null) {
            ok = active.replaceAll(text);
        } else {
            int p = 0;
            int max = Math.min(last.length(), text.length());
            while (p < max && last.charAt(p) == text.charAt(p)) p++;
            int removed = last.length() - p;
            String added = text.substring(p);
            ok = (removed == 0 || active.deleteBack(removed)) && (added.isEmpty() || active.commit(added));
        }
        last = ok ? text : null;
        return ok;
    }

    static boolean enter() {
        return active != null && active.enter();
    }

    static boolean back() {
        return active != null && active.back();
    }
}
