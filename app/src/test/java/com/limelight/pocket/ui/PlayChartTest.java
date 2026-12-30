package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The chart's top: three even steps that hold the biggest day. */
public class PlayChartTest {

    @Test
    public void theTopIsThreeEvenStepsOverTheBiggestDay() {
        assertEquals(45 * 60, PlayChart.scaleTop(0));
        assertEquals(45 * 60, PlayChart.scaleTop(40 * 60));
        assertEquals(90 * 60, PlayChart.scaleTop(3600));
        assertEquals(6 * 3600, PlayChart.scaleTop(5 * 3600));
        assertEquals(27 * 3600, PlayChart.scaleTop(25 * 3600));
    }
}
