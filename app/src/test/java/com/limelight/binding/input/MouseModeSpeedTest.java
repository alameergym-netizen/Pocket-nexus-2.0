package com.limelight.binding.input;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Mouse mode: a resting stick never moves the cursor, and the speed grows smoothly with the push. */
public class MouseModeSpeedTest {

    @Test
    public void aStickAtRestDoesNotMove() {
        assertEquals(0f, ControllerHandler.mouseStickCurve(0f), 0f);
        assertEquals(0f, ControllerHandler.mouseStickCurve(ControllerHandler.MOUSE_STICK_DEADZONE), 0f);
    }

    @Test
    public void speedGrowsSmoothlyToFull() {
        float last = 0f;
        for (int i = 1; i <= 100; i++) {
            float share = ControllerHandler.mouseStickCurve(i / 100f);
            assertTrue("never slower when pushed further", share >= last);
            assertTrue("no jump between neighbouring pushes", share - last < 0.03f);
            last = share;
        }
        assertEquals(1f, ControllerHandler.mouseStickCurve(1f), 1e-6f);
        assertEquals(1f, ControllerHandler.mouseStickCurve(1.4f), 1e-6f);
    }

    @Test
    public void halfAPushIsGentle() {
        float half = ControllerHandler.mouseStickCurve(0.5f);
        assertTrue(half > 0.15f && half < 0.35f);
    }

    @Test
    public void theSpeedSettingScalesFullSpeed() {
        assertEquals(1200f, ControllerHandler.mouseFullSpeed(100, false, 1), 0.01f);
        assertEquals(720f, ControllerHandler.mouseFullSpeed(60, false, 1), 0.01f);
        assertEquals(2400f, ControllerHandler.mouseFullSpeed(200, false, 1), 0.01f);
    }

    @Test
    public void holdingXIsSlowAndNeverFasterThanNormal() {
        assertEquals(90f, ControllerHandler.mouseFullSpeed(60, true, 1), 0.01f);
        assertEquals(360f, ControllerHandler.mouseFullSpeed(60, true, 4), 0.01f);
        assertEquals(720f, ControllerHandler.mouseFullSpeed(60, true, 128), 0.01f);
    }
}
