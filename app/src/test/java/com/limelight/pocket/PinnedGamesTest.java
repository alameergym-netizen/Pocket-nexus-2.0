package com.limelight.pocket;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Games pinned to the start screen: any PC's, in order, kept across restarts. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class PinnedGamesTest {

    private Context context;

    @Before
    public void clear() {
        context = RuntimeEnvironment.getApplication();
        PocketPrefs.prefs(context).edit().remove(PinnedGames.KEY).commit();
    }

    @Test
    public void gamesOfDifferentPcsArePinnedInOrder() {
        assertTrue(PinnedGames.pin(context, "PC-A", 10, "Skyline Drift", "GAMING-PC"));
        assertTrue(PinnedGames.pin(context, "PC-B", 10, "Hollow Tide", "LIVING-ROOM"));
        assertTrue(PinnedGames.pin(context, "PC-A", 22, "Iron Harbor", "GAMING-PC"));
        List<PinnedGames.Pin> pins = PinnedGames.list(context);
        assertEquals(3, pins.size());
        assertEquals("Skyline Drift", pins.get(0).name);
        assertEquals("PC-B", pins.get(1).uuid);
        assertEquals("LIVING-ROOM", pins.get(1).pcName);
        assertEquals(22, pins.get(2).appId);
        // The same game (the uuid's case aside) is pinned once
        assertFalse(PinnedGames.pin(context, "pc-a", 10, "Skyline Drift", "GAMING-PC"));
        assertTrue(PinnedGames.isPinned(context, "pc-a", 10));
        assertFalse(PinnedGames.isPinned(context, "PC-B", 22));
    }

    @Test
    public void pinsMoveAndUnpin() {
        PinnedGames.pin(context, "A", 1, "One", "PC");
        PinnedGames.pin(context, "A", 2, "Two", "PC");
        PinnedGames.pin(context, "A", 3, "Three", "PC");
        assertEquals(0, PinnedGames.move(context, "A", 2, -1));
        assertEquals("Two", PinnedGames.list(context).get(0).name);
        assertEquals(-1, PinnedGames.move(context, "A", 2, -1));
        assertEquals(2, PinnedGames.move(context, "A", 1, 1));
        PinnedGames.unpin(context, "A", 2);
        List<PinnedGames.Pin> pins = PinnedGames.list(context);
        assertEquals(2, pins.size());
        assertEquals("Three", pins.get(0).name);
        assertEquals("One", pins.get(1).name);
    }

    @Test
    public void theRowHoldsAtMostMax() {
        for (int i = 0; i < PinnedGames.MAX; i++) {
            assertTrue(PinnedGames.pin(context, "A", i, "Game " + i, "PC"));
        }
        assertFalse(PinnedGames.pin(context, "A", 999, "One too many", "PC"));
        assertEquals(PinnedGames.MAX, PinnedGames.list(context).size());
    }

    @Test
    public void aRemovedPcTakesItsPinsAndRenamesFollow() {
        PinnedGames.pin(context, "A", 1, "One", "PC-A");
        PinnedGames.pin(context, "B", 1, "Other", "PC-B");
        PinnedGames.rename(context, "B", 1, "Other (Remastered)", "");
        assertEquals("Other (Remastered)", PinnedGames.list(context).get(1).name);
        assertEquals("PC-B", PinnedGames.list(context).get(1).pcName);
        PinnedGames.forgetPc(context, "a");
        List<PinnedGames.Pin> pins = PinnedGames.list(context);
        assertEquals(1, pins.size());
        assertEquals("B", pins.get(0).uuid);
    }

    @Test
    public void damagedSavesAreSkipped() {
        assertEquals(0, PinnedGames.decode("not json").size());
        assertEquals(0, PinnedGames.decode(null).size());
        List<PinnedGames.Pin> pins = PinnedGames.decode(
                "[{\"u\":\"A\",\"i\":5,\"n\":\"Five\",\"p\":\"PC\"},{\"i\":6},7,{\"u\":\"A\",\"i\":5},{\"u\":\"B\",\"i\":0}]");
        assertEquals(2, pins.size());
        assertEquals("Five", pins.get(0).name);
        assertEquals(0, pins.get(1).appId);
        assertEquals("", pins.get(1).name);
        // And back again
        assertEquals(2, PinnedGames.decode(PinnedGames.encode(pins)).size());
    }
}
