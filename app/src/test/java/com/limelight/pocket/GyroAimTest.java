package com.limelight.pocket;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import android.view.Surface;

import org.junit.Test;

/** Gyro aim: the turn read round the screen as it is held, a still hand, the stick's push. */
public class GyroAimTest {
    @Test
    public void turnsAreReadRoundTheScreenAsItIsHeld() {
        assertArrayEquals(new float[]{1, 2, 3}, GyroAim.screenRates(1, 2, 3, Surface.ROTATION_0), 0f);
        assertArrayEquals(new float[]{2, -1, 3}, GyroAim.screenRates(1, 2, 3, Surface.ROTATION_90), 0f);
        assertArrayEquals(new float[]{-1, -2, 3}, GyroAim.screenRates(1, 2, 3, Surface.ROTATION_180), 0f);
        assertArrayEquals(new float[]{-2, 1, 3}, GyroAim.screenRates(1, 2, 3, Surface.ROTATION_270), 0f);
    }

    @Test
    public void aStillHandFadesOutWithoutAStep() {
        assertEquals(0f, GyroAim.soften(0f, 0.8f), 0f);
        assertEquals(0.2f, GyroAim.soften(0.4f, 0.8f), 0.0001f);
        assertEquals(-0.2f, GyroAim.soften(-0.4f, 0.8f), 0.0001f);
        assertEquals(0.8f, GyroAim.soften(0.8f, 0.8f), 0.0001f);
        assertEquals(30f, GyroAim.soften(30f, 0.8f), 0f);
    }

    @Test
    public void theStickStartsPastADeadZoneAndStopsAtFull() {
        assertEquals(0f, GyroAim.stickOut(1f, 160f), 0f);
        assertEquals(GyroAim.ANTI_DEADZONE + (1 - GyroAim.ANTI_DEADZONE) * 0.5f, GyroAim.stickOut(80f, 160f), 0.0001f);
        assertEquals(-1f, GyroAim.stickOut(-500f, 160f), 0.0001f);
        assertEquals(1f, GyroAim.stickOut(160f, 160f), 0.0001f);
    }
}
