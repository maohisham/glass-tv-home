package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;

/**
 * The Home Assistant pop-ups drawn over any app by {@link HomeKeyService}: a small notification card and a
 * small picture-in-picture camera card, both in the bottom-right corner (the notification sits just above the
 * camera when both show). No dimming, nothing full-screen. They never take focus, so the remote keeps driving the app below;
 * Back closes them. Pictures are fetched from the owner's Home Assistant only, on a thread of their own;
 * nothing runs while no card is shown. Main thread only, except where noted.
 */
final class HaPopups implements HaPopupCommands.Popups {
    private static final String TAG = "TvHome.HaPopups";
    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 10_000;
    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;

    // Sizes in dp. Small corner cards that leave the picture of the TV alone.
    static final int MARGIN_DP = 24;
    static final int GAP_DP = 10;
    static final int NOTE_WIDTH_DP = 280;
    static final int NOTE_THUMB_DP = 56;
    static final int CAM_WIDTH_DP = 320;
    static final int CAM_IMAGE_HEIGHT_DP = CAM_WIDTH_DP * 9 / 16;
    static final int CAM_PAD_DP = 4;
    static final int CAM_CARD_HEIGHT_DP = CAM_IMAGE_HEIGHT_DP + 2 * CAM_PAD_DP;

    /** Distance of the notification from the bottom: above the camera card when it shows. */
    static int noteBottomDp(boolean cameraShown) {
        return cameraShown ? MARGIN_DP + CAM_CARD_HEIGHT_DP + GAP_DP : MARGIN_DP;
    }

    private final Context ctx;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final float dp;

    // Notification card
    private LinearLayout noteView;
    private ImageView noteImage;
    private int noteGeneration;
    private final Runnable hideNote = this::hideNotification;

    // Camera card
    private static final long MIN_FRAME_GAP_MS = 100L;  // at most about 10 live pictures a second
    private FrameLayout camView;
    private String camTitle = "";
    private ImageView camImage;
    private TextView camStatus;
    private HaCameraFeed camFeed;
    private volatile int camGeneration;
    private final Runnable hideCam = this::hideCamera;

    HaPopups(Context ctx, WindowManager wm) {
        this.ctx = ctx;
        this.wm = wm;
        this.dp = ctx.getResources().getDisplayMetrics().density;
    }

    /** True while a card is on screen (Back then closes them). */
    boolean anyShown() {
        return noteView != null || camView != null;
    }

    void hideAll() {
        hideNotification();
        hideCamera();
    }

    // ---- notification card ----

    @Override
    public void showNotification(HaPopupRequest.Notification n, String imageUrl) {
        hideNotification();
        int gen = ++noteGeneration;
        LinearLayout card = card(10, 12);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        int thumb = px(NOTE_THUMB_DP);
        if (imageUrl != null) {
            noteImage = new ImageView(ctx);
            noteImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
            noteImage.setVisibility(View.GONE);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(thumb * 16 / 9, thumb);
            ip.rightMargin = px(10);
            card.addView(noteImage, ip);
        }
        LinearLayout text = new LinearLayout(ctx);
        text.setOrientation(LinearLayout.VERTICAL);
        if (!n.title.isEmpty()) text.addView(label(n.title, 14, true, 0xFFFFFFFF, 1));
        if (!n.message.isEmpty()) text.addView(label(n.message, 12, false, 0xD9FFFFFF, 2));
        card.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (!attach(card, px(NOTE_WIDTH_DP), WindowManager.LayoutParams.WRAP_CONTENT,
                px(noteBottomDp(camView != null)))) {
            noteImage = null;
            return;
        }
        noteView = card;
        main.postDelayed(hideNote, n.seconds * 1000L);
        if (imageUrl != null) loadStill(imageUrl, gen, thumb * 16 / 9);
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

    // ---- camera card ----

    @Override
    public void showCamera(HaPopupRequest.Camera c, String liveUrl, String stillUrl) {
        hideCamera();
        int gen = ++camGeneration;
        int imageWidth = px(CAM_WIDTH_DP);
        FrameLayout card = new FrameLayout(ctx);
        int pad = px(CAM_PAD_DP);
        card.setPadding(pad, pad, pad, pad);
        card.setBackground(glass(10));
        ImageView image = new ImageView(ctx);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackgroundColor(0xFF000000);
        card.addView(image, new FrameLayout.LayoutParams(imageWidth, px(CAM_IMAGE_HEIGHT_DP)));
        // One small line over the bottom of the picture: "Front door · Live".
        TextView status = label(caption(c.title, "Connecting…"), 11, false, 0xFFFFFFFF, 1);
        status.setShadowLayer(4f, 0f, 1f, 0xFF000000);
        status.setPadding(px(8), px(2), px(8), px(4));
        status.setBackgroundColor(0x66000000);
        card.addView(status, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        if (!attach(card, imageWidth + 2 * pad, px(CAM_CARD_HEIGHT_DP), px(MARGIN_DP))) return;
        camView = card;
        camImage = image;
        camStatus = status;
        camTitle = c.title;
        moveNote();
        main.postDelayed(hideCam, c.seconds * 1000L);

        String token = HaLink.get().token();
        HaCameraFeed feed = new HaCameraFeed(liveUrl, stillUrl,
                url -> HaHttp.get(url, token, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS, null),
                new CameraSink(gen, imageWidth), Thread::sleep);
        camFeed = feed;
        Thread t = new Thread(feed, "HaCameraFeed");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public void hideCamera() {
        main.removeCallbacks(hideCam);
        camGeneration++;
        HaCameraFeed feed = camFeed;
        camFeed = null;
        if (feed != null) {
            // Closing a TLS socket may write, which Android forbids on the main thread.
            Thread t = new Thread(feed::stop, "HaCameraStop");
            t.setDaemon(true);
            t.start();
        }
        detach(camView);
        camView = null;
        camImage = null;
        camStatus = null;
        moveNote();
    }

    /** Keeps the notification just above the camera card, or in the corner when there is none. */
    private void moveNote() {
        if (noteView == null) return;
        try {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) noteView.getLayoutParams();
            lp.y = px(noteBottomDp(camView != null));
            wm.updateViewLayout(noteView, lp);
        } catch (RuntimeException ignored) { }
    }

    private static String caption(String title, String state) {
        return title.isEmpty() ? state : title + " · " + state;
    }

    /** Receives the feed's pictures on its thread, decodes them there and shows them on the main thread. */
    private final class CameraSink implements HaCameraFeed.Sink {
        private final int gen;
        private final int width;
        private long lastDecode;

        CameraSink(int gen, int width) {
            this.gen = gen;
            this.width = width;
        }

        @Override public boolean active() {
            return gen == camGeneration;
        }

        @Override public void frame(byte[] jpeg, boolean live) {
            long now = System.currentTimeMillis();
            if (live && now - lastDecode < MIN_FRAME_GAP_MS) return;
            lastDecode = now;
            Bitmap b;
            try {
                b = decode(jpeg, width);
            } catch (RuntimeException e) {
                b = null;
            }
            if (b == null) return;
            Bitmap shown = b;
            main.post(() -> {
                if (!active() || camImage == null) return;
                camImage.setImageBitmap(shown);
                camStatus.setText(caption(camTitle, live ? "Live" : "Snapshot"));
            });
        }

        @Override public void unavailable() {
            main.post(() -> {
                if (active() && camStatus != null) camStatus.setText(caption(camTitle, "Camera unavailable"));
            });
        }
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

    private int px(int dpValue) {
        return Math.round(dpValue * dp);
    }

    private GradientDrawable glass(int radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xB3101418);
        bg.setCornerRadius(px(radiusDp));
        bg.setStroke(Math.max(1, px(1)), 0x26FFFFFF);
        return bg;
    }

    private LinearLayout card(int vPadDp, int hPadDp) {
        LinearLayout c = new LinearLayout(ctx);
        c.setPadding(px(hPadDp), px(vPadDp), px(hPadDp), px(vPadDp));
        c.setBackground(glass(12));
        return c;
    }

    private TextView label(String text, int sp, boolean bold, int color, int maxLines) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setMaxLines(maxLines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** Adds a window in the bottom-right corner, {@code bottom} pixels up from the edge. */
    private boolean attach(View v, int width, int height, int bottom) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                width, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.END;
        lp.x = px(MARGIN_DP);
        lp.y = bottom;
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
