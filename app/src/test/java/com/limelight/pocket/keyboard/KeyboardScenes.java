package com.limelight.pocket.keyboard;

import android.content.Context;

import java.io.IOException;

/** The controller keyboard as it is while it is used, for its pictures (what it suggests is what it would). */
public final class KeyboardScenes {

    private KeyboardScenes() {
    }

    /** Typing: the text so far and what comes with it. */
    public static void typing(KeyboardView v, String language, String before) throws IOException {
        Context c = v.getContext();
        Suggester words = new Suggester();
        words.read(name -> c.getAssets().open("keyboard/" + name));
        v.setLanguage(language);
        v.setEnterLabel("Search");
        v.setOffers(true);
        v.setSuggestions(words.suggest(before, language, false));
        v.setPreview(before, "", true);
        v.layNow();
    }

    /** What the buttons do, the first few times. */
    public static void greeting(KeyboardView v) {
        v.setEnterLabel("Search");
        v.setPlaceholder("Search games");
        v.setOffers(true);
        v.setGreeting(true);
        v.setPreview("", "", true);
    }

    /** Docked: as large as it is on a TV. */
    public static void onATv(KeyboardView v) throws IOException {
        v.usePlace(new KeyboardPlace(true, 24f));
        typing(v, "en", "What do you w");
    }

    public static void clipboard(KeyboardView v) {
        long now = 10_000_000L;
        Clips clips = new Clips();
        clips.copied("https://github.com/ClassicOldSong/Apollo/releases", false, false, now - 900_000);
        clips.pin(clips.shown(now).get(0));
        clips.copied("192.168.1.24", false, false, now - 800_000);
        clips.copied("\u0627\u0644\u0633\u0644\u0627\u0645 \u0639\u0644\u064a\u0643\u0645\u060c \u0645\u064a\u0646 \u0628\u062f\u0647 \u064a\u0644\u0639\u0628 \u0627\u0644\u0644\u064a\u0644\u0629\u061f", false, false, now - 700_000);
        clips.copied("Invite code: 7F3K-92QX", false, true, now - 600_000);
        clips.copied("Meet at the second bonfire, then we go for the dragon together and split the souls", false, false, now - 500_000);
        clips.copied("secret", true, false, now - 1000);
        v.setPreview("Discord: ", "", true);
        v.setClips(clips.shown(now));
        v.toggleClips();
        v.layNow();
        v.moveH(1);
    }

    public static void emoji(KeyboardView v) {
        v.setPreview("GG ", "", true);
        v.toggleEmoji();
        v.layNow();
        v.jumpGroup(1);
        v.moveH(3);
    }

    /** E held: its number and its accents. */
    public static void held(KeyboardView v) throws IOException {
        typing(v, "en", "caf");
        for (int i = 0; i < 30 && !"e".equals(v.selected().text); i++) {
            v.moveH(1);
            if (i % 11 == 10) {
                v.moveV(-1);
            }
        }
        v.openForms(v.selected());
        v.moveH(1);
    }

    public static void symbols(KeyboardView v) throws IOException {
        typing(v, "en", "Room 24");
        v.toggleSymbols();
    }
}
