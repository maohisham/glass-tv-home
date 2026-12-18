package com.gathin.tvhome;

import static org.junit.Assert.*;

import org.junit.Test;

public class PointerSmootherTest {
    @Test
    public void startsWhereItIsPlacedAndNeedsNoFrames() {
        PointerSmoother s = new PointerSmoother(30);
        s.jumpTo(100, 200);
        assertEquals(100, s.x());
        assertEquals(200, s.y());
        assertFalse(s.step(16));
    }

    @Test
    public void glidesTowardsTheTargetWithoutOvershooting() {
        PointerSmoother s = new PointerSmoother(30);
        s.jumpTo(0, 0);
        s.setTarget(100, 0);
        int last = 0;
        for (int i = 0; i < 20; i++) {
            s.step(16);
            assertTrue("never past the target", s.x() <= 100);
            assertTrue("always forward", s.x() >= last);
            last = s.x();
        }
        assertTrue("close after ~320 ms", s.x() >= 99);
    }

    @Test
    public void aFrameMovesPartOfTheWayNotAllOfIt() {
        PointerSmoother s = new PointerSmoother(30);
        s.jumpTo(0, 0);
        s.setTarget(100, 0);
        assertTrue(s.step(16));
        assertTrue(s.x() > 20 && s.x() < 80);
    }

    @Test
    public void snapsWhenVeryCloseAndThenStops() {
        PointerSmoother s = new PointerSmoother(30);
        s.jumpTo(0, 0);
        s.setTarget(1, 1);
        boolean moving = true;
        for (int i = 0; i < 60 && moving; i++) moving = s.step(16);
        assertFalse(moving);
        assertEquals(1, s.x());
        assertEquals(1, s.y());
    }

    @Test
    public void aLongPauseBetweenFramesLandsOnTheTarget() {
        PointerSmoother s = new PointerSmoother(30);
        s.jumpTo(0, 0);
        s.setTarget(500, 300);
        s.step(2000);
        assertEquals(500, s.x());
        assertEquals(300, s.y());
    }

    @Test
    public void aNewTargetWhileMovingKeepsTheCurrentPosition() {
        PointerSmoother s = new PointerSmoother(30);
        s.jumpTo(0, 0);
        s.setTarget(100, 0);
        s.step(16);
        int mid = s.x();
        s.setTarget(0, 0);
        assertEquals(mid, s.x());
    }
}
