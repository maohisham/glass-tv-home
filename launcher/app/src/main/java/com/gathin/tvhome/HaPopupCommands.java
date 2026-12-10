package com.gathin.tvhome;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Applies the {@code notify.*} and {@code camera.*} commands from Home Assistant: checks the request and hands it to the pop-up
 * windows. Warnings never include the payload. Runs on the main thread; no Android classes, so it is tested
 * on the JVM with a fake {@link Popups}.
 */
final class HaPopupCommands implements HaCommandRouter.Handler {

    /** The windows that show the pop-ups ({@link HaPopups} on the TV). */
    interface Popups {
        /** {@code imageUrl} is on the Home Assistant host, or null for a text-only card. */
        void showNotification(HaPopupRequest.Notification n, String imageUrl);
        void hideNotification();
        /** Both URLs are on the Home Assistant host: the live MJPEG stream and the still picture. */
        void showCamera(HaPopupRequest.Camera c, String liveUrl, String stillUrl);
        void hideCamera();
    }

    private final Supplier<String> baseUrl;
    private final Popups popups;
    private final Consumer<String> warn;

    /**
     * @param baseUrl the checked Home Assistant address ({@link HaLink#baseUrl()}), or null when not set up
     */
    HaPopupCommands(Supplier<String> baseUrl, Popups popups, Consumer<String> warn) {
        this.baseUrl = baseUrl;
        this.popups = popups;
        this.warn = warn;
    }

    @Override
    public void handle(HaMessages.Command c) {
        switch (c.name) {
            case "notify.show": showNotification(c); break;
            case "notify.hide": popups.hideNotification(); break;
            case "camera.show": showCamera(c); break;
            case "camera.hide": popups.hideCamera(); break;
            default: warn.accept("unknown pop-up command");
        }
    }

    private void showNotification(HaMessages.Command c) {
        HaPopupRequest.Notification n = HaPopupRequest.Notification.from(c.data);
        if (n == null) {
            warn.accept("notify.show ignored: it needs a title, a message or an image");
            return;
        }
        if (n.imageRejected) {
            warn.accept("notify.show image ignored: it must be a path on Home Assistant, like /local/door.jpg");
        }
        String url = n.imagePath == null ? null : HaPopupRequest.urlFor(baseUrl.get(), n.imagePath);
        popups.showNotification(n, url);
    }

    private void showCamera(HaMessages.Command c) {
        HaPopupRequest.Camera cam = HaPopupRequest.Camera.from(c.data);
        if (cam == null) {
            warn.accept("camera.show ignored: it needs \"entity\" set to a camera, like camera.front_door");
            return;
        }
        String base = baseUrl.get();
        String still = HaPopupRequest.stillUrl(base, cam.entity);
        if (still == null) {
            warn.accept("camera.show ignored: the Home Assistant address is not set up");
            return;
        }
        popups.showCamera(cam, HaPopupRequest.streamUrl(base, cam.entity), still);
    }
}
