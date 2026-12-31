package com.limelight.pocket.keyboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The words you type yourself, and what you type after them. A word is suggested once it was typed
 * a second time, the oldest make room for new ones, and none of it leaves the handheld. (Never told
 * of a password, an address, a field that asks not to be learned from, or what goes to a PC.)
 */
final class LearnedWords {
    private static final int MOST_WORDS = 1200;
    private static final int MOST_PAIRS = 1600;
    /** Typed this often, it is a word of yours. */
    static final int YOURS = 2;

    private static final class Counts extends LinkedHashMap<String, Integer> {
        private final int most;

        Counts(int most) {
            this.most = most;
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
            return size() > most;
        }

        void add(String key, int count) {
            Integer old = remove(key); // (and back in at the young end)
            put(key, Math.min(9999, (old != null ? old : 0) + count));
        }

        void less(String key) {
            int n = of(key);
            if (n > 1) {
                put(key, n - 1);
            }
            else {
                remove(key);
            }
        }

        int of(String key) {
            Integer n = get(key);
            return n != null ? n : 0;
        }
    }

    private final Counts words = new Counts(MOST_WORDS);
    /** "the word before, folded" + a space + the word. */
    private final Counts pairs = new Counts(MOST_PAIRS);
    private boolean changed;

    /** Worth learning: letters only, neither tiny nor endless, not a held key. */
    static boolean fit(String w) {
        if (w.length() < 2 || w.length() > 24) {
            return false;
        }
        int same = 1;
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            boolean inside = i > 0 && i < w.length() - 1;
            if (!Character.isLetter(c) && !(inside && Words.inWord(c))) {
                return false;
            }
            same = i > 0 && c == w.charAt(i - 1) ? same + 1 : 1;
            if (same > 3) {
                return false;
            }
        }
        return true;
    }

    /** A word was typed to its end, or picked. */
    void finished(String last, String word) {
        if (!fit(word)) {
            return;
        }
        words.add(word, 1);
        if (!last.isEmpty() && last.length() <= 24) {
            pairs.add(Words.fold(last) + " " + word, 1);
        }
        changed = true;
    }

    /** A word that wasn't meant: it counts once less. */
    void unsaid(String last, String word) {
        words.less(word);
        pairs.less(Words.fold(last) + " " + word);
        changed = true;
    }

    int count(String word) {
        return words.of(word);
    }

    /** How much more likely it is for having been typed. */
    float bonus(String word) {
        int n = words.of(word);
        return n == 0 ? 0f : 0.6f + 1.1f * (float) Math.log(1 + n);
    }

    /** Words of yours that begin like this. */
    List<String> beginning(String folded) {
        List<String> found = new ArrayList<>();
        for (Map.Entry<String, Integer> e : words.entrySet()) {
            if (e.getValue() >= YOURS && Words.fold(e.getKey()).startsWith(folded)) {
                found.add(e.getKey());
            }
        }
        return found;
    }

    /** What you type after a word, the most often first. */
    List<String> after(String last) {
        final String start = Words.fold(last) + " ";
        List<Map.Entry<String, Integer>> hits = new ArrayList<>();
        for (Map.Entry<String, Integer> e : pairs.entrySet()) {
            if (e.getValue() >= YOURS && e.getKey().startsWith(start)) {
                hits.add(e);
            }
        }
        Collections.sort(hits, (a, b) -> b.getValue() - a.getValue());
        List<String> found = new ArrayList<>();
        for (Map.Entry<String, Integer> e : hits) {
            found.add(e.getKey().substring(start.length()));
        }
        return found;
    }

    void forget() {
        words.clear();
        pairs.clear();
        changed = false;
    }

    /** Something was learned since it was last written down. */
    boolean changed() {
        return changed;
    }

    String save() {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : words.entrySet()) {
            b.append("w ").append(e.getValue()).append(' ').append(e.getKey()).append('\n');
        }
        for (Map.Entry<String, Integer> e : pairs.entrySet()) {
            b.append("p ").append(e.getValue()).append(' ').append(e.getKey()).append('\n');
        }
        changed = false;
        return b.toString();
    }

    void load(String saved) {
        forget();
        for (String line : saved.split("\n")) {
            String[] part = line.split(" ", 3);
            if (part.length < 3) {
                continue;
            }
            try {
                ("p".equals(part[0]) ? pairs : words).add(part[2], Math.max(1, Integer.parseInt(part[1])));
            } catch (NumberFormatException ignored) {
                // (a line that was cut short)
            }
        }
    }
}
