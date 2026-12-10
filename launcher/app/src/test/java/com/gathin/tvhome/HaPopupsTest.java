package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.*;

public class HaPopupsTest {
    @Test
    public void sampleSizeKeepsPicturesAtLeastTheCardWidth() {
        assertEquals(1, HaPopups.sampleSize(640, 960));
        assertEquals(1, HaPopups.sampleSize(1919, 960));
        assertEquals(2, HaPopups.sampleSize(1920, 960));
        assertEquals(4, HaPopups.sampleSize(1920, 400));
        assertEquals(8, HaPopups.sampleSize(3840, 480));
        assertEquals(1, HaPopups.sampleSize(3840, 0));
    }
}
