package com.gathin.tvhome;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Checks what Home Assistant asks the pop-ups to show and builds the URLs they fetch. Every URL is the
 * owner's Home Assistant address plus a path checked here, so the access token is only ever sent to that
 * host: an image "path" such as {@code //evil.example/x}, {@code /api/../x} or a full {@code https://} URL is
 * refused. Pure Java: no Android classes.
 */
final class HaPopupRequest {
    static final int MAX_PATH = 512;
    static final int MAX_TITLE = 80;
    static final int MAX_MESSAGE = 400;
    static final int NOTIFY_DEFAULT_SECONDS = 10, NOTIFY_MIN_SECONDS = 3, NOTIFY_MAX_SECONDS = 120;
    static final int CAMERA_DEFAULT_SECONDS = 30, CAMERA_MIN_SECONDS = 5, CAMERA_MAX_SECONDS = 300;

    private static final Pattern CAMERA_ENTITY = Pattern.compile("camera\\.[a-z0-9_]{1,200}");

    private HaPopupRequest() {}

    /** A {@code notify.show} request: at least a title, a message or an image. */
    static final class Notification {
        final String title;
        final String message;
        /** A checked path on the Home Assistant host, or null. */
        final String imagePath;
        final int seconds;
        /** An image was given but refused; the text is still shown. */
        final boolean imageRejected;

        private Notification(String title, String message, String imagePath, int seconds, boolean imageRejected) {
            this.title = title;
            this.message = message;
            this.imagePath = imagePath;
            this.seconds = seconds;
            this.imageRejected = imageRejected;
        }

        /** Null when there is nothing to show. */
        static Notification from(JSONObject data) {
            if (data == null) return null;
            String title = text(data.opt("title"), MAX_TITLE);
            String message = text(data.opt("message"), MAX_MESSAGE);
            Object img = data.opt("image");
            String path = imagePath(img);
            boolean rejected = img != null && img != JSONObject.NULL && path == null;
            if (title.isEmpty() && message.isEmpty() && path == null) return null;
            int secs = seconds(data.opt("seconds"), NOTIFY_DEFAULT_SECONDS, NOTIFY_MIN_SECONDS, NOTIFY_MAX_SECONDS);
            return new Notification(title, message, path, secs, rejected);
        }
    }

    /** A {@code camera.show} request. */
    static final class Camera {
        final String entity;
        final String title;
        final int seconds;

        private Camera(String entity, String title, int seconds) {
            this.entity = entity;
            this.title = title;
            this.seconds = seconds;
        }

        /** Null without a valid {@code camera.*} entity. */
        static Camera from(JSONObject data) {
            if (data == null) return null;
            String entity = cameraEntity(data.opt("entity"));
            if (entity == null) return null;
            return new Camera(entity, text(data.opt("title"), MAX_TITLE),
                    seconds(data.opt("seconds"), CAMERA_DEFAULT_SECONDS, CAMERA_MIN_SECONDS, CAMERA_MAX_SECONDS));
        }
    }

    /** {@code camera.<lowercase id>}, or null. */
    static String cameraEntity(Object v) {
        if (!(v instanceof String)) return null;
        String s = ((String) v).trim();
        return CAMERA_ENTITY.matcher(s).matches() ? s : null;
    }

    /**
     * A path on the Home Assistant host ({@code /local/door.jpg}, {@code /api/camera_proxy/camera.x?token=…}),
     * or null. Refused: anything not starting with exactly one slash, a scheme, backslashes, whitespace or
     * control characters, a fragment, bad or double percent-encoding, and {@code .} or {@code ..} segments
     * (also when percent-encoded).
     */
    static String imagePath(Object v) {
        if (!(v instanceof String)) return null;
        String s = (String) v;
        if (s.length() < 2 || s.length() > MAX_PATH) return null;
        if (s.charAt(0) != '/' || s.charAt(1) == '/') return null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c <= 0x20 || c == 0x7f || c == '\\' || c == '#' || c > 0x7e) return null;
        }
        int q = s.indexOf('?');
        String path = q < 0 ? s : s.substring(0, q);
        String decoded = percentDecode(path);
        if (decoded == null) return null;
        // One decoding only: what is still encoded after it ("%252e") is refused rather than guessed at.
        if (decoded.indexOf('%') >= 0 || decoded.indexOf('\\') >= 0) return null;
        if (decoded.startsWith("//") || decoded.contains("//")) return null;
        for (String seg : decoded.split("/", -1)) {
            if (seg.equals(".") || seg.equals("..")) return null;
        }
        for (int i = 0; i < decoded.length(); i++) {
            if (decoded.charAt(i) < 0x20 || decoded.charAt(i) == 0x7f) return null;
        }
        return s;
    }

    /** {@code base + path} when the base is a plain {@code http(s)://host[:port]} and the path passes. */
    static String urlFor(String base, String path) {
        if (base == null || imagePath(path) == null) return null;
        URI b;
        try {
            b = new URI(base);
        } catch (URISyntaxException e) {
            return null;
        }
        String scheme = b.getScheme() == null ? "" : b.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) return null;
        if (b.getHost() == null || b.getRawUserInfo() != null || b.getRawQuery() != null
                || b.getRawFragment() != null) return null;
        if (b.getRawPath() != null && !b.getRawPath().isEmpty()) return null;
        String url = base + path;
        try {
            URI u = new URI(url);
            // Belt and braces: the joined URL must still name the same host and port.
            if (!b.getHost().equalsIgnoreCase(u.getHost()) || b.getPort() != u.getPort()
                    || !scheme.equalsIgnoreCase(u.getScheme()) || u.getRawUserInfo() != null) return null;
        } catch (URISyntaxException e) {
            return null;
        }
        return url;
    }

    /** HA's live MJPEG stream for a camera. */
    static String streamUrl(String base, String entity) {
        String e = cameraEntity(entity);
        return e == null ? null : urlFor(base, "/api/camera_proxy_stream/" + e);
    }

    /** HA's current still picture of a camera. */
    static String stillUrl(String base, String entity) {
        String e = cameraEntity(entity);
        return e == null ? null : urlFor(base, "/api/camera_proxy/" + e);
    }

    /** Text for the screen: trimmed, tabs to spaces, other control characters but new lines removed, cut. */
    static String text(Object v, int max) {
        if (!(v instanceof String)) return "";
        String s = (String) v;
        StringBuilder b = new StringBuilder(Math.min(s.length(), max + 16));
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\t') b.append(' ');
            else if (c == '\n' || !(Character.isISOControl(c))) b.append(c);
        }
        String t = b.toString().trim();
        if (t.length() > max) t = t.substring(0, max).trim();
        return t;
    }

    /** A whole number of seconds clamped to [min, max]; {@code def} when absent, fractional, negative or text. */
    static int seconds(Object v, int def, int min, int max) {
        if (!(v instanceof Number)) return def;
        double d = ((Number) v).doubleValue();
        if (d < 0 || d != Math.rint(d)) return def;
        if (d < min) return min;
        if (d > max) return max;
        return (int) d;
    }

    /** Decodes %XX escapes; null when an escape is broken. */
    private static String percentDecode(String s) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%') {
                if (i + 2 >= s.length()) return null;
                int hi = Character.digit(s.charAt(i + 1), 16), lo = Character.digit(s.charAt(i + 2), 16);
                if (hi < 0 || lo < 0) return null;
                out.write(hi * 16 + lo);
                i += 2;
            } else {
                out.write(c);
            }
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
