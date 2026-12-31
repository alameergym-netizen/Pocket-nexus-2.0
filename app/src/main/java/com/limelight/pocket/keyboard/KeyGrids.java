package com.limelight.pocket.keyboard;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Where the letters are (the iPhone's layouts), and what a key gives when it is held. */
final class KeyGrids {

    static final String[][] EN = {
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {"z", "x", "c", "v", "b", "n", "m"},
    };
    static final String[][] AR = {
            {"ض", "ص", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"},
            {"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ة"},
            {"ء", "ظ", "ط", "ذ", "د", "ز", "ر", "و", "ى", "ث"},
    };
    /** Arabic on shift: the hamza forms, the marks, its punctuation. */
    static final String[][] AR_SHIFT = {
            {"أ", "إ", "آ", "ؤ", "ئ", "ء", "لا", "ـ", "«", "»"},
            {"\u064E", "\u064B", "\u064F", "\u064C", "\u0650", "\u064D", "\u0651", "\u0652", "\u0670"},
            {"،", "؛", "؟", "!", ".", ":", "…"},
    };
    static final String[][] SYM_EN = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"-", "/", ":", ";", "(", ")", "$", "&", "@", "\""},
            {".", ",", "?", "!", "'"},
    };
    static final String[][] SYM_AR = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"-", "/", ":", "؛", "(", ")", "$", "&", "@", "\""},
            {".", "،", "؟", "!", "'"},
    };
    static final String[][] MORE = {
            {"[", "]", "{", "}", "#", "%", "^", "*", "+", "="},
            {"_", "\\", "|", "~", "<", ">", "€", "£", "¥", "•"},
            {".", ",", "?", "!", "'"},
    };
    /** The numbers over the first row of letters, for who holds one. */
    static final String DIGITS = "1234567890";

    private static final Map<String, String> HELD = new HashMap<>();

    static {
        String[][] held = {
                {"a", "à á â ä å ã"}, {"c", "ç"}, {"e", "é è ê ë"}, {"i", "í ì î ï"}, {"n", "ñ"}, {"o", "ó ò ô ö õ"},
                {"u", "ú ù û ü"}, {"y", "ÿ"},
                {"ا", "أ إ آ ء"}, {"و", "ؤ"}, {"ي", "ئ ى"}, {"ى", "ئ ي"}, {"ه", "ة"}, {"ة", "ه"}, {"ل", "لا لأ لإ لآ"},
                {"ك", "گ"}, {"ف", "ڤ"}, {"ب", "پ"}, {"ج", "چ"}, {"ز", "ژ"}, {"ء", "أ إ ؤ ئ"},
                {"-", "– — _"}, {"/", "\\ |"}, {"$", "€ £ ¥"}, {"\"", "“ ” « »"}, {".", "… ·"}, {"?", "؟ ¿"}, {"!", "¡"},
                {"'", "’ ‘ `"}, {"&", "§"}, {"(", "[ { <"}, {")", "] } >"}, {":", "؛ ;"}, {"،", ", ؛"}, {",", "، ;"}, {"؟", "?"},
        };
        for (String[] one : held) {
            HELD.put(one[0], one[1]);
        }
        for (int i = 0; i < 10; i++) {
            // The numbers as Arabic writes them
            HELD.put(String.valueOf((char) ('0' + i)), String.valueOf((char) ('\u0660' + i)));
        }
    }

    private static final String[] NONE = {};

    private KeyGrids() {
    }

    /** What a key gives when it is held: its number first, then its other forms. */
    static String[] held(String text, String number) {
        String small = text.toLowerCase(Locale.ROOT);
        String forms = HELD.get(small);
        if (forms != null && !small.equals(text)) {
            forms = forms.toUpperCase(Locale.ROOT);
        }
        String all = number == null ? forms : forms == null ? number : number + " " + forms;
        return all == null ? NONE : all.split(" ");
    }
}
