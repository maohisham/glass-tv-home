package com.gathin.tvhome;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PointerOverlayTest {
    /** Fake window manager: records every window added and removed. */
    static final class FakeWindows implements PointerOverlay.Windows<Integer> {
        final List<Integer> open = new ArrayList<>();
        int added;
        int moved;
        int lastX;
        int lastY;
        boolean failAdd;

        @Override public Integer add(int x, int y) {
            if (failAdd) return null;
            added++;
            open.add(added);
            lastX = x;
            lastY = y;
            return added;
        }
        @Override public void move(Integer w, int x, int y) {
            assertTrue("moved a window that is not open", open.contains(w));
            moved++;
            lastX = x;
            lastY = y;
        }
        @Override public void remove(Integer w) {
            assertTrue("removed a window twice", open.remove(w));
        }
    }

    @Test
    public void manyFastMovesKeepOneWindow() {
        // Home Assistant sends a move per touch event; Android attaches a new window only on the next frame,
        // so the overlay must not add another one while the first is still attaching.
        FakeWindows w = new FakeWindows();
        PointerOverlay<Integer> p = new PointerOverlay<>(w);
        for (int i = 0; i < 500; i++) p.showAt(i, i);
        assertEquals(1, w.added);
        assertEquals(1, w.open.size());
        assertEquals(499, w.lastX);
    }

    @Test
    public void hideRemovesTheOnlyWindowAndShowAddsItBack() {
        FakeWindows w = new FakeWindows();
        PointerOverlay<Integer> p = new PointerOverlay<>(w);
        p.showAt(10, 10);
        p.hide();
        p.hide();
        assertTrue(w.open.isEmpty());
        assertFalse(p.isShown());
        p.showAt(20, 20);
        assertEquals(1, w.open.size());
        assertEquals(2, w.added);
    }

    @Test
    public void aFailedAddIsTriedAgainNextTime() {
        FakeWindows w = new FakeWindows();
        PointerOverlay<Integer> p = new PointerOverlay<>(w);
        w.failAdd = true;
        p.showAt(1, 1);
        assertFalse(p.isShown());
        w.failAdd = false;
        p.showAt(2, 2);
        assertTrue(p.isShown());
        assertEquals(1, w.open.size());
    }
}
