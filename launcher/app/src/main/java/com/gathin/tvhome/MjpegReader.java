package com.gathin.tvhome;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Reads the JPEG frames of an MJPEG ({@code multipart/x-mixed-replace}) stream, such as Home Assistant's
 * {@code /api/camera_proxy_stream/<camera>}. Uses a part's Content-Length when it has one, and otherwise
 * looks for the end of the JPEG. Bounded: a frame above {@code maxFrameBytes}, or a long run of bytes that
 * are not a part, ends the stream with an IOException instead of filling memory. Pure Java.
 */
final class MjpegReader {
    private static final int MAX_LINE = 1024;
    private static final int MAX_HEADERS = 32;
    private static final int MAX_SKIP = 64 * 1024;

    private final InputStream in;
    private final String boundary;
    private final int maxFrameBytes;

    /**
     * @param boundary the boundary from the Content-Type, or null to take any line starting with "--" as
     *                 the start of a part.
     */
    MjpegReader(InputStream in, String boundary, int maxFrameBytes) {
        this.in = in instanceof BufferedInputStream ? in : new BufferedInputStream(in);
        this.boundary = boundary == null || boundary.isEmpty() ? null : boundary;
        this.maxFrameBytes = maxFrameBytes;
    }

    /** True for a {@code multipart/x-mixed-replace} content type. */
    static boolean isMjpeg(String contentType) {
        return contentType != null
                && contentType.trim().toLowerCase(Locale.ROOT).startsWith("multipart/x-mixed-replace");
    }

    /** The {@code boundary} parameter of a multipart content type, without quotes; null when absent. */
    static String boundaryOf(String contentType) {
        if (!isMjpeg(contentType)) return null;
        for (String param : contentType.split(";")) {
            String p = param.trim();
            int eq = p.indexOf('=');
            if (eq <= 0 || !p.substring(0, eq).trim().equalsIgnoreCase("boundary")) continue;
            String v = p.substring(eq + 1).trim();
            if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) v = v.substring(1, v.length() - 1);
            return v.isEmpty() ? null : v;
        }
        return null;
    }

    /** The next frame's bytes; null when the stream ends cleanly (end of data or the closing delimiter). */
    byte[] next() throws IOException {
        int skipped = 0;
        while (true) {
            String line = readLine(true);
            if (line == null) return null;
            String t = line.trim();
            if (isClosing(t)) return null;
            if (isDelimiter(t)) break;
            skipped += line.length() + 1;
            if (skipped > MAX_SKIP) throw new IOException("no MJPEG part found");
        }
        int length = -1;
        for (int i = 0; ; i++) {
            if (i > MAX_HEADERS) throw new IOException("too many part headers");
            String h = readLine(false);
            if (h.isEmpty()) break;
            int colon = h.indexOf(':');
            if (colon > 0 && h.substring(0, colon).trim().equalsIgnoreCase("content-length")) {
                length = parseLength(h.substring(colon + 1).trim());
            }
        }
        return length >= 0 ? readExactly(length) : readJpeg();
    }

    private boolean isDelimiter(String t) {
        if (boundary == null) return t.startsWith("--") && !t.endsWith("--");
        // RFC 2046 says "--" + boundary; Home Assistant declares "--frameboundary" and writes it as is.
        return t.equals("--" + boundary) || t.equals(boundary);
    }

    private boolean isClosing(String t) {
        if (boundary == null) return t.length() > 4 && t.startsWith("--") && t.endsWith("--");
        return t.equals("--" + boundary + "--") || (boundary.startsWith("--") && t.equals(boundary + "--"));
    }

    private int parseLength(String v) throws IOException {
        if (!v.matches("\\d{1,10}")) throw new IOException("bad Content-Length");
        long n = Long.parseLong(v);
        if (n > maxFrameBytes) throw new IOException("frame too large");
        return (int) n;
    }

    private byte[] readExactly(int length) throws IOException {
        byte[] b = new byte[length];
        int off = 0;
        while (off < length) {
            int n = in.read(b, off, length - off);
            if (n < 0) throw new EOFException("stream ended inside a frame");
            off += n;
        }
        return b;
    }

    /** A JPEG without a declared length: from FF D8 up to and including FF D9. */
    private byte[] readJpeg() throws IOException {
        int a = in.read(), b = in.read();
        if (a < 0 || b < 0) throw new EOFException("stream ended inside a frame");
        if (a != 0xFF || b != 0xD8) throw new IOException("part is not a JPEG");
        ByteArrayOutputStream out = new ByteArrayOutputStream(64 * 1024);
        out.write(a);
        out.write(b);
        int prev = -1;
        while (true) {
            int c = in.read();
            if (c < 0) throw new EOFException("stream ended inside a frame");
            out.write(c);
            if (out.size() > maxFrameBytes) throw new IOException("frame too large");
            if (prev == 0xFF && c == 0xD9) return out.toByteArray();
            prev = c;
        }
    }

    /** One line without its ending; null at end of data only when {@code eofOk}, else EOFException. */
    private String readLine(boolean eofOk) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(64);
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > MAX_LINE) throw new IOException("line too long");
        }
        if (c < 0 && b.size() == 0) {
            if (eofOk) return null;
            throw new EOFException("stream ended inside part headers");
        }
        return new String(b.toByteArray(), StandardCharsets.ISO_8859_1);
    }
}
