package com.limelight.pocket.pclib;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The filters over the PC games: what each one counts, which are worth showing, and going through them. */
public class PcGameFiltersTest {

    private static PcGame game(String source, String id, String state) {
        return new PcGame(source, id, source + " " + id, state);
    }

    private static final List<PcGame> GAMES = Arrays.asList(
            game(PcGame.STEAM, "1", PcGame.INSTALLED),
            game(PcGame.STEAM, "2", PcGame.NOT_INSTALLED),
            game(PcGame.EPIC, "3", PcGame.INSTALLED),
            game(PcGame.STEAM, "4", PcGame.INSTALLED));
    private static final Set<String> HIDDEN = Collections.singleton(GAMES.get(3).key());

    @Test
    public void eachFilterCountsWhatItShows() {
        int[] counts = PcGame.counts(GAMES, HIDDEN);
        for (int f = 0; f < PcGame.FILTER_COUNT; f++) {
            assertEquals("filter " + f, PcGame.filter(GAMES, f, HIDDEN).size(), counts[f]);
        }
        assertEquals("a hidden game counts nowhere else", 3, counts[PcGame.FILTER_ALL]);
        assertEquals(1, counts[PcGame.FILTER_HIDDEN]);
    }

    @Test
    public void onlyFiltersThatSaySomethingNewAreShown() {
        assertArrayEquals(new int[]{PcGame.FILTER_ALL, PcGame.FILTER_INSTALLED, PcGame.FILTER_NOT_INSTALLED,
                        PcGame.FILTER_STEAM, PcGame.FILTER_OTHER_STORES, PcGame.FILTER_HIDDEN},
                PcGame.shownFilters(PcGame.counts(GAMES, HIDDEN), PcGame.FILTER_ALL));
        // Every game is Steam's and on the PC: there is nothing to tell apart
        List<PcGame> alike = Arrays.asList(GAMES.get(0), GAMES.get(3));
        int[] counts = PcGame.counts(alike, new HashSet<>());
        assertArrayEquals(new int[]{PcGame.FILTER_ALL}, PcGame.shownFilters(counts, PcGame.FILTER_ALL));
        // The one that is on stays, whatever it shows
        assertArrayEquals(new int[]{PcGame.FILTER_ALL, PcGame.FILTER_NOT_INSTALLED},
                PcGame.shownFilters(counts, PcGame.FILTER_NOT_INSTALLED));
    }

    @Test
    public void theTriggersGoRoundTheOnesShown() {
        int[] shown = {PcGame.FILTER_ALL, PcGame.FILTER_INSTALLED, PcGame.FILTER_STEAM};
        assertEquals(PcGame.FILTER_INSTALLED, PcGame.nextFilter(shown, PcGame.FILTER_ALL, 1));
        assertEquals(PcGame.FILTER_STEAM, PcGame.nextFilter(shown, PcGame.FILTER_ALL, -1));
        assertEquals(PcGame.FILTER_ALL, PcGame.nextFilter(shown, PcGame.FILTER_STEAM, 1));
        assertEquals("one that is gone goes back to all", PcGame.FILTER_ALL,
                PcGame.nextFilter(shown, PcGame.FILTER_HIDDEN, 1));
    }

    @Test
    public void aCoverSaysItsStoreOnlyAmongSeveral() {
        assertTrue(PcGame.mixedStores(GAMES));
        assertFalse(PcGame.mixedStores(GAMES.subList(0, 2)));
        assertFalse(PcGame.mixedStores(new ArrayList<>()));
    }
}
