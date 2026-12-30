package com.limelight.pocket;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The battery's time left, at the pace the session has used it. */
public class BatteryEstimateTest {
    private static final long MIN = 60000L;

    @Test
    public void noGuessUntilTheSessionHasUsedEnough() {
        assertEquals(-1, BatteryEstimate.minutesLeft(80, 79, 30 * MIN));
        assertEquals(-1, BatteryEstimate.minutesLeft(80, 75, 3 * MIN));
        assertEquals(-1, BatteryEstimate.minutesLeft(-1, 75, 30 * MIN));
        // Charged in between
        assertEquals(-1, BatteryEstimate.minutesLeft(70, 75, 30 * MIN));
    }

    @Test
    public void thePaceSoFarSaysHowLongIsLeft() {
        // 10 % in 20 min: 50 % lasts 100 min
        assertEquals(100, BatteryEstimate.minutesLeft(60, 50, 20 * MIN));
        // Short times stay as they are
        assertEquals(20, BatteryEstimate.minutesLeft(30, 10, 40 * MIN));
        // Long ones go to five minutes (151 -> 150)
        assertEquals(150, BatteryEstimate.minutesLeft(60, 53, 20 * MIN));
    }
}
