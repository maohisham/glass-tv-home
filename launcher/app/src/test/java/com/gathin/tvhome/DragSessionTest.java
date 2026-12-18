package com.gathin.tvhome;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class DragSessionTest {
    private final List<String> sent = new ArrayList<>();
    private boolean accept = true;
    private int finished;

    private final DragSession drag = new DragSession(new DragSession.Sink() {
        @Override public boolean segment(int fx, int fy, int tx, int ty, boolean more, long ms) {
            sent.add(fx + "," + fy + ">" + tx + "," + ty + (more ? "+" : "."));
            return accept;
        }
        @Override public void finished() { finished++; }
    });

    @Test public void downPressesAtThePointAndKeepsHolding() {
        assertTrue(drag.start(100, 200, 0));
        assertEquals("[100,200>100,200+]", sent.toString());
        assertTrue(drag.active());
    }

    @Test public void secondDownIsRefused() {
        drag.start(1, 1, 0);
        assertFalse(drag.start(5, 5, 10));
        assertEquals(1, sent.size());
    }

    @Test public void movesWaitForTheRunningStrokeThenMerge() {
        drag.start(10, 10, 0);
        drag.moveTo(20, 10, 5);   // stroke still running: nothing sent
        drag.moveTo(30, 12, 6);
        assertEquals(1, sent.size());
        drag.segmentDone(50);     // now one stroke to the latest position
        assertEquals("[10,10>10,10+, 10,10>30,12+]", sent.toString());
        drag.segmentDone(90);     // nothing new to send
        assertEquals(2, sent.size());
        drag.moveTo(40, 12, 100);
        assertEquals("10,10>30,12+", sent.get(1));
        assertEquals("30,12>40,12+", sent.get(2));
    }

    @Test public void upLetsGoAfterTheLastMove() {
        drag.start(10, 10, 0);
        drag.segmentDone(50);
        drag.moveTo(60, 10, 60);
        drag.end(70);             // a stroke is running: release waits for it
        assertEquals(2, sent.size());
        drag.segmentDone(100);
        assertEquals("10,10>60,10+", sent.get(1));
        assertEquals("60,10>60,10.", sent.get(2));
        drag.segmentDone(140);
        assertFalse(drag.active());
        assertEquals(1, finished);
    }

    @Test public void upWithNothingRunningReleasesAtOnce() {
        drag.start(5, 5, 0);
        drag.segmentDone(50);
        drag.moveTo(50, 50, 60);
        drag.segmentDone(100);
        drag.end(120);
        assertTrue(sent.get(sent.size() - 1).endsWith("."));
    }

    @Test public void pressWithoutMovingIsHeldLikeALongPress() {
        drag.start(5, 5, 0);
        drag.segmentDone(50);
        long hold = drag.releaseHoldMs(300);
        assertTrue("held " + hold, 300 + hold >= DragSession.LONG_PRESS_MS);
        assertEquals(DragSession.MIN_MS, drag.releaseHoldMs(5000));
    }

    @Test public void aMovedDragIsNotPaddedWithAHold() {
        drag.start(5, 5, 0);
        drag.segmentDone(50);
        drag.moveTo(80, 5, 60);
        assertEquals(DragSession.MIN_MS, drag.releaseHoldMs(100));
    }

    @Test public void aRefusedStrokeEndsTheDragAtOnce() {
        accept = false;
        assertFalse(drag.start(1, 1, 0));
        assertFalse(drag.active());
    }

    @Test public void aCancelledStrokeEndsTheDrag() {
        drag.start(1, 1, 0);
        drag.cancelled();
        assertFalse(drag.active());
        assertEquals(1, finished);
        assertTrue(drag.start(2, 2, 100)); // can start again
    }

    @Test public void silenceLetsGoByItself() {
        drag.start(1, 1, 0);
        drag.segmentDone(50);
        assertFalse(drag.expired(DragSession.IDLE_MS - 1));
        assertTrue(drag.expired(DragSession.IDLE_MS + 1));
        drag.moveTo(9, 9, 5000);
        assertFalse(drag.expired(5000 + DragSession.IDLE_MS - 1));
    }

    @Test public void eventsWithoutADragDoNothing() {
        drag.moveTo(1, 1, 0);
        drag.end(1);
        drag.segmentDone(2);
        drag.cancelled();
        assertTrue(sent.isEmpty());
        assertEquals(0, finished);
    }
}
