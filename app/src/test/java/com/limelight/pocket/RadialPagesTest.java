package com.limelight.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

/** The radial menu's pages, its shortcuts, and closing the game asking first. */
public class RadialPagesTest {
    @Test
    public void theFirstPageStaysAndTheSecondClosesTheGameFromTheTop() {
        // Page 1 is as it was, so slices people set are where they left them
        assertEquals(PocketAction.GUIDE, ButtonActions.defaultRadial(0));
        assertEquals(PocketAction.KEYBOARD, ButtonActions.defaultRadial(7));
        assertEquals(PocketAction.ALT_F4, ButtonActions.defaultRadial(ButtonActions.RADIAL_SLOTS));
        assertEquals(PocketAction.PLAY_PAUSE, ButtonActions.defaultRadial(2 * ButtonActions.RADIAL_SLOTS));
        for (int i = 0; i < ButtonActions.RADIAL_SLOTS * ButtonActions.RADIAL_PAGES; i++) {
            assertNotEquals(PocketAction.NONE, ButtonActions.defaultRadial(i));
        }
        assertEquals(PocketAction.NONE, ButtonActions.defaultRadial(ButtonActions.RADIAL_SLOTS * ButtonActions.RADIAL_PAGES));
    }

    @Test
    public void holdTimesAndRingSizesKeepNormalAsTheDefault() {
        assertEquals(420, ButtonActions.HOLD_TIMES[1]);
        assertEquals(100, ButtonActions.RING_SIZES[1]);
        assertEquals(0, ButtonActions.indexIn(ButtonActions.HOLD_TIMES, 300, 1));
        assertEquals(1, ButtonActions.indexIn(ButtonActions.HOLD_TIMES, 999, 1));
    }

    @Test
    public void l1AndR1GoRoundThePagesPastEmptyOnes() {
        boolean[] all = {true, true, true};
        assertEquals(1, ButtonActions.nextRadialPage(0, 1, all));
        assertEquals(2, ButtonActions.nextRadialPage(0, -1, all));
        assertEquals(0, ButtonActions.nextRadialPage(2, 1, all));
        assertEquals(2, ButtonActions.nextRadialPage(0, 1, new boolean[]{true, false, true}));
        assertEquals(0, ButtonActions.nextRadialPage(0, 1, new boolean[]{true, false, false}));
    }

    @Test
    public void shortcutsSayTheirKeysAndClosingTheGameAsksFirst() {
        assertEquals("Alt + F4", PocketAction.ALT_F4.keys());
        assertEquals("Shift + Tab", PocketAction.STEAM_OVERLAY.keys());
        assertEquals("F5", PocketAction.QUICK_SAVE.keys());
        assertNull(PocketAction.GUIDE.keys());
        assertTrue(PocketAction.ALT_F4.asksFirst());
        assertTrue(PocketAction.QUIT.asksFirst());
        assertFalse(PocketAction.DISCONNECT.asksFirst());
        assertFalse(PocketAction.SCREENSHOT.asksFirst());
        // Each action keeps its own id: the settings store it
        Set<String> ids = new HashSet<>();
        for (PocketAction a : PocketAction.values()) {
            assertTrue(a.id, ids.add(a.id));
        }
    }
}
