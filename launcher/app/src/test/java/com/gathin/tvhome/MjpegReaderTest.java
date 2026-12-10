package com.gathin.tvhome;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class MjpegReaderTest {
    private static final int MAX = 64 * 1024;

    /** A tiny fake JPEG: SOI, some bytes, EOI. */
    private static byte[] jpeg(int fill, int size) {
        byte[] b = new byte[size];
        b[0] = (byte) 0xFF;
        b[1] = (byte) 0xD8;
        for (int i = 2; i < size - 2; i++) b[i] = (byte) fill;
        b[size - 2] = (byte) 0xFF;
        b[size - 1] = (byte) 0xD9;
        return b;
    }

    private static final class Stream {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Stream text(String s) {
            byte[] b = s.getBytes(StandardCharsets.US_ASCII);
            out.write(b, 0, b.length);
            return this;
        }

        Stream bytes(byte[] b) {
            out.write(b, 0, b.length);
            return this;
        }

        MjpegReader reader(String boundary) {
            return new MjpegReader(new ByteArrayInputStream(out.toByteArray()), boundary, MAX);
        }
    }

    @Test
    public void readsHomeAssistantStyleFrames() throws IOException {
        // Home Assistant declares boundary=--frameboundary and writes "--frameboundary" as the delimiter.
        byte[] a = jpeg(1, 100), b = jpeg(2, 200);
        MjpegReader r = new Stream()
                .text("--frameboundary\r\nContent-Type: image/jpeg\r\nContent-Length: 100\r\n\r\n").bytes(a).text("\r\n")
                .text("--frameboundary\r\nContent-Type: image/jpeg\r\nContent-Length: 200\r\n\r\n").bytes(b).text("\r\n")
                .reader("--frameboundary");
        assertArrayEquals(a, r.next());
        assertArrayEquals(b, r.next());
        assertNull(r.next());
    }

    @Test
    public void readsRfcStyleBoundary() throws IOException {
        byte[] a = jpeg(3, 50);
        MjpegReader r = new Stream()
                .text("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: 50\r\n\r\n").bytes(a).text("\r\n")
                .text("--frame--\r\n")
                .reader("frame");
        assertArrayEquals(a, r.next());
        assertNull(r.next());
    }

    @Test
    public void findsTheFrameEndWithoutContentLength() throws IOException {
        byte[] a = jpeg(4, 300), b = jpeg(5, 40);
        MjpegReader r = new Stream()
                .text("--frame\r\nContent-Type: image/jpeg\r\n\r\n").bytes(a).text("\r\n")
                .text("--frame\r\ncontent-type: image/jpeg\r\n\r\n").bytes(b).text("\r\n")
                .reader("frame");
        assertArrayEquals(a, r.next());
        assertArrayEquals(b, r.next());
        assertNull(r.next());
    }

    @Test
    public void bytesThatLookLikeADelimiterInsideAFrameAreKept() throws IOException {
        byte[] a = jpeg(6, 64);
        byte[] fake = "\r\n--frame\r\n".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(fake, 0, a, 10, fake.length);
        MjpegReader r = new Stream()
                .text("--frame\r\nContent-Length: 64\r\n\r\n").bytes(a).text("\r\n")
                .reader("frame");
        assertArrayEquals(a, r.next());
    }

    @Test
    public void skipsAPreambleAndBlankLines() throws IOException {
        byte[] a = jpeg(7, 30);
        MjpegReader r = new Stream()
                .text("\r\nsome preamble\r\n\r\n--frame\r\nContent-Length: 30\r\n\r\n").bytes(a)
                .reader("frame");
        assertArrayEquals(a, r.next());
        assertNull(r.next());
    }

    @Test
    public void unknownBoundaryAcceptsAnyDelimiterLine() throws IOException {
        byte[] a = jpeg(8, 30);
        MjpegReader r = new Stream().text("--whatever\r\nContent-Length: 30\r\n\r\n").bytes(a).reader(null);
        assertArrayEquals(a, r.next());
    }

    @Test
    public void emptyStreamEndsCleanly() throws IOException {
        assertNull(new Stream().reader("frame").next());
    }

    @Test(expected = IOException.class)
    public void truncatedFrameFails() throws IOException {
        new Stream().text("--frame\r\nContent-Length: 100\r\n\r\n").bytes(jpeg(1, 40)).reader("frame").next();
    }

    @Test(expected = IOException.class)
    public void truncatedFrameWithoutLengthFails() throws IOException {
        byte[] a = jpeg(1, 40);
        byte[] cut = new byte[30];
        System.arraycopy(a, 0, cut, 0, 30);
        new Stream().text("--frame\r\n\r\n").bytes(cut).reader("frame").next();
    }

    @Test(expected = IOException.class)
    public void tooLargeContentLengthFails() throws IOException {
        new Stream().text("--frame\r\nContent-Length: " + (MAX + 1) + "\r\n\r\n").reader("frame").next();
    }

    @Test(expected = IOException.class)
    public void badContentLengthFails() throws IOException {
        new Stream().text("--frame\r\nContent-Length: -5\r\n\r\n").reader("frame").next();
    }

    @Test(expected = IOException.class)
    public void tooLargeFrameWithoutLengthFails() throws IOException {
        new Stream().text("--frame\r\n\r\n").bytes(jpeg(1, MAX + 10)).reader("frame").next();
    }

    @Test(expected = IOException.class)
    public void partThatIsNotAJpegFails() throws IOException {
        new Stream().text("--frame\r\n\r\nhello world\r\n").reader("frame").next();
    }

    @Test(expected = IOException.class)
    public void endlessJunkWithoutADelimiterFails() throws IOException {
        Stream s = new Stream();
        for (int i = 0; i < 20_000; i++) s.text("junk line\r\n");
        s.reader("frame").next();
    }

    @Test
    public void boundaryFromContentType() {
        assertEquals("--frameboundary",
                MjpegReader.boundaryOf("multipart/x-mixed-replace;boundary=--frameboundary"));
        assertEquals("frame", MjpegReader.boundaryOf("multipart/x-mixed-replace; boundary=\"frame\""));
        assertEquals("abc", MjpegReader.boundaryOf("Multipart/X-Mixed-Replace; charset=x; BOUNDARY=abc"));
        assertNull(MjpegReader.boundaryOf("multipart/x-mixed-replace"));
        assertNull(MjpegReader.boundaryOf("image/jpeg"));
        assertNull(MjpegReader.boundaryOf(null));
    }

    @Test
    public void isMjpeg() {
        assertTrue(MjpegReader.isMjpeg("multipart/x-mixed-replace;boundary=--frameboundary"));
        assertTrue(MjpegReader.isMjpeg("multipart/x-mixed-replace"));
        assertFalse(MjpegReader.isMjpeg("image/jpeg"));
        assertFalse(MjpegReader.isMjpeg("text/html"));
        assertFalse(MjpegReader.isMjpeg(null));
    }
}
