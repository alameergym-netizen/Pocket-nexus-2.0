package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The numbers beside the graphs: the low of the minute, the worst time, and when FPS is low. */
public class PerfGraphViewTest {
    @Test
    public void theLowLeavesOutSecondsWithNoFrames() {
        float[] fps = {0, 0, 0, 120, 118, 0, 97, 119, 120};
        assertEquals(97f, PerfGraphView.extremeOf(fps, 6, true), 0.001f);
        assertEquals(-1f, PerfGraphView.extremeOf(fps, 4, true), 0.001f);
    }

    @Test
    public void theMaxIsTheWorstTime() {
        float[] ping = {3, 4, 22, 5, 3};
        assertEquals(22f, PerfGraphView.extremeOf(ping, 5, false), 0.001f);
    }

    @Test
    public void timesKeepATenthUnderTen() {
        assertEquals("3.1", PerfGraphView.format(PerfGraphView.DECODE, 3.14f));
        assertEquals("12", PerfGraphView.format(PerfGraphView.PING, 12.4f));
        assertEquals("118", PerfGraphView.format(PerfGraphView.FPS, 117.6f));
    }

    @Test
    public void fpsIsLowWellUnderTheTarget() {
        assertTrue(PerfGraphView.fpsLow(17, 120));
        assertFalse(PerfGraphView.fpsLow(110, 120));
        assertFalse(PerfGraphView.fpsLow(17, 0));
        assertFalse(PerfGraphView.fpsLow(0, 120));
    }
}
