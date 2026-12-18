package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The Android side of {@link HaInputCommands}: types into the focused field, and draws a pointer over every
 * app that Home Assistant moves, taps and scrolls with. Everything goes through the accessibility service
 * (no extra permission); the pointer is an accessibility overlay that is hidden a few seconds after its last
 * move. Main thread only.
 */
final class RemoteInput implements HaInputCommands.Target {
    private static final String TAG = "TvHome.RemoteInput";
    private static final long HIDE_AFTER_MS = 6000;
    private static final long LONG_TAP_MS = 700;

    private final AccessibilityService service;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final float dp;

    private static final long KEYBOARD_IDLE_MS = 45_000;
    private static final long KEYBOARD_CHECK_MS = 10_000;
    private static final long KEYBOARD_START_MS = 700;

    private final KeyboardSwitch keyboard;
    private String pendingText;
    private final Runnable applyPending = new Runnable() {
        @Override public void run() {
            String t = pendingText;
            pendingText = null;
            if (t != null) typeNow(t);
        }
    };
    private final Runnable keyboardCheck = new Runnable() {
        @Override public void run() {
            if (!keyboard.engaged()) return;
            if (keyboard.idle(SystemClock.uptimeMillis())) keyboard.release();
            else main.postDelayed(this, KEYBOARD_CHECK_MS);
        }
    };

    // The arrow glides to where Home Assistant put it, redrawn at most once per screen frame.
    private final PointerSmoother smoother = new PointerSmoother(30);
    private boolean frameScheduled;
    private long lastFrameNs;
    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            frameScheduled = false;
            if (!pointer.isShown()) return;
            double dt = lastFrameNs == 0 ? 16 : (frameTimeNanos - lastFrameNs) / 1e6;
            lastFrameNs = frameTimeNanos;
            boolean moving = smoother.step(dt);
            pointer.showAt(smoother.x(), smoother.y());
            if (moving) scheduleFrame();
            else lastFrameNs = 0;
        }
    };

    private void scheduleFrame() {
        if (frameScheduled) return;
        frameScheduled = true;
        Choreographer.getInstance().postFrameCallback(frame);
    }

    private final PointerOverlay<View> pointer;
    private final GestureGate gestures = new GestureGate(1000);
    private final ScrollAccumulator scrolls = new ScrollAccumulator(70, 400);
    private int x = -1;
    private int y = -1;
    private PointerSettings settings;
    private final TapTracker taps = new TapTracker();
    private GestureDescription.StrokeDescription lastStroke;
    private final DragSession drag = new DragSession(new DragSession.Sink() {
        @Override
        public boolean segment(int fx, int fy, int tx, int ty, boolean more, long ms) {
            return dragStroke(fx, fy, tx, ty, more, ms);
        }
        @Override
        public void finished() {
            lastStroke = null;
            gestures.finished();
            main.removeCallbacks(dragWatch);
        }
    });
    private final Runnable dragWatch = new Runnable() {
        @Override public void run() {
            if (!drag.active()) return;
            if (drag.expired(SystemClock.uptimeMillis())) {
                Log.w(TAG, "no drag for a while: letting go");
                drag.end(SystemClock.uptimeMillis());
            } else {
                main.postDelayed(this, 2000);
            }
        }
    };

    private final Runnable hide = new Runnable() {
        @Override public void run() { showPointer(false); }
    };

    RemoteInput(AccessibilityService service, WindowManager wm) {
        this.service = service;
        this.wm = wm;
        this.dp = service.getResources().getDisplayMetrics().density;
        this.settings = readSettings();
        this.pointer = new PointerOverlay<>(new DotWindows());
        SystemKeyboard sys = new SystemKeyboard(service);
        String glass = new ComponentName(service, GlassKeyboardService.class).flattenToShortString();
        this.keyboard = new KeyboardSwitch(sys, sys, glass, KEYBOARD_IDLE_MS,
                "com.google.android.tv.remote.service/", "com.nvidia.shield.remote.server/",
                "com.google.android.katniss/");
        keyboard.recover();
        // A switch left over from before this service restarted is undone after the idle time.
        if (keyboard.engaged()) {
            keyboard.engage(SystemClock.uptimeMillis());
            main.postDelayed(keyboardCheck, KEYBOARD_CHECK_MS);
        }
    }

    /** A remote button was pressed: if we had switched keyboards for typing, give the user's keyboard back. */
    void remoteKeyPressed() {
        if (keyboard.engaged()) {
            main.removeCallbacks(keyboardCheck);
            main.removeCallbacks(applyPending);
            pendingText = null;
            keyboard.release();
        }
    }

    private PointerSettings readSettings() {
        java.io.File dir = Config.dir(service);
        return PointerSettings.from(dir == null ? null : Config.read(new java.io.File(dir, Config.FILE_NAME)));
    }

    /** Launcher Settings changed the pointer: apply it now and show the arrow so the change can be seen. */
    void settingsChanged() {
        settings = readSettings();
        boolean wasShown = pointer.isShown();
        pointer.hide();
        showPointer(true);
        if (!wasShown) main.postDelayed(hide, HIDE_AFTER_MS);
    }

    void stop() {
        if (drag.active()) drag.end(SystemClock.uptimeMillis());
        main.removeCallbacks(dragWatch);
        main.removeCallbacks(keyboardCheck);
        main.removeCallbacks(applyPending);
        gestures.stop();
        showPointer(false);
    }

    @Override
    public boolean setText(String text) {
        if (typeNow(text)) {
            keyboard.engage(SystemClock.uptimeMillis()); // keeps a switch we made alive; no-op otherwise
            return true;
        }
        // Apps that draw their own screen (YouTube) have no text field to find: switch to the Glass TV keyboard
        // for a while and type again once the app has started it. The latest text wins.
        if (keyboard.engage(SystemClock.uptimeMillis())) {
            pendingText = text;
            main.removeCallbacks(applyPending);
            main.postDelayed(applyPending, KEYBOARD_START_MS);
            main.removeCallbacks(keyboardCheck);
            main.postDelayed(keyboardCheck, KEYBOARD_CHECK_MS);
            return true;
        }
        if (pendingText != null) {
            pendingText = text;
            return true;
        }
        return false;
    }

    /** Types into the Glass TV keyboard's field if it is active, else into the focused Android text field. */
    private boolean typeNow(String text) {
        // Glass TV's own keyboard, when it is selected, reaches every app, including ones with no Android text field.
        if (ImeTyper.setText(text)) return true;
        AccessibilityNodeInfo field = focusedField();
        if (field == null) {
            Log.w(TAG, "no focused text field (apps that draw their own keyboard, like YouTube, have none)");
            return false;
        }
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
        if (ImeTyper.enter()) return true;
        if (Build.VERSION.SDK_INT < 30) return false;
        AccessibilityNodeInfo field = focusedField();
        if (field == null) {
            Log.w(TAG, "enter: no focused text field");
            return false;
        }
        return field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
    }

    /** The field with input focus, or else an editable field with accessibility focus; null when none. */
    private AccessibilityNodeInfo focusedField() {
        // Asks for the focused node directly: much cheaper than fetching the whole window tree first.
        AccessibilityNodeInfo f = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (f != null) return f;
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root == null) return null;
        f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (f != null) return f;
        f = root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY);
        return f != null && f.isEditable() ? f : null;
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
        int[] p = PointerMath.move(x, y, settings.scale(dx), settings.scale(dy), m.widthPixels, m.heightPixels);
        x = p[0];
        y = p[1];
        smoother.setTarget(x, y);
        if (!pointer.isShown()) {
            smoother.jumpTo(x, y);
            pointer.showAt(x, y);
        } else {
            scheduleFrame();
        }
        main.removeCallbacks(hide);
        main.postDelayed(hide, HIDE_AFTER_MS);
    }

    @Override
    public void tap() {
        if (x < 0 || drag.active()) return;
        // A quick second tap must reach the app as a real touch, or it is not a double-tap.
        boolean second = taps.isDouble(x, y, SystemClock.uptimeMillis());
        // Apps made for the remote often ignore touch but answer a click on the item itself.
        AccessibilityNodeInfo item = second ? null : clickableAtPointer();
        if (item != null && item.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            main.removeCallbacks(hide);
            main.postDelayed(hide, HIDE_AFTER_MS);
            return;
        }
        Path p = new Path();
        p.moveTo(x, y);
        gesture(p, 50);
        main.removeCallbacks(hide);
        main.postDelayed(hide, HIDE_AFTER_MS);
    }

    @Override
    public void scroll(int step) {
        if (x < 0 || step == 0 || drag.active()) return;
        // Small steps are added up: a swipe shorter than the touch slop would be a tap, not a scroll.
        int dy = scrolls.add(step, SystemClock.uptimeMillis());
        if (dy == 0) return;
        DisplayMetrics m = service.getResources().getDisplayMetrics();
        // The finger moves the opposite way to the content: swiping up scrolls down. Near a screen edge the
        // swipe starts further in, so it keeps its length (a short swipe would be a tap).
        int[] ends = PointerMath.swipe(y, dy, m.heightPixels);
        if (ends[0] == ends[1]) return;
        Path p = new Path();
        p.moveTo(x, ends[0]);
        p.lineTo(x, ends[1]);
        gesture(p, 100);
    }

    @Override
    public void dragStart() {
        if (x < 0) {
            showPointer(true);
        }
        if (drag.active()) return;
        long now = SystemClock.uptimeMillis();
        if (!gestures.tryStart(now)) return;
        keepPointer();
        if (!drag.start(x, y, now)) return; // the sink already freed the gate
        main.removeCallbacks(dragWatch);
        main.postDelayed(dragWatch, 2000);
    }

    @Override
    public void dragBy(int dx, int dy) {
        moveBy(dx, dy);
        if (drag.active()) drag.moveTo(x, y, SystemClock.uptimeMillis());
    }

    @Override
    public void dragEnd() {
        if (drag.active()) drag.end(SystemClock.uptimeMillis());
        keepPointer();
    }

    @Override
    public void longTap() {
        if (x < 0 || drag.active()) return;
        Path p = new Path();
        p.moveTo(x, y);
        gesture(p, LONG_TAP_MS);
        keepPointer();
    }

    @Override
    public void doubleTap() {
        if (x < 0 || drag.active()) return;
        if (!gestures.tryStart(SystemClock.uptimeMillis())) return;
        Path a = new Path();
        a.moveTo(x, y);
        Path b = new Path();
        b.moveTo(x, y);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(a, 0, 50))
                .addStroke(new GestureDescription.StrokeDescription(b, 170, 50))
                .build();
        dispatch(g);
        keepPointer();
    }

    private void keepPointer() {
        main.removeCallbacks(hide);
        main.postDelayed(hide, HIDE_AFTER_MS);
    }

    /** One stroke of a drag. A later stroke continues the one before it. */
    private boolean dragStroke(int fx, int fy, int tx, int ty, boolean more, long ms) {
        Path p = new Path();
        p.moveTo(fx, fy);
        if (tx != fx || ty != fy) p.lineTo(tx, ty);
        GestureDescription.StrokeDescription st;
        try {
            st = lastStroke == null
                    ? new GestureDescription.StrokeDescription(p, 0, ms, more)
                    : lastStroke.continueStroke(p, 0, ms, more);
        } catch (RuntimeException e) {
            Log.w(TAG, "drag stroke refused: " + e.getMessage());
            return false;
        }
        lastStroke = st;
        AccessibilityService.GestureResultCallback done = new AccessibilityService.GestureResultCallback() {
            @Override public void onCompleted(GestureDescription d) { drag.segmentDone(SystemClock.uptimeMillis()); }
            @Override public void onCancelled(GestureDescription d) { drag.cancelled(); }
        };
        try {
            return service.dispatchGesture(new GestureDescription.Builder().addStroke(st).build(), done, main);
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public void showPointer(boolean show) {
        main.removeCallbacks(hide);
        if (!show) {
            pointer.hide();
            Choreographer.getInstance().removeFrameCallback(frame);
            frameScheduled = false;
            lastFrameNs = 0;
            return;
        }
        if (x < 0) {
            DisplayMetrics m = service.getResources().getDisplayMetrics();
            x = m.widthPixels / 2;
            y = m.heightPixels / 2;
        }
        if (!pointer.isShown()) smoother.jumpTo(x, y);
        smoother.setTarget(x, y);
        pointer.showAt(smoother.x(), smoother.y());
        main.postDelayed(hide, HIDE_AFTER_MS);
    }

    /** The clickable item under the pointer in the top-most app or system window there, or null. */
    private AccessibilityNodeInfo clickableAtPointer() {
        List<AccessibilityWindowInfo> windows;
        try {
            windows = new ArrayList<>(service.getWindows());
        } catch (RuntimeException e) {
            return null;
        }
        Collections.sort(windows, (a, b) -> Integer.compare(b.getLayer(), a.getLayer()));
        Rect r = new Rect();
        for (AccessibilityWindowInfo w : windows) {
            if (w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
            w.getBoundsInScreen(r);
            if (!r.contains(x, y)) continue;
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null) return null;
            Item hit = NodeHit.clickableAt(new Item(root), x, y);
            return hit == null ? null : hit.node;
        }
        return null;
    }

    /** {@link NodeHit}'s view of an accessibility node. */
    private static final class Item implements NodeHit.Node<Item> {
        final AccessibilityNodeInfo node;
        private final Rect bounds = new Rect();

        Item(AccessibilityNodeInfo node) {
            this.node = node;
            node.getBoundsInScreen(bounds);
        }
        @Override public boolean contains(int px, int py) { return bounds.contains(px, py); }
        @Override public boolean clickable() { return node.isClickable() && node.isEnabled(); }
        @Override public boolean visible() { return node.isVisibleToUser(); }
        @Override public int childCount() { return node.getChildCount(); }
        @Override public Item child(int i) {
            AccessibilityNodeInfo c = node.getChild(i);
            return c == null ? null : new Item(c);
        }
    }

    /** The pointer's window: an arrow in an accessibility overlay that never takes touches or focus. */
    private final class DotWindows implements PointerOverlay.Windows<View> {
        @Override
        public View add(int px, int py) {
            PointerArrowView v = new PointerArrowView(service, settings);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    v.widthPx(), v.heightPx(),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = PointerMath.tipOrigin(px, v.tipInset());
            lp.y = PointerMath.tipOrigin(py, v.tipInset());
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
            int inset = ((PointerArrowView) v).tipInset();
            lp.x = PointerMath.tipOrigin(px, inset);
            lp.y = PointerMath.tipOrigin(py, inset);
            try { wm.updateViewLayout(v, lp); } catch (RuntimeException ignored) {}
        }

        @Override
        public void remove(View v) {
            try { wm.removeView(v); } catch (RuntimeException ignored) {}
        }
    }

    private void gesture(Path path, long durationMs) {
        if (!gestures.tryStart(SystemClock.uptimeMillis())) return;
        dispatch(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, durationMs))
                .build());
    }

    /** Sends a gesture the gate has already allowed; frees the gate when it ends or is refused. */
    private void dispatch(GestureDescription g) {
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
