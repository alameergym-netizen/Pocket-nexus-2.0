package com.limelight.pocket.video;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** The picture settings: steps stop at the ends, odd text is off, a game can keep its own. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class PictureTest {

    @Test
    public void offLeavesThePictureAsItCame() {
        assertTrue(Picture.OFF.isOff());
        assertEquals(0f, Picture.OFF.sharp(), 0f);
        assertEquals(0f, Picture.OFF.lift(), 0f);
        assertEquals(0f, Picture.OFF.contrast(), 0f);
        assertEquals(1f, Picture.OFF.saturation(), 0f);
        for (float gain : Picture.OFF.tint()) {
            assertEquals(1f, gain, 0f);
        }
    }

    @Test
    public void stepsStopAtTheEnds() {
        Picture p = Picture.OFF;
        for (int i = 0; i < 20; i++) {
            p = p.step(Picture.SHARPNESS, 1);
        }
        assertEquals(1f, p.sharp(), 0f);
        assertEquals(0, Picture.OFF.step(Picture.SHARPNESS, -1).get(Picture.SHARPNESS));
        for (int what = 0; what < Picture.COUNT; what++) {
            Picture low = Picture.OFF;
            Picture high = Picture.OFF;
            for (int i = 0; i < 20; i++) {
                low = low.step(what, -1);
                high = high.step(what, 1);
            }
            for (Picture end : new Picture[]{low, high}) {
                assertTrue(end.saturation() > 0f && Math.abs(end.contrast()) < 1f);
                for (float gain : end.tint()) {
                    assertTrue(gain > 0.4f && gain <= 1f);
                }
            }
        }
    }

    @Test
    public void theLooksGoRoundAndAHandMadeOneIsCustom() {
        Picture p = Picture.OFF;
        for (int i = 0; i < Picture.PRESET_NAMES.length; i++) {
            assertEquals(i, p.presetIndex());
            p = p.nextPreset(1);
        }
        assertTrue(p.isOff());
        Picture custom = Picture.OFF.step(Picture.COLOUR, -1);
        assertEquals(-1, custom.presetIndex());
        assertEquals(1, custom.nextPreset(1).presetIndex());
    }

    @Test
    public void whatIsKeptComesBackAndOddTextIsOff() {
        Picture p = Picture.OFF.step(Picture.COLOUR, -1).step(Picture.WARMTH, 1);
        assertEquals(p, Picture.parse(p.toString()));
        assertTrue(Picture.parse(null).isOff());
        assertTrue(Picture.parse("1,2").isOff());
        assertTrue(Picture.parse("1,2,x,0,0").isOff());
        assertEquals(5, Picture.parse("99,0,0,0,0").get(Picture.SHARPNESS));
    }

    @Test
    public void aGameCanKeepItsOwn() {
        Context c = RuntimeEnvironment.getApplication();
        Picture.preset(1).save(c, null, 0, false);
        assertEquals(Picture.preset(1), Picture.load(c, "pc", 7));
        Picture.preset(3).save(c, "pc", 7, true);
        assertTrue(Picture.own(c, "pc", 7));
        assertEquals(Picture.preset(3), Picture.load(c, "pc", 7));
        assertEquals(Picture.preset(1), Picture.load(c, "pc", 8));
        // Back to one for every game
        Picture.preset(2).save(c, "pc", 7, false);
        assertFalse(Picture.own(c, "pc", 7));
        assertEquals(Picture.preset(2), Picture.load(c, "pc", 8));
    }
}
