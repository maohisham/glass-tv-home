package com.gathin.tvhome;

import org.json.JSONObject;

/**
 * Applies the {@code kbd.*} and {@code mouse.*} commands from Home Assistant: live typing into the focused
 * field and a pointer you move with swipes. All Android work is behind {@link Target}, so the parsing and
 * limits here are plain Java. Runs on the main thread. A command with bad data is ignored (logged without the
 * payload: typed text can be a password).
 */
final class HaInputCommands implements HaCommandRouter.Handler {
    /** The longest text one command may carry; longer text is cut. */
    static final int MAX_TEXT = 500;
    /** The biggest pointer step or scroll one command may make, in dp-free units (see {@link Target}). */
    static final int MAX_STEP = 400;

    interface Target {
        /** Replaces the whole text of the focused input field; false when none is focused or it refused. */
        boolean setText(String text);
        /** Presses the keyboard's action key (Enter, Search, Go) in the focused field. */
        boolean enter();
        /** The remote's Back button. */
        boolean back();
        /** Moves the pointer by this many pixels, keeping it on screen, and shows it. */
        void moveBy(int dx, int dy);
        /** Taps where the pointer is. */
        void tap();
        /** Swipes at the pointer so the content under it scrolls by about this many pixels (positive: down). */
        void scroll(int dy);
        void showPointer(boolean show);
        /** Presses and holds a finger at the pointer (the start of a drag). */
        void dragStart();
        /** Moves the pointer and, if a finger is down, drags it along. */
        void dragBy(int dx, int dy);
        /** Lifts the finger. Without any move since the press this is a long press. */
        void dragEnd();
        /** Presses at the pointer for about 0.7 s. */
        void longTap();
        /** Two quick taps at the pointer. */
        void doubleTap();
    }

    /** Receives a log line with no typed text in it. */
    interface Warn {
        void warn(String message);
    }

    private final Target target;
    private final Warn warn;

    HaInputCommands(Target target, Warn warn) {
        this.target = target;
        this.warn = warn;
    }

    @Override
    public void handle(HaMessages.Command c) {
        JSONObject d = c.data;
        switch (c.name) {
            case "kbd.set": {
                Object t = d.opt("text");
                if (!(t instanceof String)) {
                    warn.warn("kbd.set ignored: text must be text");
                    return;
                }
                target.setText(clip((String) t));
                break;
            }
            case "kbd.enter":
                target.enter();
                break;
            case "kbd.back":
                target.back();
                break;
            case "mouse.move": {
                Integer dx = step(d.opt("dx"));
                Integer dy = step(d.opt("dy"));
                if (dx == null || dy == null) {
                    warn.warn("mouse.move ignored: dx and dy must be numbers");
                    return;
                }
                target.moveBy(dx, dy);
                break;
            }
            case "mouse.click":
                target.tap();
                break;
            case "mouse.scroll": {
                Integer dy = step(d.opt("dy"));
                if (dy == null) {
                    warn.warn("mouse.scroll ignored: dy must be a number");
                    return;
                }
                target.scroll(dy);
                break;
            }
            case "mouse.down":
                target.dragStart();
                break;
            case "mouse.drag": {
                Integer dx = step(d.opt("dx"));
                Integer dy = step(d.opt("dy"));
                if (dx == null || dy == null) {
                    warn.warn("mouse.drag ignored: dx and dy must be numbers");
                    return;
                }
                target.dragBy(dx, dy);
                break;
            }
            case "mouse.up":
                target.dragEnd();
                break;
            case "mouse.longclick":
                target.longTap();
                break;
            case "mouse.doubleclick":
                target.doubleTap();
                break;
            case "mouse.show":
                target.showPointer(true);
                break;
            case "mouse.hide":
                target.showPointer(false);
                break;
            default:
                warn.warn("unknown input command");
        }
    }

    static String clip(String s) {
        return s.length() <= MAX_TEXT ? s : s.substring(0, MAX_TEXT);
    }

    /** A number rounded to a whole step within the limit, or null when it is not a finite number. */
    static Integer step(Object v) {
        if (!(v instanceof Number)) return null;
        double d = ((Number) v).doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d)) return null;
        return (int) Math.max(-MAX_STEP, Math.min(MAX_STEP, Math.round(d)));
    }
}
