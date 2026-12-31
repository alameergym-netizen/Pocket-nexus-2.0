package com.limelight.pocket.keyboard;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Guesses the word being typed, or the next one: from the word lists, from what tends to follow the
 * word before, and most of all from what you type yourself. It sees past a slip (a wrong, missing
 * or swapped letter), a missing apostrophe or hamza, and what Arabic writes onto a word (the, and,
 * with, for). All on the handheld. It only ever offers; nothing is changed by itself.
 */
final class Suggester {

    /** Where the lists are read from. */
    interface Files {
        InputStream open(String name) throws IOException;
    }

    static final int MOST = 3;

    /** What Arabic writes onto the word that follows, the longest first. */
    private static final String[] ONTO = {
            "\u0648\u0627\u0644", "\u0628\u0627\u0644", "\u0641\u0627\u0644", "\u0643\u0627\u0644",
            "\u0647\u0627\u0644", "\u0639\u0627\u0644", "\u0644\u0644", "\u0627\u0644",
            "\u0648", "\u0641", "\u0628", "\u0644", "\u0643", "\u0633"};
    /** After a word nothing is known of. */
    private static final String[] ENGLISH_ANY = {"and", "the", "to"};
    private static final String[] ARABIC_ANY = {"\u0641\u064A", "\u0645\u0646", "\u0639\u0644\u0649"};

    private static final String[] MAIL = {"gmail.com", "hotmail.com", "outlook.com", "icloud.com", "yahoo.com", "live.com"};
    private static final String[] SITES = {"com", "net", "org", "io", "gg", "sa", "jo"};

    final LearnedWords learned = new LearnedWords();
    private volatile Lexicon english;
    private volatile Lexicon arabic;
    private volatile Map<String, String[]> emoji;

    /** Reads the lists (some hundredths of a second: not on the thread that draws). */
    void read(Files files) throws IOException {
        Lexicon en = lexicon(files, "en.txt", "en_next.txt");
        Lexicon ar = lexicon(files, "ar.txt", "ar_next.txt");
        Map<String, String[]> signs = new HashMap<>();
        try (BufferedReader in = reader(files, "emoji_words.txt")) {
            String line;
            while ((line = in.readLine()) != null) {
                int colon = line.indexOf(": ");
                if (colon > 0 && line.charAt(0) != '#') {
                    for (String word : line.substring(0, colon).split(" ")) {
                        signs.put(Words.fold(word), line.substring(colon + 2).trim().split(" "));
                    }
                }
            }
        }
        emoji = signs;
        arabic = ar;
        english = en;
    }

    private static BufferedReader reader(Files files, String name) throws IOException {
        return new BufferedReader(new InputStreamReader(files.open(name), StandardCharsets.UTF_8), 16384);
    }

    private static Lexicon lexicon(Files files, String words, String next) throws IOException {
        Lexicon book = new Lexicon();
        try (BufferedReader in = reader(files, words)) {
            book.read(in);
        }
        try (BufferedReader in = reader(files, next)) {
            book.readNext(in);
        }
        return book;
    }

    boolean ready() {
        return english != null;
    }

    /** The best so far, the best first. */
    private static final class Best {
        final String[] text = new String[MOST + 1];
        final float[] score = new float[MOST + 1];
        int size;

        void offer(String word, float s) {
            for (int i = 0; i < size; i++) {
                if (text[i].equals(word)) {
                    if (score[i] >= s) {
                        return;
                    }
                    for (int j = i; j < size - 1; j++) {
                        text[j] = text[j + 1];
                        score[j] = score[j + 1];
                    }
                    size--;
                    break;
                }
            }
            int at = size;
            while (at > 0 && score[at - 1] < s) {
                at--;
            }
            if (at >= MOST) {
                return;
            }
            for (int i = Math.min(size, MOST - 1); i > at; i--) {
                text[i] = text[i - 1];
                score[i] = score[i - 1];
            }
            text[at] = word;
            score[at] = s;
            size = Math.min(MOST, size + 1);
        }
    }

    /**
     * What could come at the cursor: the rest of the word, or the next one.
     *
     * @param before   what stands before the cursor
     * @param language the keyboard's ("ar" or "en"): for the next word, when none is begun
     * @param capital  the next word begins with a big letter
     */
    List<Suggestion> suggest(CharSequence before, String language, boolean capital) {
        List<Suggestion> out = new ArrayList<>(MOST);
        if (!ready()) {
            return out;
        }
        Words.Place at = Words.at(before);
        if (!at.free) {
            return out;
        }
        if (at.typed.isEmpty()) {
            next(at, "ar".equals(language), capital, before, out);
        }
        else {
            finish(at, out);
        }
        return out;
    }

    // ---- The word being typed ----------------------------------------------------------------

    private void finish(Words.Place at, List<Suggestion> out) {
        String typed = at.typed;
        String p = Words.fold(typed);
        if (p.isEmpty()) {
            return;
        }
        boolean ar = Words.arabic(typed);
        Lexicon book = ar ? arabic : english;
        Best best = new Best();
        Map<String, Float> follows = follows(book, at);
        boolean yours = learned.count(typed) >= LearnedWords.YOURS;
        boolean right = yours || book.spells(typed);
        for (Lexicon.Word w : book.words) {
            if (!w.folded.startsWith(p)) {
                continue;
            }
            float s = w.weight - 0.06f * (w.folded.length() - p.length()) + learned.bonus(w.text);
            if (w.folded.length() == p.length()) {
                if (yours) {
                    continue; // (that is how you write it)
                }
                // The same word, with what was left out: dont, i, a hamza
                s += right ? 1.5f : ar ? 2.5f : 6f;
            }
            Float more = follows.get(w.text);
            offer(best, w.text, typed, more != null ? s + more : s);
        }
        for (String mine : learned.beginning(p)) {
            if (!book.spells(mine)) {
                Float more = follows.get(mine);
                offer(best, mine, typed, -4.6f + learned.bonus(mine) + (more != null ? more : 0f));
            }
        }
        for (Map.Entry<String, Float> e : follows.entrySet()) {
            // Several words that belong together (dead redemption)
            if (e.getKey().indexOf(' ') > 0 && Words.fold(e.getKey()).startsWith(p)) {
                offer(best, e.getKey(), typed, -6f + e.getValue());
            }
        }
        boolean known = right || book.knows(p);
        if (ar) {
            written(book, typed, p, !known, best);
        }
        for (int i = 0; i < best.size; i++) {
            out.add(Suggestion.word(best.text[i], typed));
        }
        if (best.size < MOST && p.length() >= 3 && !known) {
            // Not enough goes on like this: a letter may be wrong
            Best near = new Best();
            for (Lexicon.Word w : book.words) {
                float far = w.folded.length() >= p.length() - 1 ? Words.slip(p, w.folded) : 0f;
                if (far > 0f) {
                    offer(near, w.text, typed, w.weight - far - 0.15f * Math.abs(w.folded.length() - p.length()));
                }
            }
            for (int i = 0; i < near.size && out.size() < MOST; i++) {
                boolean there = false;
                for (Suggestion s : out) {
                    there |= s.text.equals(near.text[i]);
                }
                if (!there) {
                    out.add(Suggestion.word(near.text[i], typed));
                }
            }
        }
        String[] signs = emoji.get(p);
        if (signs != null) {
            if (out.size() == MOST) {
                out.remove(MOST - 1);
            }
            out.add(Suggestion.emoji(signs[0], typed));
        }
    }

    private static void offer(Best best, String word, String typed, float score) {
        String shown = Words.dress(word, typed, false);
        if (!shown.equals(typed)) {
            best.offer(shown, score);
        }
    }

    /** How much likelier the words are that tend to follow the one before. */
    private Map<String, Float> follows(Lexicon book, Words.Place at) {
        Map<String, Float> more = new HashMap<>();
        if (at.last.isEmpty()) {
            return more;
        }
        String[] after = book.after(at.second, at.last);
        for (int i = after.length - 1; i >= 0; i--) {
            more.put(after[i], Math.max(2f, 4.5f - 0.3f * i));
        }
        List<String> yours = learned.after(at.last);
        for (int i = Math.min(yours.size(), 6) - 1; i >= 0; i--) {
            more.put(yours.get(i), 5.5f - 0.4f * i);
        }
        return more;
    }

    /**
     * Arabic writes the, and, with, for onto the word: they stay, the word after them is finished.
     * single: the ones of one letter too (not when what is typed is a word as it is).
     */
    private void written(Lexicon book, String typed, String p, boolean single, Best best) {
        for (String onto : ONTO) {
            int n = onto.length();
            if (!p.startsWith(onto) || p.length() - n < (n == 1 ? 2 : 1) || (n == 1 && !single)) {
                continue;
            }
            String rest = p.substring(n);
            char one = onto.charAt(0);
            boolean article = n > 1;
            boolean noun = article || one == '\u0628' || one == '\u0644' || one == '\u0643';
            boolean verb = !article && one == '\u0633';
            for (Lexicon.Word w : book.words) {
                if (!w.folded.startsWith(rest) || (noun && !w.noun)
                        || (verb && (w.noun || w.folded.length() < 4 || "\u064A\u062A\u0646\u0627".indexOf(w.folded.charAt(0)) < 0))) {
                    continue;
                }
                float s = w.weight - 0.06f * (w.folded.length() - rest.length()) - (article ? 0.9f : 2.2f);
                offer(best, onto + w.text, typed, s);
            }
        }
    }

    // ---- The next word -----------------------------------------------------------------------

    private void next(Words.Place at, boolean ar, boolean capital, CharSequence before, List<Suggestion> out) {
        Lexicon book = ar ? arabic : english;
        List<String> found = new ArrayList<>();
        if (!at.last.isEmpty()) {
            for (String word : learned.after(at.last)) {
                add(found, word, ar);
            }
        }
        for (String word : at.opens ? book.openings() : book.after(at.second, at.last)) {
            add(found, word, ar);
        }
        if (!at.opens) {
            for (String word : ar ? ARABIC_ANY : ENGLISH_ANY) {
                if (!word.equals(at.last)) {
                    add(found, word, ar);
                }
            }
        }
        // A word that has an emoji, just finished: it comes last
        String[] signs = at.last.isEmpty() || before.charAt(before.length() - 1) != ' ' ? null : emoji.get(Words.fold(at.last));
        int most = signs != null ? MOST - 1 : MOST;
        for (int i = 0; i < Math.min(most, found.size()); i++) {
            out.add(Suggestion.word(Words.dress(found.get(i), "", capital && !ar), ""));
        }
        if (signs != null) {
            out.add(Suggestion.emoji(signs[0], ""));
        }
    }

    private static void add(List<String> found, String word, boolean ar) {
        if (Words.arabic(word) == ar && !found.contains(word)) {
            found.add(word);
        }
    }

    // ---- What you type ------------------------------------------------------------------------

    /** A word is typed to its end (a space, a mark or Enter comes next): it is learned. */
    void finished(CharSequence before) {
        Words.Place at = Words.at(before);
        if (at.free && !at.typed.isEmpty()) {
            learned.finished(at.last, plain(at.typed, at.opens));
        }
    }

    /** A suggestion was taken: it is a word you use. */
    void picked(CharSequence before, String word) {
        Words.Place at = Words.at(before);
        learned.finished(at.last, plain(word, at.opens));
    }

    /** It was taken by mistake. */
    void unpicked(CharSequence before, String word) {
        Words.Place at = Words.at(before);
        learned.unsaid(at.last, plain(word, at.opens));
    }

    /** Without the big letter a sentence gave it (a name keeps its own). */
    private String plain(String word, boolean opens) {
        if (!opens || word.length() < 2 || !Character.isUpperCase(word.charAt(0)) || Character.isUpperCase(word.charAt(1))) {
            return word;
        }
        String small = Character.toLowerCase(word.charAt(0)) + word.substring(1);
        return ready() && english.spells(word) && !english.spells(small) ? word : small;
    }

    // ---- What the app offers -----------------------------------------------------------------

    /** The app's own names that go with what is typed: first those that begin with it, then those with a word that does. */
    static List<Suggestion> names(List<String> names, CharSequence before) {
        List<Suggestion> out = new ArrayList<>(MOST);
        String typed = Words.fold(before.toString().trim());
        if (typed.isEmpty()) {
            return out;
        }
        for (int pass = 0; pass < 2; pass++) {
            for (String name : names) {
                String folded = Words.fold(name);
                boolean fits = pass == 0 ? folded.startsWith(typed) : !folded.startsWith(typed) && folded.contains(" " + typed);
                if (fits && out.size() < MOST && !folded.equals(typed)) {
                    out.add(Suggestion.app(name));
                }
            }
        }
        return out;
    }

    // ---- Addresses ---------------------------------------------------------------------------

    /** The end of an e-mail address. */
    static List<Suggestion> mail(CharSequence before) {
        List<Suggestion> out = new ArrayList<>(MOST);
        String chunk = Words.chunk(before);
        int sign = chunk.indexOf('@');
        if (chunk.isEmpty() || sign == 0) {
            return out;
        }
        String typed = sign < 0 ? "" : chunk.substring(sign + 1);
        for (String place : MAIL) {
            if (out.size() < MOST && place.startsWith(typed) && !place.equals(typed)) {
                out.add(sign < 0 ? Suggestion.piece("@" + place, 0) : Suggestion.piece(place, typed.length()));
            }
        }
        return out;
    }

    /** The beginning or the end of a web address. */
    static List<Suggestion> site(CharSequence before) {
        List<Suggestion> out = new ArrayList<>(MOST);
        String chunk = Words.chunk(before);
        if (chunk.isEmpty()) {
            out.add(Suggestion.piece("www.", 0));
            out.add(Suggestion.piece("https://", 0));
            return out;
        }
        int slashes = chunk.indexOf("//");
        String host = slashes < 0 ? chunk : chunk.substring(slashes + 2);
        if (host.startsWith("www.")) {
            host = host.substring(4);
        }
        if (host.isEmpty() || host.indexOf('/') >= 0 || host.endsWith(":")) {
            return out;
        }
        int dot = host.lastIndexOf('.');
        String typed = host.substring(dot + 1);
        for (String end : SITES) {
            if (out.size() == MOST) {
                break;
            }
            if (dot < 0) {
                out.add(Suggestion.piece("." + end, 0));
            }
            else if (end.startsWith(typed) && !end.equals(typed)) {
                out.add(Suggestion.piece(end, typed.length()));
            }
        }
        return out;
    }
}
