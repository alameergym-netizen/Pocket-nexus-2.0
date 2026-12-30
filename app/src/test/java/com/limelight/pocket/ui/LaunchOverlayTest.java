package com.limelight.pocket.ui;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The connecting screen's line: it moves on with every step, but only the game finishes it. */
public class LaunchOverlayTest {

    @Test
    public void everyStepMovesTheLineOnButNeverToTheEnd() {
        // A stream reports a handful of steps; even many more never reach the end
        float at = 0.04f;
        for (int i = 0; i < 100; i++) {
            float next = LaunchOverlay.stepped(at);
            if (i < 10) {
                assertTrue("step " + i + " moves on", next > at);
            }
            assertTrue("step " + i + " stays short of the end: " + next, next < 0.93f);
            at = next;
        }
        assertTrue("the first step is a clear one", LaunchOverlay.stepped(0.04f) > 0.3f);
    }
}
