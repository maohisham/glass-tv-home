package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

/**
 * The real TV settings behind {@link KeyboardSwitch}. The current keyboard is read from settings (readable by
 * any app), and switched with the accessibility service's own {@code SoftKeyboardController.switchToInputMethod}
 * (Android 11+, both keyboards must already be enabled), so no extra permission is needed. The user's keyboard is
 * remembered in preferences.
 */
final class SystemKeyboard implements KeyboardSwitch.Ime, KeyboardSwitch.Store {
    private static final String TAG = "TvHome.Keyboard";
    private static final String PREFS = "keyboard_switch";
    private static final String KEY_PREVIOUS = "previous";
    private static final String KEY_LAST_GOOD = "last_good";

    private final AccessibilityService service;
    private final ContentResolver resolver;
    private final SharedPreferences prefs;

    SystemKeyboard(AccessibilityService service) {
        this.service = service;
        this.resolver = service.getContentResolver();
        this.prefs = service.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @Override
    public String current() {
        return Settings.Secure.getString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD);
    }

    @Override
    public boolean select(String id) {
        if (Build.VERSION.SDK_INT < 30) return false; // switchToInputMethod is Android 11+
        try {
            String from = current();
            boolean ok = service.getSoftKeyboardController().switchToInputMethod(id);
            Log.i(TAG, "keyboard " + from + " -> " + id + (ok ? "" : " refused"));
            if (!ok) Log.w(TAG, "could not switch keyboards (is " + id + " enabled?)");
            return ok;
        } catch (RuntimeException e) {
            Log.w(TAG, "could not switch keyboards: " + e.getClass().getSimpleName());
            return false;
        }
    }

    @Override
    public String previous() {
        return prefs.getString(KEY_PREVIOUS, null);
    }

    @Override
    public void savePrevious(String id) {
        SharedPreferences.Editor e = prefs.edit();
        if (id == null) e.remove(KEY_PREVIOUS); else e.putString(KEY_PREVIOUS, id);
        e.apply();
    }

    @Override
    public String lastGood() {
        return prefs.getString(KEY_LAST_GOOD, null);
    }

    @Override
    public void saveLastGood(String id) {
        prefs.edit().putString(KEY_LAST_GOOD, id).apply();
    }
}
