package com.limelight.pocket.keyboard;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One language's words for the suggestions: how they are spelled, how much they are used, and what
 * tends to come after them. The lists name a word once and say which forms grow out of it (assets,
 * keyboard/en.txt and ar.txt), so they stay short.
 */
final class Lexicon {

    static final class Word {
        final String text;
        final String folded;
        /** How much it is used: 0 at most, the further below the less. */
        final float weight;
        final int rank;
        /** It takes the article (Arabic's nouns and adjectives). */
        final boolean noun;

        Word(String text, int rank, boolean noun) {
            this.text = text;
            this.folded = Words.fold(text);
            this.rank = rank;
            this.noun = noun;
            weight = (float) -Math.log(rank + 8);
        }
    }

    private static final String[] NONE = {};

    final List<Word> words = new ArrayList<>(6000);
    private final Map<String, Word> known = new HashMap<>(12000);
    private final Set<String> spelled = new HashSet<>(12000);
    private final Map<String, String[]> next = new HashMap<>(512);

    void read(BufferedReader in) throws IOException {
        int rank = 1;
        String line;
        while ((line = in.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty() || line.charAt(0) == '#') {
                continue;
            }
            if (line.charAt(0) == '=') {
                rank = Integer.parseInt(line.substring(1).trim());
                continue;
            }
            boolean noun = line.charAt(0) == '+';
            for (String token : (noun ? line.substring(1).trim() : line).split(" +")) {
                grow(token, rank++, noun);
            }
        }
    }

    private void grow(String token, int rank, boolean noun) {
        char first = token.charAt(0);
        if (first == '~' || first == '^') {
            String stem = token.substring(1);
            int step = 0;
            for (String form : first == '~' ? arabicNow(stem) : arabicPast(stem)) {
                add(form, rank + 25 * step++, false);
            }
            return;
        }
        int cut = token.indexOf('/');
        String word = cut < 0 ? token : token.substring(0, cut);
        add(word, rank, noun);
        for (int i = cut + 1; cut > 0 && i < token.length(); i++) {
            add(english(word, token.charAt(i)), rank * 3 / 2 + 180, false);
        }
    }

    private void add(String text, int rank, boolean noun) {
        if (!spelled.add(text)) {
            return;
        }
        Word word = new Word(text, rank, noun);
        words.add(word);
        Word old = known.get(word.folded);
        if (old == null || old.rank > rank) {
            known.put(word.folded, word);
        }
    }

    /** "word: what comes after it" on every line; _ stands for a space. */
    void readNext(BufferedReader in) throws IOException {
        String line;
        while ((line = in.readLine()) != null) {
            int colon = line.indexOf(": ");
            if (colon < 0 || line.charAt(0) == '#') {
                continue;
            }
            String key = Words.fold(line.substring(0, colon));
            String[] after = line.substring(colon + 2).trim().replace("  ", " ").split(" ");
            for (int i = 0; i < after.length; i++) {
                after[i] = after[i].replace('_', ' ');
            }
            String[] old = next.get(key);
            next.put(key, old == null ? after : join(old, after));
        }
    }

    private static String[] join(String[] a, String[] b) {
        String[] all = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, all, a.length, b.length);
        return all;
    }

    /** It is a word, spelled like this. */
    boolean spells(String text) {
        return spelled.contains(text);
    }

    /** It is a word, however it is spelled. */
    boolean knows(String folded) {
        return known.containsKey(folded);
    }

    /** What tends to come after these two words (the nearest last), the likeliest first. */
    String[] after(String second, String last) {
        String[] one = next.get(Words.fold(last));
        String[] two = second.isEmpty() ? null : next.get(Words.fold(second) + " " + Words.fold(last));
        if (one == null) {
            one = NONE;
        }
        return two == null ? one : join(two, one);
    }

    /** What sentences tend to begin with. */
    String[] openings() {
        String[] first = next.get(".");
        return first != null ? first : NONE;
    }

    // ---- The forms of a word ------------------------------------------------------------------

    private static boolean vowel(char c) {
        return "aeiou".indexOf(c) >= 0;
    }

    /** English: s, d, g, r, t, y, n (a big letter doubles the word's last one first: stop, stopped). */
    static String english(String w, char form) {
        int n = w.length();
        char last = Character.toLowerCase(w.charAt(n - 1));
        char prior = n > 1 ? Character.toLowerCase(w.charAt(n - 2)) : 'a';
        boolean soft = last == 'y' && !vowel(prior);
        if (Character.isUpperCase(form)) {
            String ending = form == 'D' ? "ed" : form == 'R' ? "er" : form == 'T' ? "est" : "ing";
            return w + w.charAt(n - 1) + ending;
        }
        switch (form) {
            case 's':
                if (soft) {
                    return w.substring(0, n - 1) + "ies";
                }
                return w + (last == 's' || last == 'x' || last == 'z' || (last == 'h' && (prior == 'c' || prior == 's'))
                        ? "es" : "s");
            case 'd':
            case 'r':
            case 't': {
                String ending = form == 'd' ? "ed" : form == 'r' ? "er" : "est";
                return last == 'e' ? w + ending.substring(1) : soft ? w.substring(0, n - 1) + "i" + ending : w + ending;
            }
            case 'g':
                if (last == 'e' && prior == 'i') {
                    return w.substring(0, n - 2) + "ying";
                }
                return (last == 'e' && prior != 'e' && prior != 'y' && prior != 'o' ? w.substring(0, n - 1) : w) + "ing";
            case 'y':
                if (soft) {
                    return w.substring(0, n - 1) + "ily";
                }
                if (last == 'l' && prior == 'l') {
                    return w + "y";
                }
                if (last == 'e' && prior == 'l' && n > 2 && !vowel(Character.toLowerCase(w.charAt(n - 3)))) {
                    return w.substring(0, n - 1) + "y";
                }
                if (w.equals("true")) {
                    return "truly";
                }
                return w + (last == 'c' && prior == 'i' && !w.equals("public") ? "ally" : "ly");
            case 'n':
                return w + (last == 'e' ? "n" : "en");
            default:
                return w;
        }
    }

    private static boolean weakEnd(char c) {
        return c == '\u064A' || c == '\u0649' || c == '\u0648'; // yeh, the alef like it, waw
    }

    /** An Arabic verb now, from what stands after its first letter: I, you, he, we, as spoken and as written. */
    static String[] arabicNow(String s) {
        String cut = weakEnd(s.charAt(s.length() - 1)) && s.length() > 1 ? s.substring(0, s.length() - 1) : s;
        boolean alef = s.charAt(0) == '\u0623' || s.charAt(0) == '\u0627';
        return new String[]{
                alef ? "\u0622" + s.substring(1) : "\u0623" + s,
                "\u062A" + s, "\u064A" + s, "\u0646" + s,
                "\u0628" + s, "\u0628\u062A" + s, "\u0628\u064A" + s, "\u0628\u0646" + s,
                "\u064A" + cut + "\u0648\u0627", "\u062A" + cut + "\u064A", "\u064A" + cut + "\u0648\u0646",
                "\u0628\u064A" + cut + "\u0648\u0627", "\u062A" + cut + "\u0648\u0627",
        };
    }

    /** An Arabic verb in the past: he, I (or you), we, they, you (to a woman), you all. */
    static String[] arabicPast(String s) {
        char last = s.charAt(s.length() - 1);
        String shorter = s.substring(0, s.length() - 1);
        String stem = last == '\u0649' ? shorter + '\u064A' : s;
        String cut = last == '\u0649' || last == '\u064A' ? shorter : s;
        return new String[]{s, stem + "\u062A", stem + "\u0646\u0627", cut + "\u0648\u0627",
                stem + "\u062A\u064A", stem + "\u062A\u0648\u0627"};
    }
}
