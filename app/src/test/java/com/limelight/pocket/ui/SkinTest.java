package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** The shared look: whatever theme is on, its words can be read on everything they lie on. */
public class SkinTest {

    private static final double READABLE = 4.5;

    private static List<Skin> looks() {
        List<Skin> out = new ArrayList<>();
        for (PocketTheme.Preset t : PocketTheme.THEMES) {
            out.add(Skin.of(t, Skin.GLASS_FROST, 0));
        }
        // And colours picked one by one, on every surface with every selection
        for (int accent : new int[]{0xFFFFFFFF, 0xFFC8F27A, 0xFF3D8BFF, 0xFFFF6FD6, 0xFFFFC53D}) {
            for (String surface : Skin.SURFACES) {
                for (String select : Skin.SELECTS) {
                    out.add(Skin.make(accent, 0, surface, select, Skin.GLASS_FROST, 0));
                }
            }
        }
        return out;
    }

    private static String of(Skin s) {
        return Integer.toHexString(s.accent) + "/" + Integer.toHexString(s.accent2) + " " + s.surface + " " + s.select;
    }

    private static void reads(String what, Skin s, int words, int... on) {
        for (int back : on) {
            double c = Skin.contrast(Skin.over(words, back), back);
            assertTrue(what + " in " + of(s) + ": " + c, c >= READABLE);
        }
    }

    @Test
    public void wordsReadOnThePanels() {
        for (Skin s : looks()) {
            reads("text", s, s.text, s.bg, s.panel, s.panelHi, s.card, s.tile, s.well, s.keyHi);
            reads("small text", s, s.soft, s.bg, s.panel, s.panelHi, s.card, s.well);
        }
    }

    @Test
    public void wordsReadOnTheSelection() {
        for (Skin s : looks()) {
            // (a see-through selection lies on a panel)
            int a = Skin.over(s.selectA, s.panelHi);
            int b = Skin.over(s.selectB, s.panel);
            reads("the selected row", s, s.onSelect, a, b);
            reads("a warning on it", s, s.onSelectDanger, a, b);
            reads("the main button", s, s.onPrimary, s.primaryA, s.primaryB);
        }
    }

    @Test
    public void theKeyboardsEnterReads() {
        for (Skin s : looks()) {
            int[] face = Skin.enterFace(s);
            reads("Enter", s, face[2], face[0], face[1]);
        }
    }

    @Test
    public void somethingUnknownFallsBackToTheUsualLook() {
        Skin s = Skin.make(0xFF3D8BFF, 0, "marble", "sparkles", 99, 0);
        assertEquals(Skin.SURFACE_GRAPHITE, s.surface);
        assertEquals(Skin.SELECT_WHITE, s.select);
        assertEquals(Skin.GLASS_FROST, s.glass);
        assertNotEquals("the second colour is another one", s.accent, s.accent2);
    }
}
