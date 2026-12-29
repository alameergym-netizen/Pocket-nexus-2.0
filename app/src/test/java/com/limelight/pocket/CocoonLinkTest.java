package com.limelight.pocket;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The game files Cocoon reads: named after the game, opened by this app, ours to update. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class CocoonLinkTest {

    private static ComputerDetails pc(String uuid, String name) {
        ComputerDetails pc = new ComputerDetails();
        pc.uuid = uuid;
        pc.name = name;
        return pc;
    }

    @Test
    public void aGameFileIsNamedAfterItsGame() {
        Set<String> taken = new HashSet<>();
        assertEquals("Elden Ring.art", CocoonLink.fileName("Elden Ring", "DESKTOP", taken));
        assertEquals("Half-Life 2 Episode One.art",
                CocoonLink.fileName("Half-Life 2: Episode One", "DESKTOP", taken));
        assertEquals("AC Valhalla.art", CocoonLink.fileName("  AC / Valhalla?. ", "DESKTOP", taken));
        assertEquals("Game.art", CocoonLink.fileName("???", "DESKTOP", taken));
    }

    @Test
    public void theSameGameOnTwoPcsGetsThePcsName() {
        Set<String> taken = new HashSet<>();
        taken.add("elden ring.art");
        assertEquals("Elden Ring (LIVING-ROOM).art", CocoonLink.fileName("Elden Ring", "LIVING-ROOM", taken));
        taken.add("elden ring (living-room).art");
        assertEquals("Elden Ring (LIVING-ROOM) 2.art", CocoonLink.fileName("Elden Ring", "LIVING-ROOM", taken));
    }

    @Test
    public void theFileOpensTheGameAndSaysItIsOurs() {
        NvApp app = new NvApp("Elden Ring", "6F1A1C2B-0D52-4B9E-9C55-2D1A0A9F0C11", 1234, false);
        String file = CocoonLink.fileContent(pc("0b6ad6f4-77a8-4a77-8a73-3b5b2c9f8e01", "DESKTOP"), app);
        assertTrue(file.contains(CocoonLink.OWNER_LINE + "0b6ad6f4-77a8-4a77-8a73-3b5b2c9f8e01\n"));
        assertTrue(file.contains("[host_uuid] 0b6ad6f4-77a8-4a77-8a73-3b5b2c9f8e01\n"));
        assertTrue(file.contains("[host_name] DESKTOP\n"));
        assertTrue(file.contains("[app_uuid] 6F1A1C2B-0D52-4B9E-9C55-2D1A0A9F0C11\n"));
        assertTrue(file.contains("[app_id] 1234\n"));
        assertTrue(file.contains("[app_name] Elden Ring\n"));
        // Every line is a comment or a [key] value pair, as the .art reader expects
        for (String line : file.split("\n")) {
            assertTrue(line, line.startsWith("#") || line.startsWith("["));
        }
    }

    @Test
    public void aGameIsFoundAgainByItsUuidThenIdThenName() {
        assertEquals(CocoonLink.gameKey("ABC", "5", "Name"), CocoonLink.gameKey("abc", "7", "Other"));
        assertEquals("i:5", CocoonLink.gameKey(null, "5", "Name"));
        assertEquals("n:name", CocoonLink.gameKey("", "0", " Name "));
        assertFalse(CocoonLink.gameKey(null, "5", "A").equals(CocoonLink.gameKey(null, "6", "A")));
    }
}
