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
        /** Presses the keyboard's action key (Enter, Search, Go). */
        boolean enter();
        boolean back();
    }

    private static Field active;

    private ImeTyper() {}

    static void attach(Field f) {
        active = f;
    }

    /** Detaches {@code f}; null detaches whatever is active. A newer field is kept. */
    static void detach(Field f) {
        if (f == null || active == f) active = null;
    }

    static boolean isActive() {
        return active != null;
    }

    static boolean setText(String text) {
        return active != null && active.replaceAll(text);
    }

    static boolean enter() {
        return active != null && active.enter();
    }

    static boolean back() {
        return active != null && active.back();
    }
}
