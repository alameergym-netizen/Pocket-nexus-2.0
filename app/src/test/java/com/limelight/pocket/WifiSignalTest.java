package com.limelight.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The Wi-Fi in the stream menu: its strength in percent, its band, and when it is weak. */
public class WifiSignalTest {

    @Test
    public void strengthGoesFromNothingToFull() {
        assertEquals(100, WifiSignal.percent(-45));
        assertEquals(100, WifiSignal.percent(-50));
        assertEquals(50, WifiSignal.percent(-70));
        assertEquals(0, WifiSignal.percent(-95));
    }

    @Test
    public void onlyARealWeakLevelIsWeak() {
        assertTrue(WifiSignal.weak(-80));
        assertFalse(WifiSignal.weak(-60));
        assertFalse("no level told", WifiSignal.weak(-127));
        assertFalse("no level told", WifiSignal.weak(0));
    }

    @Test
    public void theBandComesFromTheChannel() {
        assertEquals("2.4 GHz", WifiSignal.band(2437));
        assertEquals("5 GHz", WifiSignal.band(5180));
        assertEquals("6 GHz", WifiSignal.band(6115));
        assertNull(WifiSignal.band(0));
    }
}
