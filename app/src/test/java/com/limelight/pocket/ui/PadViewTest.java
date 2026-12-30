package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.KeyEvent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;

/** The drawn handheld does what the real one does. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class PadViewTest {

    private final PadView pad = new PadView(RuntimeEnvironment.getApplication());

    @Test
    public void aButtonIsLitWhileItIsHeld() {
        int a = PadView.of(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals(PadView.A, a);
        pad.press(a, true);
        assertTrue(pad.isHeld(PadView.A));
        pad.press(a, false);
        assertFalse(pad.isHeld(PadView.A));
        // A key that isn't drawn changes nothing
        assertEquals(-1, PadView.of(KeyEvent.KEYCODE_Q));
        pad.press(-1, true);
    }

    /** The letters are where the handheld has them. */
    @Test
    public void theLettersAreWhereTheyArePrinted() {
        assertTrue(PadView.aOnTheRight("Retroid Retroid Retroid Pocket 6"));
        assertFalse(PadView.aOnTheRight("AYN Odin2"));
    }

    @Test
    public void theDirectionsComeAsAnAxisToo() {
        pad.hat(-1f, 1f);
        assertTrue(pad.isHeld(PadView.LEFT) && pad.isHeld(PadView.DOWN));
        assertFalse(pad.isHeld(PadView.RIGHT) || pad.isHeld(PadView.UP));
        pad.hat(0f, 0f);
        assertFalse(pad.isHeld(PadView.LEFT) || pad.isHeld(PadView.DOWN));
    }

    /** A stick left alone away from the middle is told; one being leaned, or at rest, isn't. */
    @Test
    public void aStickThatRestsOffTheMiddleIsTold() {
        pad.sticks(0.12f, 0f, 0.01f, 0f);
        assertFalse(pad.drifts(true));
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2));
        assertTrue(pad.drifts(true));
        assertFalse(pad.drifts(false));
        pad.sticks(0f, 0f, 0f, 0f);
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2));
        assertFalse(pad.drifts(true));
    }
}
