package com.limelight.pocket;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The sleep timer's choices go round, and the time left never shows less than a minute. */
public class SleepTimerTest {

    @Test
    public void theChoicesGoRound() {
        assertEquals(15, SleepTimer.next(0, 1));
        assertEquals(0, SleepTimer.next(120, 1));
        assertEquals(120, SleepTimer.next(0, -1));
        assertEquals(SleepTimer.THEN_SLEEP, SleepTimer.nextThen(SleepTimer.THEN_DISCONNECT, 1));
        assertEquals(SleepTimer.THEN_SHUTDOWN, SleepTimer.nextThen(SleepTimer.THEN_DISCONNECT, -1));
        // A value from another version starts over
        assertEquals(SleepTimer.THEN_SLEEP, SleepTimer.nextThen("later", 1));
    }

    @Test
    public void itKeepsRunningAcrossStreamsAndIsDroppedOnceItRanOut() {
        SleepTimer.set(30, 1000);
        assertEquals(30, SleepTimer.minutes());
        assertEquals(20 * 60000L, SleepTimer.left(1000 + 10 * 60000L));
        assertEquals(-1, SleepTimer.left(1000 + 31 * 60000L));
        assertEquals(0, SleepTimer.minutes());
        SleepTimer.set(0, 5);
        assertEquals(-1, SleepTimer.left(6));
    }

    @Test
    public void theTimeLeftIsWholeMinutesRoundedUp() {
        assertEquals(60, SleepTimer.secondsShown(500));
        assertEquals(15 * 60, SleepTimer.secondsShown(15 * 60000L));
        assertEquals(15 * 60, SleepTimer.secondsShown(14 * 60000L + 1));
    }
}
