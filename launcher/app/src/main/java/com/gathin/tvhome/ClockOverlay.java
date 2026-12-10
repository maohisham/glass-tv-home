package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextClock;

import java.io.File;

/**
 * A small clock in the top-right corner over every app, so the time can be read while watching anything.
 * Text only, no background. Hidden on Glass TV's own home screen (it has its own clock), with the screen off,
 * under a screensaver, or with {@code "overlay_clock": false}. Drawn by {@link HomeKeyService} as an
 * accessibility overlay: no extra permission, started at boot with the service. Main thread only.
 */
final class ClockOverlay {
    private static final String TAG = "TvHome.ClockOverlay";
    static final int TOP_DP = 24;
    static final int RIGHT_DP = 40;
    /** While shown: re-attach after a display-mode change, and move a little for burn-in. */
    private static final long CHECK_MS = 10 * 60_000L;

    private final Context ctx;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final float dp;

    private boolean enabled = true;
    private boolean homeInFront;
    private boolean screenOn = true;
    private boolean dreaming;
    private LinearLayout view;
    private WindowManager.LayoutParams lp;

    private final Runnable check = new Runnable() {
        @Override public void run() {
            if (view != null && !view.isAttachedToWindow()) {
                Log.w(TAG, "detached, re-attaching");
                view = null;
            }
            update();
            if (view != null) {
                place();
                try { wm.updateViewLayout(view, lp); } catch (RuntimeException ignored) {}
            }
        }
    };

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(a)) screenOn = false;
            else if (Intent.ACTION_SCREEN_ON.equals(a)) screenOn = true;
            else if (Intent.ACTION_DREAMING_STARTED.equals(a)) dreaming = true;
            else if (Intent.ACTION_DREAMING_STOPPED.equals(a)) dreaming = false;
            update();
        }
    };

    ClockOverlay(Context ctx, WindowManager wm) {
        this.ctx = ctx;
        this.wm = wm;
        this.dp = ctx.getResources().getDisplayMetrics().density;
    }

    void start(boolean homeInFront) {
        this.homeInFront = homeInFront;
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        screenOn = pm == null || pm.isInteractive();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_DREAMING_STARTED);
        f.addAction(Intent.ACTION_DREAMING_STOPPED);
        ctx.registerReceiver(screen, f);
        reloadSetting();
    }

    void stop() {
        try { ctx.unregisterReceiver(screen); } catch (RuntimeException ignored) {}
        hide();
    }

    void setHomeInFront(boolean inFront) {
        homeInFront = inFront;
        update();
    }

    /** Reads {@code overlay_clock} from config.json again (after the switch or a theme changed it). */
    void reloadSetting() {
        File dir = Config.dir(ctx);
        enabled = OverlayClock.enabled(dir == null ? null : Config.read(new File(dir, Config.FILE_NAME)));
        update();
    }

    private void update() {
        if (OverlayClock.visible(enabled, homeInFront, screenOn, dreaming)) show();
        else hide();
    }

    private void show() {
        if (view != null) return;
        // Digits and a smaller AM/PM beside them, on one baseline; the AM/PM text is empty in 24-hour mode.
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(text(OverlayClock.FORMAT_12H, OverlayClock.FORMAT_24H, OverlayClock.TIME_SP));
        TextClock ampm = text(OverlayClock.AMPM_12H, OverlayClock.AMPM_24H, OverlayClock.AMPM_SP);
        ampm.setPadding(Math.round(3 * dp), 0, 0, 0);
        row.addView(ampm);
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.RIGHT;
        place();
        try {
            wm.addView(row, lp);
            view = row;
        } catch (RuntimeException e) {
            Log.w(TAG, "could not show: " + e.getMessage());
        }
    }

    /** Bold Outfit with a soft shadow, so it reads over bright video. */
    private TextClock text(String format12, String format24, float sp) {
        TextClock t = new TextClock(ctx);
        t.setFormat12Hour(format12);
        t.setFormat24Hour(format24);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(0xD9FFFFFF);
        t.setShadowLayer(4 * dp, 0, dp, 0xB3000000);
        try {
            t.setTypeface(ctx.getResources().getFont(R.font.outfit));
            t.setFontVariationSettings(OverlayClock.FONT_WEIGHT);
        } catch (RuntimeException e) {
            t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        }
        return t;
    }

    private void place() {
        int[] s = OverlayClock.shiftDp(System.currentTimeMillis());
        lp.x = Math.round((RIGHT_DP + s[0]) * dp);
        lp.y = Math.round((TOP_DP + s[1]) * dp);
        main.removeCallbacks(check);
        main.postDelayed(check, CHECK_MS);
    }

    private void hide() {
        main.removeCallbacks(check);
        if (view == null) return;
        try { wm.removeView(view); } catch (RuntimeException ignored) {}
        view = null;
    }
}
