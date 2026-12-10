package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;

/**
 * The Home Assistant pop-ups drawn over any app by {@link HomeKeyService}: a notification card (bottom
 * right) and a camera card (top right). They never take focus, so the remote keeps driving the app below;
 * Back closes them. Pictures are fetched from the owner's Home Assistant only, on a thread of their own;
 * nothing runs while no card is shown. Main thread only, except where noted.
 */
final class HaPopups implements HaPopupCommands.Popups {
    private static final String TAG = "TvHome.HaPopups";
    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 10_000;
    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;

    private final Context ctx;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final float dp;

    // Notification card
    private LinearLayout noteView;
    private ImageView noteImage;
    private int noteGeneration;
    private final Runnable hideNote = this::hideNotification;

    HaPopups(Context ctx, WindowManager wm) {
        this.ctx = ctx;
        this.wm = wm;
        this.dp = ctx.getResources().getDisplayMetrics().density;
    }

    /** True while a card is on screen (Back then closes them). */
    boolean anyShown() {
        return noteView != null;
    }

    void hideAll() {
        hideNotification();
    }

    // ---- notification card ----

    @Override
    public void showNotification(HaPopupRequest.Notification n, String imageUrl) {
        hideNotification();
        int gen = ++noteGeneration;
        LinearLayout card = card();
        int width = (int) (dp * 360);
        if (imageUrl != null) {
            noteImage = new ImageView(ctx);
            noteImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            noteImage.setBackgroundColor(0x33000000);
            noteImage.setVisibility(View.GONE);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(width - (int) (dp * 32), (width - (int) (dp * 32)) * 9 / 16);
            ip.bottomMargin = (int) (dp * 10);
            card.addView(noteImage, ip);
        }
        if (!n.title.isEmpty()) card.addView(label(n.title, 18, true, 0xFFFFFFFF));
        if (!n.message.isEmpty()) card.addView(label(n.message, 15, false, 0xE6FFFFFF));
        if (!attach(card, Gravity.BOTTOM | Gravity.END, width)) {
            noteImage = null;
            return;
        }
        noteView = card;
        main.postDelayed(hideNote, n.seconds * 1000L);
        if (imageUrl != null) loadStill(imageUrl, gen, width);
    }

    @Override
    public void hideNotification() {
        main.removeCallbacks(hideNote);
        noteGeneration++;
        detach(noteView);
        noteView = null;
        noteImage = null;
    }

    /** Fetches one picture on a thread of its own and shows it if the card is still the same one. */
    private void loadStill(String url, int gen, int maxWidth) {
        String token = HaLink.get().token();
        Thread t = new Thread(() -> {
            Bitmap bmp = null;
            try (HaHttp.Response r = HaHttp.get(url, token, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS, null)) {
                if (r.head.status == 200) bmp = decode(HaHttp.readAll(r.body, MAX_IMAGE_BYTES), maxWidth);
                else Log.w(TAG, "notification picture: Home Assistant answered " + r.head.status);
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "notification picture failed: " + e.getClass().getSimpleName());
            }
            Bitmap b = bmp;
            if (b == null) return;
            main.post(() -> {
                if (gen != noteGeneration || noteImage == null) return;
                noteImage.setImageBitmap(b);
                noteImage.setVisibility(View.VISIBLE);
            });
        }, "HaPopupImage");
        t.setDaemon(true);
        t.start();
    }

    // ---- shared ----

    /** Decodes a JPEG/PNG scaled down to about {@code maxWidth} pixels wide; null if it is not a picture. */
    static Bitmap decode(byte[] bytes, int maxWidth) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = sampleSize(o.outWidth, maxWidth);
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
    }

    /** The largest power of two that keeps the picture at least {@code maxWidth} wide (1 if already small). */
    static int sampleSize(int width, int maxWidth) {
        int s = 1;
        while (maxWidth > 0 && width / (s * 2) >= maxWidth) s *= 2;
        return s;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (dp * 16);
        c.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC101418);
        bg.setCornerRadius(dp * 16);
        bg.setStroke((int) Math.max(1, dp), 0x33FFFFFF);
        c.setBackground(bg);
        return c;
    }

    private TextView label(String text, int sp, boolean bold, int color) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setMaxLines(sp >= 18 ? 2 : 6);
        return t;
    }

    private boolean attach(View v, int gravity, int width) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                width, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = gravity;
        lp.x = (int) (dp * 32);
        lp.y = (int) (dp * 32);
        try {
            wm.addView(v, lp);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "could not show the pop-up: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private void detach(View v) {
        if (v == null) return;
        try {
            wm.removeView(v);
        } catch (RuntimeException ignored) { }
    }
}
