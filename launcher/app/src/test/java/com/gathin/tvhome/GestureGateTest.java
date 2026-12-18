package com.gathin.tvhome;

import static org.junit.Assert.*;

import org.junit.Test;

public class GestureGateTest {
    @Test
    public void onlyOneGestureAtATime() {
        // Android 11's system process can crash if the service is cut off while a gesture is running, so we
        // never stack gestures: a tap or scroll that comes while one runs is dropped.
        GestureGate g = new GestureGate(1000);
        assertTrue(g.tryStart(0));
        assertFalse(g.tryStart(10));
        g.finished();
        assertTrue(g.tryStart(20));
    }

    @Test
    public void aLostCallbackDoesNotBlockForever() {
        GestureGate g = new GestureGate(1000);
        assertTrue(g.tryStart(0));
        assertFalse(g.tryStart(999));
        assertTrue(g.tryStart(1000));
    }

    @Test
    public void nothingStartsAfterTheServiceStops() {
        GestureGate g = new GestureGate(1000);
        g.stop();
        assertFalse(g.tryStart(0));
        g.finished();
        assertFalse(g.tryStart(5000));
    }
}
