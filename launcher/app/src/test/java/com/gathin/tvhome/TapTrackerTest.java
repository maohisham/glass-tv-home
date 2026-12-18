package com.gathin.tvhome;

import static org.junit.Assert.*;

import org.junit.Test;

public class TapTrackerTest {
    @Test public void firstTapIsNotADoubleTap() {
        assertFalse(new TapTracker().isDouble(100, 100, 0));
    }

    @Test public void quickTapNearbyIsDouble() {
        TapTracker t = new TapTracker();
        t.isDouble(100, 100, 0);
        assertTrue(t.isDouble(110, 105, 300));
    }

    @Test public void slowOrFarTapIsNot() {
        TapTracker t = new TapTracker();
        t.isDouble(100, 100, 0);
        assertFalse(t.isDouble(100, 100, TapTracker.WINDOW_MS + 50));
        t.isDouble(100, 100, 1000);
        assertFalse(t.isDouble(100 + TapTracker.RADIUS_PX + 5, 100, 1100));
    }

    @Test public void aDoubleTapDoesNotChainIntoATriple() {
        TapTracker t = new TapTracker();
        t.isDouble(1, 1, 0);
        assertTrue(t.isDouble(1, 1, 200));
        assertFalse(t.isDouble(1, 1, 400));
    }
}
