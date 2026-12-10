package com.gathin.tvhome;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.Assert.*;

public class HaCameraFeedTest {
    private static final String LIVE = "http://ha.local:8123/api/camera_proxy_stream/camera.door";
    private static final String STILL = "http://ha.local:8123/api/camera_proxy/camera.door";

    private static byte[] jpeg(int fill) {
        byte[] b = {(byte) 0xFF, (byte) 0xD8, (byte) fill, (byte) fill, (byte) 0xFF, (byte) 0xD9};
        return b;
    }

    private static HaHttp.Response response(int status, String type, byte[] body, List<String> closed, String name) {
        return new HaHttp.Response(new HaHttp.Head(status, type, body.length, false),
                new ByteArrayInputStream(body), () -> closed.add(name));
    }

    private static byte[] mjpeg(byte[]... frames) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] f : frames) {
            byte[] h = ("--frameboundary\r\nContent-Type: image/jpeg\r\nContent-Length: " + f.length + "\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII);
            out.write(h, 0, h.length);
            out.write(f, 0, f.length);
            out.write('\r');
            out.write('\n');
        }
        return out.toByteArray();
    }

    /** Records what the card would show; stops the feed after {@code maxEvents}. */
    private static class Card implements HaCameraFeed.Sink {
        final List<String> events = new ArrayList<>();
        final int maxEvents;

        Card(int maxEvents) { this.maxEvents = maxEvents; }

        @Override public boolean active() { return events.size() < maxEvents; }
        @Override public void frame(byte[] jpeg, boolean live) { events.add((live ? "live:" : "still:") + jpeg[2]); }
        @Override public void unavailable() { events.add("unavailable"); }
    }

    /** Answers each open() from a queue; an IOException entry is thrown. */
    private static final class Server implements HaCameraFeed.Opener {
        final Deque<Object> answers = new ArrayDeque<>();
        final List<String> opened = new ArrayList<>();

        @Override public HaHttp.Response open(String url) throws IOException {
            opened.add(url.equals(LIVE) ? "live" : url.equals(STILL) ? "still" : url);
            Object a = answers.poll();
            if (a == null) throw new IOException("no more answers");
            if (a instanceof IOException) throw (IOException) a;
            return (HaHttp.Response) a;
        }
    }

    private final List<Long> sleeps = new ArrayList<>();
    private final List<String> closed = new ArrayList<>();

    private HaCameraFeed feed(Server s, Card c) {
        return new HaCameraFeed(LIVE, STILL, s, c, sleeps::add);
    }

    @Test
    public void showsLiveFrames() {
        Server s = new Server();
        s.answers.add(response(200, "multipart/x-mixed-replace;boundary=--frameboundary",
                mjpeg(jpeg(1), jpeg(2), jpeg(3)), closed, "live"));
        Card c = new Card(3);
        feed(s, c).run();
        assertEquals(List.of("live:1", "live:2", "live:3"), c.events);
        assertEquals(List.of("live"), s.opened);
        assertEquals(List.of("live"), closed);
    }

    @Test
    public void fallsBackToStillsWhenTheStreamIsRefused() {
        Server s = new Server();
        s.answers.add(response(500, "text/plain", new byte[0], closed, "live"));
        s.answers.add(response(200, "image/jpeg", jpeg(7), closed, "still1"));
        s.answers.add(response(200, "image/jpeg", jpeg(8), closed, "still2"));
        Card c = new Card(2);
        feed(s, c).run();
        assertEquals(List.of("still:7", "still:8"), c.events);
        assertEquals(List.of("live", "still", "still"), s.opened);
        assertTrue(closed.containsAll(List.of("live", "still1", "still2")));
        assertEquals(HaCameraFeed.STILL_EVERY_MS, (long) sleeps.get(0));
    }

    @Test
    public void fallsBackToStillsWhenTheAnswerIsNotMjpeg() {
        Server s = new Server();
        s.answers.add(response(200, "image/jpeg", jpeg(1), closed, "live"));
        s.answers.add(response(200, "image/jpeg", jpeg(9), closed, "still"));
        Card c = new Card(1);
        feed(s, c).run();
        assertEquals(List.of("still:9"), c.events);
    }

    @Test
    public void fallsBackToStillsWhenTheStreamBreaks() {
        Server s = new Server();
        s.answers.add(new IOException("connection refused"));
        s.answers.add(response(200, "image/jpeg", jpeg(4), closed, "still"));
        Card c = new Card(1);
        feed(s, c).run();
        assertEquals(List.of("still:4"), c.events);
    }

    @Test
    public void streamThatEndsAfterFramesContinuesWithStills() {
        Server s = new Server();
        s.answers.add(response(200, "multipart/x-mixed-replace; boundary=--frameboundary",
                mjpeg(jpeg(1)), closed, "live"));
        s.answers.add(response(200, "image/jpeg", jpeg(5), closed, "still"));
        Card c = new Card(2);
        feed(s, c).run();
        assertEquals(List.of("live:1", "still:5"), c.events);
    }

    @Test
    public void refusedTokenStopsWithoutRetrying() {
        for (int status : new int[]{401, 403, 404}) {
            Server s = new Server();
            s.answers.add(response(status, "text/plain", new byte[0], closed, "live"));
            s.answers.add(response(status, "text/plain", new byte[0], closed, "still"));
            Card c = new Card(10);
            feed(s, c).run();
            assertEquals("status " + status, List.of("unavailable"), c.events);
            assertEquals(List.of("live", "still"), s.opened);
        }
    }

    @Test
    public void failingStillsShowUnavailableOnceAndBackOff() {
        Server s = new Server();
        s.answers.add(new IOException("down"));
        s.answers.add(new IOException("down"));
        s.answers.add(new IOException("down"));
        s.answers.add(response(200, "image/jpeg", jpeg(6), closed, "still"));
        Card c = new Card(2);
        feed(s, c).run();
        assertEquals(List.of("unavailable", "still:6"), c.events);
        assertEquals(List.of(HaCameraFeed.stillDelayMs(1), HaCameraFeed.stillDelayMs(2)), sleeps);
    }

    @Test
    public void notAPictureCountsAsAFailure() {
        Server s = new Server();
        s.answers.add(new IOException("down"));
        s.answers.add(response(200, "text/html", "<html>".getBytes(StandardCharsets.US_ASCII), closed, "still"));
        Card c = new Card(1);
        feed(s, c).run();
        assertEquals(List.of("unavailable"), c.events);
    }

    @Test
    public void inactiveCardOpensNothing() {
        Server s = new Server();
        Card c = new Card(0);
        feed(s, c).run();
        assertTrue(s.opened.isEmpty());
    }

    @Test
    public void stopClosesTheOpenResponse() throws Exception {
        Server s = new Server();
        s.answers.add(response(200, "multipart/x-mixed-replace;boundary=--frameboundary",
                mjpeg(jpeg(1), jpeg(2)), closed, "live"));
        Card c = new Card(100) {
            @Override public void frame(byte[] jpeg, boolean live) {
                super.frame(jpeg, live);
                feedRef[0].stop();
            }
        };
        HaCameraFeed f = feed(s, c);
        feedRef[0] = f;
        f.run();
        assertEquals("live:1", c.events.get(0));
        assertTrue(closed.contains("live"));
        assertEquals(1, s.opened.size());
    }

    private final HaCameraFeed[] feedRef = new HaCameraFeed[1];

    @Test
    public void stillDelayGrowsAndStaysBounded() {
        assertEquals(HaCameraFeed.STILL_EVERY_MS, HaCameraFeed.stillDelayMs(0));
        assertTrue(HaCameraFeed.stillDelayMs(1) >= HaCameraFeed.STILL_EVERY_MS);
        assertTrue(HaCameraFeed.stillDelayMs(3) > HaCameraFeed.stillDelayMs(1));
        assertEquals(HaCameraFeed.STILL_MAX_MS, HaCameraFeed.stillDelayMs(50));
    }
}
