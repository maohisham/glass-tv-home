package com.gathin.tvhome;

import static org.junit.Assert.*;

import org.junit.Test;

public class ScrollAccumulatorTest {
    @Test
    public void tinyStepsAreHeldBackBecauseAShortSwipeIsATap() {
        // A swipe shorter than the touch slop is a tap to the app under it, which is what turned small
        // scrolls into accidental clicks.
        ScrollAccumulator a = new ScrollAccumulator(60, 400);
        assertEquals(0, a.add(2, 0));
        assertEquals(0, a.add(5, 30));
        assertEquals(0, a.add(10, 60));
    }

    @Test
    public void stepsAddUpToOneBigEnoughSwipe() {
        ScrollAccumulator a = new ScrollAccumulator(60, 400);
        assertEquals(0, a.add(30, 0));
        assertEquals(70, a.add(40, 30));
        assertEquals("starts again from nothing", 0, a.add(10, 60));
    }

    @Test
    public void aBigStepGoesStraightThroughAndKeepsItsSign() {
        ScrollAccumulator a = new ScrollAccumulator(60, 400);
        assertEquals(-120, a.add(-120, 0));
    }

    @Test
    public void oppositeStepsCancel() {
        ScrollAccumulator a = new ScrollAccumulator(60, 400);
        assertEquals(0, a.add(40, 0));
        assertEquals(0, a.add(-40, 30));
        assertEquals(0, a.add(40, 60));
    }

    @Test
    public void aLeftoverFromLongAgoIsForgotten() {
        ScrollAccumulator a = new ScrollAccumulator(60, 400);
        assertEquals(0, a.add(50, 0));
        assertEquals("the 50 is stale", 0, a.add(50, 1000));
    }

    @Test
    public void oneSwipeIsCapped() {
        ScrollAccumulator a = new ScrollAccumulator(60, 400);
        assertEquals(ScrollAccumulator.MAX, a.add(5000, 0));
        assertEquals(-ScrollAccumulator.MAX, a.add(-5000, 10));
    }
}
