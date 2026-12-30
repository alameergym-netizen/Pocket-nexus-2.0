package com.limelight.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

/** The card after a game: only for a real session, just after it, saying what there is to say. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class SessionSummaryTest {

    @Test
    public void aLongSessionSaysItsTimeFrameRateAndBattery() {
        Context c = RuntimeEnvironment.getApplication();
        List<String> parts = SessionSummary.parts(c, 3600 + 12 * 60, 58, 23);
        assertEquals(3, parts.size());
        assertTrue(parts.get(0), parts.get(0).startsWith("1 h 12"));
        assertTrue(parts.get(1), parts.get(1).startsWith("58"));
        assertTrue(parts.get(2), parts.get(2).contains("23"));
        // Charging, or too few frames counted: only the time
        assertEquals(1, SessionSummary.parts(c, 300, 0, 0).size());
    }

    @Test
    public void onlyARealSessionJustEndedGetsACard() {
        long now = android.os.SystemClock.uptimeMillis();
        SessionSummary.ended("Game", 20, 60, 1);
        assertFalse("too short", SessionSummary.waiting(now));
        SessionSummary.ended("Game", 600, 60, 1);
        assertTrue(SessionSummary.waiting(android.os.SystemClock.uptimeMillis()));
        assertFalse("too long ago", SessionSummary.waiting(android.os.SystemClock.uptimeMillis() + SessionSummary.FRESH_MS + 1));
    }
}
