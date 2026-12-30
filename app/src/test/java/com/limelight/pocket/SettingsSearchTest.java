package com.limelight.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

/** Finding a setting by what it does, in English or Arabic, half typed or written another way. */
public class SettingsSearchTest {

    private static SettingsSearch.Entry entry(String title, String help, String section, String fold) {
        return new SettingsSearch.Entry(0, 0, title, help, section, fold, "GEAR");
    }

    private static final List<SettingsSearch.Entry> ALL = Arrays.asList(
            entry("Theme", "The colours, the background and the glass in one go", "Look", null),
            entry("Glass", "How much of what is behind a panel shows", "Look", null),
            entry("Boot animation", "What you see when the app opens", "Opening", null),
            entry("Keyboard size", "How big its keys are", "Typing", null),
            entry("Mouse speed", "How far the pointer goes", "Mouse", null),
            entry("Resolution", "How sharp the PC sends it", "Picture", null),
            entry("Bitrate", "More of it is a cleaner picture", "Picture", null),
            entry("Sleep timer", "Leaves the stream after a while", "Power", "More"));

    private static String first(String query) {
        List<SettingsSearch.Entry> found = SettingsSearch.find(query, ALL);
        return found.isEmpty() ? null : found.get(0).title;
    }

    @Test
    public void englishHalfTypedIsEnough() {
        assertEquals("Theme", first("theme"));
        assertEquals("Mouse speed", first("mou"));
        assertEquals("Resolution", first("RESOL"));
        assertEquals("Glass", first("blur"));
        assertEquals("Keyboard size", first("size keyboard"));
    }

    @Test
    public void arabicWordsFindTheEnglishSettings() {
        assertEquals("Theme", first("\u062b\u064a\u0645"));
        assertEquals("Glass", first("\u0642\u0644\u0627\u0633"));
        assertEquals("Glass", first("\u0628\u0644\u0648\u0631"));
        assertEquals("Boot animation", first("\u0628\u0648\u062a"));
        assertEquals("Mouse speed", first("\u0627\u0644\u0645\u0627\u0648\u0633"));
        assertEquals("Keyboard size", first("\u062d\u062c\u0645 \u0627\u0644\u0643\u064a\u0628\u0648\u0631\u062f"));
    }

    @Test
    public void oneLetterWrittenAnotherWayIsTheSameWord() {
        assertEquals(SettingsSearch.plain("\u0625\u0636\u0627\u0621\u0629"), SettingsSearch.plain("\u0627\u0636\u0627\u0621\u0647"));
        assertEquals("abc", SettingsSearch.plain("ABC"));
    }

    @Test
    public void nothingIsFoundForNothingOrNonsense() {
        assertTrue(SettingsSearch.find("", ALL).isEmpty());
        assertTrue(SettingsSearch.find("  ", ALL).isEmpty());
        assertTrue(SettingsSearch.find("zzqx", ALL).isEmpty());
        // Every word has to fit
        assertTrue(SettingsSearch.find("theme zzqx", ALL).isEmpty());
    }
}
