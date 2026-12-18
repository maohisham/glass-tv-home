package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * The Android side of {@link HaInputCommands}: types into the focused field, and draws a pointer over every
 * app that Home Assistant moves, taps and scrolls with. Everything goes through the accessibility service
 * (no extra permission); the pointer is an accessibility overlay that is hidden a few seconds after its last
 * move. Main thread only.
 */
final class RemoteInput implements HaInputCommands.Target {
    private static final String TAG = "TvHome.RemoteInput";
    private static final long HIDE_AFTER_MS = 6000;
    private static final int POINTER_DP = 16;

    private final AccessibilityService service;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final float dp;

    private final PointerOverlay<View> pointer;
    private final GestureGate gestures = new GestureGate(1000);
    private int x = -1;
    private int y = -1;

    private final Runnable hide = new Runnable() {
        @Override public void run() { showPointer(false); }
    };

    RemoteInput(AccessibilityService service, WindowManager wm) {
        this.service = service;
        this.wm = wm;
        this.dp = service.getResources().getDisplayMetrics().density;
        this.pointer = new PointerOverlay<>(new DotWindows());
    }

    void stop() {
        gestures.stop();
        showPointer(false);
    }

    @Override
    public boolean setText(String text) {
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (field == null) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        boolean ok = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (ok) {
            // Leave the cursor after the typed text, as typing would.
            Bundle sel = new Bundle();
            sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, text.length());
            sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, text.length());
            field.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel);
        } else {
            Log.w(TAG, "the focused field did not accept text");
        }
        return ok;
    }

    @Override
    public boolean enter() {
        if (Build.VERSION.SDK_INT < 30) return false;
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (field == null) return false;
        return field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
    }

    @Override
    public boolean back() {
        return service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
    }

    @Override
    public void moveBy(int dx, int dy) {
        DisplayMetrics m = service.getResources().getDisplayMetrics();
        if (x < 0) {
            x = m.widthPixels / 2;
            y = m.heightPixels / 2;
        }
        int[] p = PointerMath.move(x, y, dx, dy, m.widthPixels, m.heightPixels);
        x = p[0];
        y = p[1];
        pointer.showAt(x, y);
        main.removeCallbacks(hide);
        main.postDelayed(hide, HIDE_AFTER_MS);
    }

    @Override
    public void tap() {
        if (x < 0) return;
        Path p = new Path();
        p.moveTo(x, y);
        gesture(p, 50);
        main.removeCallbacks(hide);
        main.postDelayed(hide, HIDE_AFTER_MS);
    }

    @Override
    public void scroll(int dy) {
        if (x < 0 || dy == 0) return;
        DisplayMetrics m = service.getResources().getDisplayMetrics();
        // The finger moves the opposite way to the content: swiping up scrolls down.
        int endY = Math.max(0, Math.min(m.heightPixels - 1, y - dy));
        if (endY == y) return;
        Path p = new Path();
        p.moveTo(x, y);
        p.lineTo(x, endY);
        gesture(p, 100);
    }

    @Override
    public void showPointer(boolean show) {
        main.removeCallbacks(hide);
        if (!show) {
            pointer.hide();
            return;
        }
        if (x < 0) {
            DisplayMetrics m = service.getResources().getDisplayMetrics();
            x = m.widthPixels / 2;
            y = m.heightPixels / 2;
        }
        pointer.showAt(x, y);
        main.postDelayed(hide, HIDE_AFTER_MS);
    }

    /** The pointer's window: a white dot in an accessibility overlay that never takes touches or focus. */
    private final class DotWindows implements PointerOverlay.Windows<View> {
        @Override
        public View add(int px, int py) {
            int size = Math.round(POINTER_DP * dp);
            View v = new View(service);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(0xF2FFFFFF);
            dot.setStroke(Math.round(2 * dp), 0xFF000000);
            v.setBackground(dot);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(size, size,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = PointerMath.dotOrigin(px, size);
            lp.y = PointerMath.dotOrigin(py, size);
            try {
                wm.addView(v, lp);
                return v;
            } catch (RuntimeException e) {
                Log.w(TAG, "could not show the pointer: " + e.getMessage());
                return null;
            }
        }

        @Override
        public void move(View v, int px, int py) {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) v.getLayoutParams();
            if (lp == null) return;
            lp.x = PointerMath.dotOrigin(px, lp.width);
            lp.y = PointerMath.dotOrigin(py, lp.height);
            try { wm.updateViewLayout(v, lp); } catch (RuntimeException ignored) {}
        }

        @Override
        public void remove(View v) {
            try { wm.removeView(v); } catch (RuntimeException ignored) {}
        }
    }

    private void gesture(Path path, long durationMs) {
        if (!gestures.tryStart(SystemClock.uptimeMillis())) return;
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, durationMs))
                .build();
        AccessibilityService.GestureResultCallback done = new AccessibilityService.GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) { gestures.finished(); }
            @Override public void onCancelled(GestureDescription d) { gestures.finished(); }
        };
        boolean ok;
        try {
            ok = service.dispatchGesture(g, done, main);
        } catch (RuntimeException e) {
            ok = false;
        }
        if (!ok) {
            gestures.finished();
            Log.w(TAG, "the gesture was not accepted");
        }
    }
}
