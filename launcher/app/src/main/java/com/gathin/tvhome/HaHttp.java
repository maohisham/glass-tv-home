package com.gathin.tvhome;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * A minimal HTTP GET for the pop-ups' pictures from Home Assistant, over a plain socket like
 * {@link WebSocketClient}: the app's cleartext rules stay as they are (a LAN Home Assistant on {@code http://}
 * still works, as for the link), and redirects are never followed, so the token cannot be carried to another
 * host. Blocking: call it off the main thread. Only {@link #get} touches the network; the rest is pure Java.
 */
final class HaHttp {
    private static final int MAX_LINE = 8192;
    private static final int MAX_HEADERS = 64;

    private HaHttp() {}

    /** Status line and the headers the pop-ups use. */
    static final class Head {
        final int status;
        final String contentType;   // null when absent
        final long contentLength;   // -1 when absent
        final boolean chunked;

        Head(int status, String contentType, long contentLength, boolean chunked) {
            this.status = status;
            this.contentType = contentType;
            this.contentLength = contentLength;
            this.chunked = chunked;
        }
    }

    /** An open response; closing it closes the socket (and so stops a stream at once, from any thread). */
    static final class Response implements Closeable {
        final Head head;
        final InputStream body;
        private final Closeable connection;

        Response(Head head, InputStream body, Closeable connection) {
            this.head = head;
            this.body = body;
            this.connection = connection;
        }

        @Override public void close() {
            try { connection.close(); } catch (IOException ignored) { }
        }
    }

    /** Lets another thread close the socket while {@link #get} is still connecting. */
    interface SocketSink {
        void opened(Socket s);
    }

    /**
     * Opens {@code url} with the Home Assistant token. The caller has built {@code url} with
     * {@link HaPopupRequest}, so it is on the Home Assistant host.
     */
    static Response get(String url, String token, int connectTimeoutMs, int readTimeoutMs, SocketSink sink)
            throws IOException {
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            throw new IOException("bad address");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        boolean tls = scheme.equals("https");
        if (!tls && !scheme.equals("http")) throw new IOException("bad address");
        String host = uri.getHost();
        if (host == null) throw new IOException("bad address");
        int port = uri.getPort() > 0 ? uri.getPort() : (tls ? 443 : 80);
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();

        Socket plain = new Socket();
        if (sink != null) sink.opened(plain);
        Socket s = plain;
        try {
            plain.connect(new InetSocketAddress(host, port), connectTimeoutMs);
            plain.setSoTimeout(readTimeoutMs);
            if (tls) {
                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(plain, host, port, true);
                s = ssl;
                if (sink != null) sink.opened(ssl);
                ssl.startHandshake();
                SSLSession session = ssl.getSession();
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, session)) {
                    throw new IOException("certificate does not match " + host);
                }
            }
            String hostHeader = uri.getPort() > 0 ? host + ":" + uri.getPort() : host;
            OutputStream out = s.getOutputStream();
            out.write(request(hostHeader, path, token).getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            InputStream in = new BufferedInputStream(s.getInputStream());
            Head head = readHead(in);
            return new Response(head, body(head, in), s);
        } catch (IOException | RuntimeException e) {
            try { s.close(); } catch (IOException ignored) { }
            throw e;
        }
    }

    /** The request text. The token goes only in the Authorization header. */
    static String request(String hostHeader, String pathAndQuery, String token) {
        if (has(hostHeader, "\r\n ") || has(pathAndQuery, "\r\n ") || has(token, "\r\n")) {
            throw new IllegalArgumentException("line break in request");
        }
        return "GET " + pathAndQuery + " HTTP/1.1\r\n"
                + "Host: " + hostHeader + "\r\n"
                + "Authorization: Bearer " + token + "\r\n"
                + "Accept: image/jpeg, multipart/x-mixed-replace, */*\r\n"
                + "User-Agent: GlassTV\r\n"
                + "Connection: close\r\n\r\n";
    }

    private static boolean has(String s, String chars) {
        if (s == null) return false;
        for (int i = 0; i < chars.length(); i++) if (s.indexOf(chars.charAt(i)) >= 0) return true;
        return false;
    }

    static Head readHead(InputStream in) throws IOException {
        String status = readLine(in);
        if (status == null || !status.matches("HTTP/1\\.[01] \\d{3}( .*)?")) throw new IOException("not HTTP");
        int code = Integer.parseInt(status.substring(9, 12));
        String type = null;
        long length = -1;
        boolean chunked = false;
        for (int i = 0; ; i++) {
            if (i > MAX_HEADERS) throw new IOException("too many headers");
            String line = readLine(in);
            if (line == null) throw new EOFException("response ended in its headers");
            if (line.isEmpty()) break;
            int colon = line.indexOf(':');
            if (colon <= 0) continue;
            String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            switch (name) {
                case "content-type": type = value; break;
                case "content-length":
                    if (!value.matches("\\d{1,15}")) throw new IOException("bad Content-Length");
                    length = Long.parseLong(value);
                    break;
                case "transfer-encoding":
                    chunked = value.toLowerCase(Locale.ROOT).contains("chunked");
                    break;
                default: break;
            }
        }
        return new Head(code, type, chunked ? -1 : length, chunked);
    }

    /** The body as declared: chunked, a fixed length, or everything until the server closes. */
    static InputStream body(Head h, InputStream in) {
        if (h.chunked) return new ChunkedInputStream(in);
        if (h.contentLength >= 0) return new LimitedInputStream(in, h.contentLength);
        return in;
    }

    /** All of {@code in}, failing above {@code max} bytes. */
    static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(16 * 1024);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            out.write(buf, 0, n);
            if (out.size() > max) throw new IOException("response too large");
        }
        return out.toByteArray();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(64);
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > MAX_LINE) throw new IOException("line too long");
        }
        if (c < 0 && b.size() == 0) return null;
        return new String(b.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    private static final class LimitedInputStream extends FilterInputStream {
        private long left;

        LimitedInputStream(InputStream in, long length) {
            super(in);
            left = length;
        }

        @Override public int read() throws IOException {
            if (left <= 0) return -1;
            int c = in.read();
            if (c < 0) throw new EOFException("response ended early");
            left--;
            return c;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (left <= 0) return -1;
            int n = in.read(b, off, (int) Math.min(len, left));
            if (n < 0) throw new EOFException("response ended early");
            left -= n;
            return n;
        }
    }

    /** Decodes {@code Transfer-Encoding: chunked}. */
    private static final class ChunkedInputStream extends FilterInputStream {
        private long left;
        private boolean done;

        ChunkedInputStream(InputStream in) {
            super(in);
        }

        private boolean nextChunk() throws IOException {
            if (done) return false;
            if (left > 0) return true;
            String line = readLine(in);
            if (line == null) throw new EOFException("chunked body ended early");
            int semi = line.indexOf(';');
            String size = (semi >= 0 ? line.substring(0, semi) : line).trim();
            if (!size.matches("[0-9a-fA-F]{1,8}")) throw new IOException("bad chunk size");
            left = Long.parseLong(size, 16);
            if (left == 0) {
                done = true;
                return false;
            }
            return true;
        }

        private void endChunk() throws IOException {
            if (left == 0) {
                String crlf = readLine(in);
                if (crlf == null || !crlf.isEmpty()) throw new IOException("bad chunk end");
            }
        }

        @Override public int read() throws IOException {
            if (!nextChunk()) return -1;
            int c = in.read();
            if (c < 0) throw new EOFException("chunked body ended early");
            left--;
            endChunk();
            return c;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            if (!nextChunk()) return -1;
            int n = in.read(b, off, (int) Math.min(len, left));
            if (n < 0) throw new EOFException("chunked body ended early");
            left -= n;
            endChunk();
            return n;
        }
    }
}
