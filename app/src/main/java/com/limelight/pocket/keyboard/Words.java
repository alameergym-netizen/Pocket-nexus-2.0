package com.limelight.pocket.keyboard;

/** What the suggestions know about words as such: where one begins, and when two spellings are the same word. */
final class Words {

    /** Where the cursor stands: the word being typed, the ones before it, and whether a sentence begins. */
    static final class Place {
        /** What is typed of the word so far ("" right after a space). */
        String typed = "";
        /** The word before it, and the one before that ("" when the sentence has none). */
        String last = "";
        String second = "";
        /** A sentence begins here. */
        boolean opens;
        /** A word of its own (not the end of an address, a number or a line of code). */
        boolean free;
    }

    private Words() {
    }

    static boolean arabic(CharSequence s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0600 && c <= 0x06FF) {
                return true;
            }
        }
        return false;
    }

    /** Arabic's vowel marks, and the line that only stretches a word. */
    private static boolean mark(char c) {
        return (c >= 0x064B && c <= 0x065F) || c == 0x0670 || c == 0x0640;
    }

    private static boolean quote(char c) {
        return c == '\'' || c == '\u2019';
    }

    static boolean inWord(char c) {
        return Character.isLetter(c) || mark(c) || quote(c);
    }

    private static boolean space(char c) {
        return c == ' ' || c == '\t' || c == '\u00A0';
    }

    private static boolean endsSentence(char c) {
        return c == '.' || c == '!' || c == '?' || c == '\u061F' || c == '\u2026' || c == '\n';
    }

    /** Where the word that ends here begins (a quote mark that opens it is not part of it). */
    private static int begin(CharSequence s, int end) {
        int i = end;
        while (i > 0 && inWord(s.charAt(i - 1))) {
            i--;
        }
        while (i < end && quote(s.charAt(i))) {
            i++;
        }
        return i;
    }

    static Place at(CharSequence before) {
        Place p = new Place();
        int end = before.length();
        int i = begin(before, end);
        p.typed = before.subSequence(i, end).toString();
        p.free = i == 0 || space(before.charAt(i - 1)) || before.charAt(i - 1) == '\n';
        // The two words before it, as far as this sentence goes back
        String[] found = {"", ""};
        int n = 0;
        while (n < 2) {
            while (i > 0 && space(before.charAt(i - 1))) {
                i--;
            }
            int from = begin(before, i);
            if (from == i) {
                break;
            }
            found[n++] = before.subSequence(from, i).toString();
            i = from;
        }
        p.last = found[0];
        p.second = found[1];
        p.opens = n == 0 && (i == 0 || endsSentence(before.charAt(i - 1)));
        return p;
    }

    /** The run of anything but spaces before the cursor (an address, as far as it is typed). */
    static String chunk(CharSequence before) {
        int i = before.length();
        while (i > 0 && !Character.isWhitespace(before.charAt(i - 1))) {
            i--;
        }
        return before.subSequence(i, before.length()).toString();
    }

    /**
     * One spelling for all the ways a word is typed in a hurry: small letters, no apostrophe, and
     * Arabic without its hamzas, dots on the last letter and marks.
     */
    static String fold(CharSequence s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (mark(c) || quote(c)) {
                continue;
            }
            switch (c) {
                case '\u0623': // the alef with a hamza over it, under it, with a wave, joined
                case '\u0625':
                case '\u0622':
                case '\u0671':
                    b.append('\u0627');
                    break;
                case '\u0649': // the alef that looks like a yeh
                case '\u0626': // the yeh with a hamza
                    b.append('\u064A');
                    break;
                case '\u0629': // the teh that looks like a heh
                    b.append('\u0647');
                    break;
                case '\u0624': // the waw with a hamza
                    b.append('\u0648');
                    break;
                default:
                    b.append(Character.toLowerCase(c));
                    break;
            }
        }
        return b.toString();
    }

    /** Written as what is typed is: ALL big, with a First big letter, or as it is. */
    static String dress(String word, String typed, boolean capital) {
        if (word.isEmpty()) {
            return word;
        }
        int big = 0;
        for (int i = 0; i < typed.length(); i++) {
            big += Character.isUpperCase(typed.charAt(i)) ? 1 : 0;
        }
        if (big >= 2 && big == typed.length()) {
            return word.toUpperCase(java.util.Locale.ROOT);
        }
        if ((big > 0 && Character.isUpperCase(typed.charAt(0))) || (typed.isEmpty() && capital)) {
            return Character.toUpperCase(word.charAt(0)) + word.substring(1);
        }
        return word;
    }

    /**
     * How far it is from being the beginning of the word but for one slip (two letters swapped, one
     * left out, one wrong, one too many): the less the likelier; 0: it isn't. A word it would be the
     * whole of is likelier than one it only begins, and people rarely miss the first letter.
     */
    static float slip(String typed, String word) {
        int n = typed.length();
        int i = 0;
        while (i < n && i < word.length() && typed.charAt(i) == word.charAt(i)) {
            i++;
        }
        if (i == n || i == word.length()) {
            return i == n - 1 ? 2f : 0f; // (one letter too many at its end)
        }
        float first = i == 0 ? 2f : 0f;
        if (i + 1 < n && i + 1 < word.length() && typed.charAt(i) == word.charAt(i + 1)
                && typed.charAt(i + 1) == word.charAt(i) && same(typed, i + 2, word, i + 2)) {
            return n == word.length() ? 1.5f : 2.5f;
        }
        if (same(typed, i, word, i + 1)) {
            return first + (n + 1 == word.length() ? 1.8f : 2.8f);
        }
        if (same(typed, i + 1, word, i + 1)) {
            return first + (n == word.length() ? 2f : 3f);
        }
        if (same(typed, i + 1, word, i)) {
            return first + (n - 1 == word.length() ? 2f : 3f);
        }
        return 0f;
    }

    /** What is left of what is typed begins the rest of the word. */
    private static boolean same(String typed, int from, String word, int at) {
        int left = typed.length() - from;
        return left <= word.length() - at && typed.regionMatches(from, word, at, left);
    }
}
