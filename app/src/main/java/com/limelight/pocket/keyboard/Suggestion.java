package com.limelight.pocket.keyboard;

/** Something offered over the keys: a word, an emoji, the end of an address, what was just copied. */
public final class Suggestion {
    static final int WORD = 0;
    static final int EMOJI = 1;
    /** Part of an address: it is typed as it is, no space after it. */
    static final int PIECE = 2;
    /** What was copied last. */
    static final int CLIP = 3;
    /** The app's own (a game's whole name in a search box): it takes the place of all that is typed. */
    static final int APP = 4;

    final int kind;
    /** What it types. */
    final String text;
    /** What it shows. */
    final String shown;
    /** It takes the place of this many letters before the cursor. */
    final int over;

    Suggestion(int kind, String text, String shown, int over) {
        this.kind = kind;
        this.text = text;
        this.shown = shown;
        this.over = over;
    }

    /** A word, for what is typed so far. */
    public static Suggestion word(String text, String typed) {
        return new Suggestion(WORD, text, text, typed.length());
    }

    public static Suggestion emoji(String text, String typed) {
        return new Suggestion(EMOJI, text, text, typed.length());
    }

    static Suggestion piece(String text, int over) {
        return new Suggestion(PIECE, text, text, over);
    }

    /** What was copied; hidden: it is a password or the like and shows as dots. */
    public static Suggestion clip(String text, boolean hidden) {
        String line = text.trim().replaceAll("\\s+", " ");
        return new Suggestion(CLIP, text, hidden ? "\u2022\u2022\u2022\u2022\u2022\u2022"
                : line.length() > 60 ? line.substring(0, 60) : line, 0);
    }

    static Suggestion app(String text) {
        return new Suggestion(APP, text, text, 0);
    }

    @Override
    public String toString() {
        return shown;
    }
}
