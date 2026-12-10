package com.gathin.tvhome;

import java.io.IOException;
import java.util.Locale;

/**
 * Feeds the camera card. First the live MJPEG stream from Home Assistant; if HA refuses it, the answer is not
 * MJPEG, or the stream breaks, it falls back to HA's still picture of the camera, fetched again every couple of
 * seconds. Everything comes from the owner's Home Assistant, so the live picture needs no other app on the TV.
 * Runs on a thread of its own until the card is gone or {@link #stop} is called; pure Java, so it is tested
 * with a fake server.
 */
final class HaCameraFeed implements Runnable {
    static final long STILL_EVERY_MS = 2_000L;
    static final long STILL_MAX_MS = 15_000L;
    static final int MAX_FRAME_BYTES = 4 * 1024 * 1024;

    interface Opener {
        HaHttp.Response open(String url) throws IOException;
    }

    /** The card. {@code frame} is called on the feed's thread; the card decodes it there and posts it. */
    interface Sink {
        boolean active();
        void frame(byte[] jpeg, boolean live);
        void unavailable();
    }

    interface Sleeper {
        void sleep(long ms) throws InterruptedException;
    }

    private final String liveUrl, stillUrl;
    private final Opener opener;
    private final Sink sink;
    private final Sleeper sleeper;
    private volatile boolean stopped;
    private volatile HaHttp.Response current;

    HaCameraFeed(String liveUrl, String stillUrl, Opener opener, Sink sink, Sleeper sleeper) {
        this.liveUrl = liveUrl;
        this.stillUrl = stillUrl;
        this.opener = opener;
        this.sink = sink;
        this.sleeper = sleeper;
    }

    /** Ends the feed from any thread; an open stream is closed at once. */
    void stop() {
        stopped = true;
        HaHttp.Response r = current;
        if (r != null) r.close();
    }

    /** Wait before the next still: every 2 s while it works, longer after failures, at most 15 s. */
    static long stillDelayMs(int failures) {
        if (failures <= 0) return STILL_EVERY_MS;
        int f = Math.min(failures, 10);
        return Math.min(STILL_EVERY_MS << f, STILL_MAX_MS);
    }

    private boolean running() {
        return !stopped && sink.active();
    }

    @Override
    public void run() {
        if (!running()) return;
        live();
        stills();
    }

    /** Shows live frames until the stream ends, fails or the card goes; any of those leaves for stills. */
    private void live() {
        if (liveUrl == null) return;
        HaHttp.Response r = null;
        try {
            r = opener.open(liveUrl);
            current = r;
            if (stopped) return;
            if (r.head.status != 200 || !MjpegReader.isMjpeg(r.head.contentType)) return;
            MjpegReader reader = new MjpegReader(r.body, MjpegReader.boundaryOf(r.head.contentType), MAX_FRAME_BYTES);
            while (running()) {
                byte[] f = reader.next();
                if (f == null || stopped) return;
                sink.frame(f, true);
            }
        } catch (IOException | RuntimeException e) {
            // Falls back to stills.
        } finally {
            current = null;
            if (r != null) r.close();
        }
    }

    private void stills() {
        int failures = 0;
        while (running()) {
            int status = -1;
            byte[] picture = null;
            HaHttp.Response r = null;
            try {
                r = opener.open(stillUrl);
                current = r;
                status = r.head.status;
                if (status == 200 && isImage(r.head.contentType)) {
                    picture = HaHttp.readAll(r.body, MAX_FRAME_BYTES);
                }
            } catch (IOException | RuntimeException e) {
                picture = null;
            } finally {
                current = null;
                if (r != null) r.close();
            }
            if (stopped) return;
            if (status == 401 || status == 403 || status == 404) {
                // A refused token or an unknown camera will not fix itself: say so once and stop asking.
                sink.unavailable();
                return;
            }
            if (picture != null && picture.length > 0) {
                failures = 0;
                sink.frame(picture, false);
            } else {
                failures++;
                if (failures == 1) sink.unavailable();
            }
            if (!running()) return;
            try {
                sleeper.sleep(stillDelayMs(failures));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static boolean isImage(String contentType) {
        return contentType != null && contentType.trim().toLowerCase(Locale.ROOT).startsWith("image/");
    }
}
