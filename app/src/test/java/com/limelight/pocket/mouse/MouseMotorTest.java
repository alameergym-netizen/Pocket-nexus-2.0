package com.limelight.pocket.mouse;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** What the real mouse tells Android adds up to where the stick wanted the pointer. */
public class MouseMotorTest {
    private static final float STEP = 0.004f;

    private final MouseMotor motor = new MouseMotor();
    private final byte[] report = new byte[MouseMotor.REPORT];
    private int x;
    private int y;

    private static int two(byte low, byte high) {
        return (short) ((high & 0xFF) << 8 | low & 0xFF);
    }

    /** Lets this many seconds go by and adds up how far it said it went. */
    private void run(float seconds) {
        for (int i = 0; i < Math.round(seconds / STEP); i++) {
            if (motor.step(STEP, report)) {
                x += two(report[1], report[2]);
                y += two(report[3], report[4]);
            }
        }
    }

    /** Android 13 with a mouse at its usual speed: how fast the pointer goes when the mouse says this. */
    private static float android(float said) {
        return said < 500f ? said : said >= 3000f ? said * 3f : said * (1f + (said - 500f) / 2500f * 2f);
    }

    @Test
    public void onAndroidThePointerGoesAsFastAsItShould() {
        for (float wanted : new float[]{3f, 40f, 499f, 500f, 501f, 800f, 1500f, 3000f, 6000f, 8999f, 9000f, 12000f}) {
            assertEquals(wanted, android(MouseMotor.says(wanted)), 0.02f + wanted * 0.002f);
        }
    }

    @Test
    public void noPixelIsLostOnTheWay() {
        for (float[] speed : new float[][]{{30f, -20f}, {-210f, 90f}, {0f, 333f}, {-7f, -3f}}) {
            x = y = 0;
            motor.stop();
            motor.aim(speed[0], speed[1], false);
            run(1f);
            motor.aim(0f, 0f, false);
            run(0.4f);
            assertEquals(speed[0], x, 1.5f);
            assertEquals(speed[1], y, 1.5f);
            assertTrue("and then it is at rest", motor.still());
        }
        x = y = 0;
        motor.aim(-6000f, 0f, false);
        run(0.5f);
        assertTrue("far to the left: " + x, x < -900);
        assertEquals(0, y);
    }

    @Test
    public void theWheelTurnsAtOnceAndAButtonWaitsBeforeItGoesOn() {
        motor.wheel(-10f, 0f, 0.33f);
        assertTrue(motor.step(STEP, report));
        assertEquals("the first notch is there at once", -1, report[5]);
        assertEquals(0, report[6]);
        int notches = 0;
        for (int i = 0; i < 75; i++) {
            notches += motor.step(STEP, report) ? report[5] : 0;
        }
        assertEquals("then a moment to let go", 0, notches);
        for (int i = 0; i < 250; i++) {
            notches += motor.step(STEP, report) ? report[5] : 0;
        }
        assertTrue("then ten a second: " + notches, notches <= -8 && notches >= -11);
        motor.wheel(0f, 0f, 0f);
        assertTrue(motor.still());
        assertFalse("nothing to say", motor.step(STEP, report));
        // Sideways, and the other way round
        motor.wheel(0f, 5f, 0f);
        assertTrue(motor.step(STEP, report));
        assertEquals(1, report[6]);
        assertEquals(0, report[5]);
        motor.wheel(5f, 0f, 0f);
        assertTrue(motor.step(STEP, report));
        assertEquals(1, report[5]);
        assertEquals(0, report[6]);
    }

    /** A stick pushed further turns it faster without a new first notch each time. */
    @Test
    public void pushingFurtherAddsNoNotch() {
        int notches = 0;
        for (int i = 0; i < 100; i++) {
            motor.wheel(3f + i * 0.01f, 0f, 0f);
            notches += motor.step(STEP, report) ? report[5] : 0;
        }
        assertEquals("one at once, one more in the 0.4 s after it", 2, notches);
    }

    @Test
    public void theButtonsAreInEveryWord() {
        motor.buttons(0x13);
        motor.still(report);
        assertEquals(0x13, report[0]);
        for (int i = 1; i < report.length; i++) {
            assertEquals(0, report[i]);
        }
        motor.aim(900f, 0f, false);
        for (int i = 0; i < 20; i++) {
            motor.step(STEP, report);
            assertEquals(0x13, report[0]);
        }
        motor.buttons(0xFF);
        assertEquals("it has five", 0x1F, motor.buttons());
        motor.stop();
        assertEquals(0, motor.buttons());
        assertTrue(motor.still());
        motor.nudge(-1, report);
        assertEquals(-1, two(report[1], report[2]));
        assertEquals(0, report[0]);
    }
}
