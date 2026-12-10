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

    @Test
    public void popUpsStaySmallInTheCorner() {
        // A corner card, not a panel: about a sixth of a 960 dp wide TV screen.
        assertTrue(HaPopups.NOTE_WIDTH_DP <= 300);
        assertTrue(HaPopups.CAM_WIDTH_DP <= 340);
        assertEquals(HaPopups.CAM_WIDTH_DP * 9 / 16, HaPopups.CAM_IMAGE_HEIGHT_DP);
        assertTrue(HaPopups.MARGIN_DP <= 32);
    }

    @Test
    public void notificationSitsAboveTheCameraWhenBothShow() {
        assertEquals(HaPopups.MARGIN_DP, HaPopups.noteBottomDp(false));
        assertEquals(HaPopups.MARGIN_DP + HaPopups.CAM_CARD_HEIGHT_DP + HaPopups.GAP_DP,
                HaPopups.noteBottomDp(true));
    }
}
