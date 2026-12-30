package com.limelight.pocket;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Shortcuts people put together: kept as key codes, said as a keyboard writes them. */
public class CustomShortcutsTest {
    @Test
    public void aShortcutIsKeptAndReadBack() {
        short[] keys = {CustomShortcuts.CTRL, CustomShortcuts.SHIFT, (short) 'M'};
        assertEquals("162,160,77", CustomShortcuts.encode(keys));
        assertArrayEquals(keys, CustomShortcuts.decode("162,160,77"));
        assertEquals("Ctrl + Shift + M", CustomShortcuts.describe(keys));
        assertEquals("Alt + F4", CustomShortcuts.describe(new short[]{CustomShortcuts.ALT, 0x73}));
        assertEquals("Win + \u2191", CustomShortcuts.describe(new short[]{CustomShortcuts.WIN, 0x26}));
    }

    @Test
    public void nothingStoredOrSomethingOddIsNotSet() {
        assertEquals(0, CustomShortcuts.decode(null).length);
        assertEquals(0, CustomShortcuts.decode("").length);
        assertEquals(0, CustomShortcuts.decode("12,abc").length);
        assertEquals(0, CustomShortcuts.decode("0").length);
        assertEquals(0, CustomShortcuts.decode("1,2,3,4,5,6,7").length);
        assertEquals("", CustomShortcuts.describe(new short[0]));
    }

    @Test
    public void everyOfferedKeyHasItsOwnName() {
        assertEquals(CustomShortcuts.KEYS.length, CustomShortcuts.KEY_NAMES.length);
        java.util.Set<Short> seen = new java.util.HashSet<>();
        for (short key : CustomShortcuts.KEYS) {
            assertTrue(Integer.toHexString(key), seen.add(key));
        }
        assertEquals("F1", CustomShortcuts.KEY_NAMES[0]);
    }

    @Test
    public void shortcutActionsAndRepeatableSlices() {
        assertEquals(0, PocketAction.CUSTOM_1.customSlot());
        assertEquals(3, PocketAction.CUSTOM_4.customSlot());
        assertEquals(-1, PocketAction.ALT_F4.customSlot());
        assertTrue(PocketAction.VOLUME_UP.repeats());
        assertTrue(PocketAction.NEXT_TRACK.repeats());
        assertFalse(PocketAction.ALT_F4.repeats());
        assertFalse(PocketAction.MUTE.repeats());
    }
}
