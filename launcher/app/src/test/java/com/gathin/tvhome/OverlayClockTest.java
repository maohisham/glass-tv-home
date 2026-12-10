package com.gathin.tvhome;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public class OverlayClockTest {
    private static final long HOUR = 60 * 60_000L;

    @Test
    public void onWithoutConfig() {
        assertTrue(OverlayClock.enabled(null));
        assertTrue(OverlayClock.enabled(new JSONObject()));
    }

    @Test
    public void onlyJsonFalseTurnsItOff() throws Exception {
        assertFalse(OverlayClock.enabled(new JSONObject().put("overlay_clock", false)));
        assertTrue(OverlayClock.enabled(new JSONObject().put("overlay_clock", true)));
        assertTrue(OverlayClock.enabled(new JSONObject().put("overlay_clock", "false")));
        assertTrue(OverlayClock.enabled(new JSONObject().put("overlay_clock", 0)));
    }

    @Test
    public void shownOverAppsWithTheScreenOn() {
        assertTrue(OverlayClock.visible(true, false, true, false));
    }

    @Test
    public void hiddenWhileHomeIsInFront() {
        assertFalse(OverlayClock.visible(true, true, true, false));
    }

    @Test
    public void hiddenWhenSwitchedOff() {
        assertFalse(OverlayClock.visible(false, false, true, false));
    }

    @Test
    public void hiddenWithTheScreenOffOrAScreensaver() {
        assertFalse(OverlayClock.visible(true, false, false, false));
        assertFalse(OverlayClock.visible(true, false, true, true));
    }

    @Test
    public void shiftStaysWithinThreeDpAndChangesEveryHour() {
        int[] prev = null;
        for (int h = 0; h < 8; h++) {
            int[] s = OverlayClock.shiftDp(h * HOUR + 1234);
            assertEquals(2, s.length);
            assertTrue(s[0] >= 0 && s[0] <= 3 && s[1] >= 0 && s[1] <= 3);
            if (prev != null) assertFalse("hour " + h, prev[0] == s[0] && prev[1] == s[1]);
            prev = s;
        }
    }

    @Test
    public void shiftIsSteadyWithinAnHour() {
        assertArrayEquals(OverlayClock.shiftDp(5 * HOUR), OverlayClock.shiftDp(5 * HOUR + HOUR - 1));
    }

    @Test
    public void shiftRepeatsEveryFourHours() {
        assertArrayEquals(OverlayClock.shiftDp(HOUR), OverlayClock.shiftDp(5 * HOUR));
    }

    @Test
    public void shiftHandlesClockBeforeEpoch() {
        int[] s = OverlayClock.shiftDp(-1);
        assertTrue(s[0] >= 0 && s[0] <= 3 && s[1] >= 0 && s[1] <= 3);
    }

    @Test
    public void twelveHourDigitsWithoutTheMarker() {
        assertEquals("h:mm", OverlayClock.FORMAT_12H);
    }

    @Test
    public void amPmIsItsOwnSmallerTextIn12HourModeOnly() {
        assertEquals("a", OverlayClock.AMPM_12H);
        assertEquals("", OverlayClock.AMPM_24H);
        assertEquals(17f, OverlayClock.TIME_SP, 0f);
        assertEquals(10f, OverlayClock.AMPM_SP, 0f);
        assertTrue(OverlayClock.AMPM_SP >= 0.55f * OverlayClock.TIME_SP);
        assertTrue(OverlayClock.AMPM_SP <= 0.6f * OverlayClock.TIME_SP);
    }

    @Test
    public void twentyFourHourHasNoMarker() {
        assertEquals("HH:mm", OverlayClock.FORMAT_24H);
    }

    @Test
    public void textIsBoldOutfit() {
        assertEquals("'wght' 700", OverlayClock.FONT_WEIGHT);
    }

    @Test
    public void sitsCloseToTheTopRightCornerInsideTheSafeArea() {
        assertEquals(16, OverlayClock.TOP_DP);
        assertEquals(24, OverlayClock.RIGHT_DP);
        // Even after the burn-in shift moves it in, it stays near the corner.
        assertTrue(OverlayClock.TOP_DP + 3 < 24);
        assertTrue(OverlayClock.RIGHT_DP + 3 < 40);
    }
}
