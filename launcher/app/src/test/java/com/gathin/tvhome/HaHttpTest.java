package com.gathin.tvhome;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class HaHttpTest {

    private static InputStream in(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.ISO_8859_1));
    }

    @Test
    public void requestCarriesTheTokenAndAsksForNoKeepAlive() {
        String r = HaHttp.request("homeassistant.local:8123", "/api/camera_proxy/camera.x", "tok");
        assertTrue(r.startsWith("GET /api/camera_proxy/camera.x HTTP/1.1\r\n"));
        assertTrue(r.contains("\r\nHost: homeassistant.local:8123\r\n"));
        assertTrue(r.contains("\r\nAuthorization: Bearer tok\r\n"));
        assertTrue(r.contains("\r\nConnection: close\r\n"));
        assertTrue(r.endsWith("\r\n\r\n"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void requestRefusesLineBreaksInTheToken() {
        HaHttp.request("h", "/a", "tok\r\nX-Evil: 1");
    }

    @Test
    public void readsTheResponseHead() throws IOException {
        HaHttp.Head h = HaHttp.readHead(in("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\n"
                + "content-length: 12\r\n\r\nbody"));
        assertEquals(200, h.status);
        assertEquals("image/jpeg", h.contentType);
        assertEquals(12, h.contentLength);
        assertFalse(h.chunked);
    }

    @Test
    public void readsChunkedAndStatusCodes() throws IOException {
        HaHttp.Head h = HaHttp.readHead(in("HTTP/1.0 401 Unauthorized\r\nTransfer-Encoding: chunked\r\n\r\n"));
        assertEquals(401, h.status);
        assertTrue(h.chunked);
        assertEquals(-1, h.contentLength);
        assertNull(h.contentType);
    }

    @Test(expected = IOException.class)
    public void garbageStatusLineFails() throws IOException {
        HaHttp.readHead(in("SSH-2.0-OpenSSH\r\n\r\n"));
    }

    @Test(expected = IOException.class)
    public void endOfDataInTheHeadFails() throws IOException {
        HaHttp.readHead(in("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\n"));
    }

    @Test
    public void bodyHonoursContentLength() throws IOException {
        InputStream raw = in("HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nhelloEXTRA");
        HaHttp.Head h = HaHttp.readHead(raw);
        byte[] b = HaHttp.readAll(HaHttp.body(h, raw), 100);
        assertEquals("hello", new String(b, StandardCharsets.US_ASCII));
    }

    @Test
    public void bodyDecodesChunks() throws IOException {
        InputStream raw = in("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n"
                + "5\r\nhello\r\n7;ext=1\r\n, world\r\n0\r\n\r\n");
        HaHttp.Head h = HaHttp.readHead(raw);
        byte[] b = HaHttp.readAll(HaHttp.body(h, raw), 100);
        assertEquals("hello, world", new String(b, StandardCharsets.US_ASCII));
    }

    @Test
    public void bodyWithoutLengthRunsToTheEnd() throws IOException {
        InputStream raw = in("HTTP/1.0 200 OK\r\n\r\nall of it");
        HaHttp.Head h = HaHttp.readHead(raw);
        assertEquals("all of it", new String(HaHttp.readAll(HaHttp.body(h, raw), 100), StandardCharsets.US_ASCII));
    }

    @Test(expected = IOException.class)
    public void badChunkSizeFails() throws IOException {
        InputStream raw = in("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\nzz\r\nhello\r\n");
        HaHttp.readAll(HaHttp.body(HaHttp.readHead(raw), raw), 100);
    }

    @Test(expected = IOException.class)
    public void readAllStopsAtTheLimit() throws IOException {
        HaHttp.readAll(in("0123456789"), 5);
    }
}
