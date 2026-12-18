package com.gathin.tvhome;

import static org.junit.Assert.*;

import org.junit.Test;

public class LatencyStatsTest {
    @Test
    public void summaryShowsCountAverageAndMaxPerChannel() {
        LatencyStats s = new LatencyStats();
        s.record("queue", 1_000_000);   // 1.0 ms
        s.record("queue", 3_000_000);   // 3.0 ms
        s.record("handle", 500_000);
        assertEquals("queue n=2 avg=2.0ms max=3.0ms | handle n=1 avg=0.5ms max=0.5ms", s.summary());
    }

    @Test
    public void summaryStartsOverAfterItIsRead() {
        LatencyStats s = new LatencyStats();
        s.record("queue", 1_000_000);
        s.summary();
        assertNull(s.summary());
    }

    @Test
    public void nothingToReportBeforeAnyRecord() {
        assertNull(new LatencyStats().summary());
    }

    @Test
    public void dueOnceTheIntervalHasPassedSinceTheFirstMeasurementInTheWindow() {
        LatencyStats s = new LatencyStats();
        assertFalse(s.due(0, 5000));        // nothing recorded yet
        s.record("queue", 1);
        assertFalse(s.due(1000, 5000));     // the window starts at 1000
        assertFalse(s.due(5999, 5000));
        assertTrue(s.due(6000, 5000));
        s.summary();
        assertFalse(s.due(7000, 5000));     // nothing recorded since
        s.record("queue", 1);
        assertFalse(s.due(7001, 5000));
    }
}
