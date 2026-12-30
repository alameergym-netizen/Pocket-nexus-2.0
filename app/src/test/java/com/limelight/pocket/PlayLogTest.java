package com.limelight.pocket;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The play log behind "Your play": sessions joined after a pause, days, the streak, the top games. */
public class PlayLogTest {
    private static final long MIN = 60000L;

    @Test
    public void playingOnSoonAfterAPauseStaysOneSession() {
        long noon = PlayLog.dayStart(System.currentTimeMillis(), 0) + 12 * 60 * MIN;
        String log = PlayLog.record("", "Elden Ring", 1200, noon, 600);
        log = PlayLog.record(log, "Elden Ring", 600, noon + 5 * MIN, 600);
        List<PlayLog.Session> s = PlayLog.parse(log);
        assertEquals(1, s.size());
        assertEquals(1800, s.get(0).seconds);
        // Another game, then the same game but long after: new sessions
        log = PlayLog.record(log, "Hades", 300, noon + 6 * MIN, 600);
        log = PlayLog.record(log, "Hades", 300, noon + 60 * MIN, 600);
        assertEquals(3, PlayLog.parse(log).size());
    }

    @Test
    public void theLogKeepsOnlyTheNewestAndSkipsBrokenLines() {
        String log = "";
        for (int i = 0; i < 10; i++) {
            log = PlayLog.record(log, "G" + i, 100, i * 3600000L, 4);
        }
        List<PlayLog.Session> s = PlayLog.parse(log + "\nbroken\nx\ty\tz");
        assertEquals(4, s.size());
        assertEquals("G6", s.get(0).game);
        assertEquals("G9", s.get(3).game);
    }

    @Test
    public void daysTotalsStreakAndTopGames() {
        long now = PlayLog.dayStart(System.currentTimeMillis(), 0) + 20 * 60 * MIN;
        List<PlayLog.Session> s = new ArrayList<>();
        s.add(new PlayLog.Session(now - 10 * MIN, 3600, "A"));
        s.add(new PlayLog.Session(PlayLog.dayStart(now, 1) + 60 * MIN, 1800, "B"));
        s.add(new PlayLog.Session(PlayLog.dayStart(now, 2) + 60 * MIN, 600, "A"));
        s.add(new PlayLog.Session(PlayLog.dayStart(now, 5) + 60 * MIN, 900, "C"));
        long[] week = PlayLog.perDay(s, now, 7);
        assertEquals(3600, week[6]);
        assertEquals(1800, week[5]);
        assertEquals(600, week[4]);
        assertEquals(0, week[3]);
        assertEquals(900, week[1]);
        assertEquals(6900, PlayLog.sum(week));
        assertEquals(3, PlayLog.streak(s, now));
        assertEquals(6900, PlayLog.total(s));
        assertEquals(3600, PlayLog.longest(s));
        List<Map.Entry<String, Long>> top = PlayLog.top(s, 2);
        assertEquals(2, top.size());
        assertEquals("A", top.get(0).getKey());
        assertEquals(4200L, (long) top.get(0).getValue());
        assertEquals("B", top.get(1).getKey());
    }
}
