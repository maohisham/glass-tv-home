package com.gathin.tvhome;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class HaInputCommandsTest {
    private final List<String> calls = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();

    private final HaInputCommands commands = new HaInputCommands(new HaInputCommands.Target() {
        @Override public boolean setText(String text) { calls.add("setText:" + text); return true; }
        @Override public boolean enter() { calls.add("enter"); return true; }
        @Override public boolean back() { calls.add("back"); return true; }
        @Override public void moveBy(int dx, int dy) { calls.add("move:" + dx + "," + dy); }
        @Override public void tap() { calls.add("tap"); }
        @Override public void scroll(int dy) { calls.add("scroll:" + dy); }
        @Override public void showPointer(boolean show) { calls.add("show:" + show); }
        @Override public void dragStart() { calls.add("down"); }
        @Override public void dragBy(int dx, int dy) { calls.add("drag:" + dx + "," + dy); }
        @Override public void dragEnd() { calls.add("up"); }
        @Override public void longTap() { calls.add("long"); }
        @Override public void doubleTap() { calls.add("double"); }
    }, warnings::add);

    private void send(String name, String json) throws JSONException {
        JSONObject data = json == null ? null : new JSONObject(json);
        commands.handle(new HaMessages.Command(name, -1, "", data));
    }

    @Test public void typedTextReplacesTheField() throws Exception {
        send("kbd.set", "{\"text\":\"hello world\"}");
        assertEquals(java.util.Arrays.asList("setText:hello world"), calls);
    }

    @Test public void emptyTextClearsTheField() throws Exception {
        send("kbd.set", "{\"text\":\"\"}");
        assertEquals(java.util.Arrays.asList("setText:"), calls);
    }

    @Test public void textThatIsNotTextIsIgnored() throws Exception {
        send("kbd.set", "{\"text\":5}");
        send("kbd.set", "{}");
        assertTrue(calls.isEmpty());
        assertEquals(2, warnings.size());
    }

    @Test public void longTextIsCut() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < HaInputCommands.MAX_TEXT + 50; i++) sb.append('a');
        send("kbd.set", "{\"text\":\"" + sb + "\"}");
        assertEquals("setText:" + sb.substring(0, HaInputCommands.MAX_TEXT), calls.get(0));
    }

    @Test public void warningsNeverContainTypedText() throws Exception {
        send("kbd.set", "{\"text\":{\"secret\":\"hunter2\"}}");
        for (String w : warnings) assertFalse(w.contains("hunter2"));
    }

    @Test public void enterAndBack() throws Exception {
        send("kbd.enter", "{}");
        send("kbd.back", "{}");
        assertEquals(java.util.Arrays.asList("enter", "back"), calls);
    }

    @Test public void pointerMovesAreRoundedAndLimited() throws Exception {
        send("mouse.move", "{\"dx\":3.6,\"dy\":-2}");
        send("mouse.move", "{\"dx\":99999,\"dy\":-99999}");
        assertEquals(java.util.Arrays.asList("move:4,-2", "move:400,-400"), calls);
    }

    @Test public void badPointerMovesAreIgnored() throws Exception {
        send("mouse.move", "{\"dx\":\"a\",\"dy\":1}");
        send("mouse.move", "{\"dx\":1}");
        assertTrue(calls.isEmpty());
        assertEquals(2, warnings.size());
    }

    @Test public void clickScrollShowHide() throws Exception {
        send("mouse.click", "{}");
        send("mouse.scroll", "{\"dy\":120}");
        send("mouse.show", "{}");
        send("mouse.hide", "{}");
        assertEquals(java.util.Arrays.asList("tap", "scroll:120", "show:true", "show:false"), calls);
    }

    @Test public void unknownCommandIsIgnored() throws Exception {
        send("kbd.explode", "{}");
        assertTrue(calls.isEmpty());
    }

    @Test public void pointerStaysOnScreen() {
        assertArrayEquals(new int[] {0, 0}, PointerMath.move(5, 5, -50, -50, 1920, 1080));
        assertArrayEquals(new int[] {1919, 1079}, PointerMath.move(1900, 1000, 500, 500, 1920, 1080));
        assertArrayEquals(new int[] {110, 205}, PointerMath.move(100, 200, 10, 5, 1920, 1080));
    }

    @Test
    public void arrowTipIsOnTheTapPoint() {
        // The arrow's tip is its top-left corner (inset by half the outline), so the window goes there, not
        // centred on the point: a tap lands where the tip points.
        assertEquals(958, PointerMath.tipOrigin(960, 2));
        assertEquals(-2, PointerMath.tipOrigin(0, 2));
        assertEquals(960, PointerMath.tipOrigin(960, 0));
    }

    @Test
    public void swipeKeepsItsLengthNearTheScreenEdge() {
        // A swipe cut short at the screen edge is shorter than the touch slop and becomes a tap, so the
        // start moves back instead. Positive dy: the finger moves up (content scrolls down).
        assertArrayEquals(new int[] {500, 400}, PointerMath.swipe(500, 100, 1080));  // room: starts at the pointer
        assertArrayEquals(new int[] {100, 0}, PointerMath.swipe(30, 100, 1080));      // near the top: starts lower
        assertArrayEquals(new int[] {979, 1079}, PointerMath.swipe(1050, -100, 1080)); // near the bottom: starts higher
        assertArrayEquals(new int[] {1079, 0}, PointerMath.swipe(500, 5000, 1080));   // longer than the screen: capped
    }

    @Test public void dragCommandsReachTheTarget() throws Exception {
        send("mouse.down", null);
        send("mouse.drag", "{\"dx\":12.4,\"dy\":-3}");
        send("mouse.up", null);
        assertEquals(java.util.Arrays.asList("down", "drag:12,-3", "up"), calls);
    }

    @Test public void dragStepsAreClamped() throws Exception {
        send("mouse.drag", "{\"dx\":99999,\"dy\":-99999}");
        assertEquals(java.util.Arrays.asList("drag:400,-400"), calls);
    }

    @Test public void badDragDataIsIgnored() throws Exception {
        send("mouse.drag", "{\"dx\":\"a\",\"dy\":1}");
        send("mouse.drag", "{}");
        assertTrue(calls.isEmpty());
        assertEquals(2, warnings.size());
    }

    @Test public void longAndDoubleClick() throws Exception {
        send("mouse.longclick", null);
        send("mouse.doubleclick", null);
        assertEquals(java.util.Arrays.asList("long", "double"), calls);
    }
}
