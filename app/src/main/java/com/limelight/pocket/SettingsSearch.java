package com.limelight.pocket;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Finding a setting by what it does, in English or Arabic. Plain text matching, no Android in it:
 * every word typed has to be in a setting's title, its help or its section (the start of a word
 * is enough), and the words people use for the same thing count too.
 */
final class SettingsSearch {

    /** A setting, and where it is. */
    static final class Entry {
        final int tab;
        /** Its place among the rows of its category. */
        final int row;
        final String title;
        final String help;
        final String section;
        final String fold;
        final String icon;

        Entry(int tab, int row, String title, String help, String section, String fold, String icon) {
            this.tab = tab;
            this.row = row;
            this.title = title;
            this.help = help;
            this.section = section;
            this.fold = fold;
            this.icon = icon;
        }
    }

    private SettingsSearch() {
    }

    /** Words for the same thing: any word of a line finds the settings that have another of it. */
    private static final String[][] SAME = {
            {"theme", "themes", "style", "look", "ثيم", "ثيمات", "شكل", "مظهر", "تصميم"},
            {"color", "colour", "accent", "لون", "الوان"},
            {"background", "backdrop", "wallpaper", "خلفيه"},
            {"glass", "blur", "frost", "frosted", "transparent", "قلاس", "زجاج", "بلور", "بلر", "فروست", "شفاف", "شفافيه"},
            {"selection", "select", "highlight", "focus", "تحديد", "اختيار"},
            {"animation", "animations", "motion", "انيميشن", "حركه", "حركات"},
            {"boot", "intro", "startup", "بوت", "اقلاع", "انترو", "بدايه"},
            {"font", "typeface", "text", "خط", "خطوط"},
            {"size", "scale", "bigger", "smaller", "حجم", "مقاس"},
            {"keyboard", "keys", "typing", "كيبورد", "لوحه", "كتابه"},
            {"mouse", "cursor", "pointer", "ماوس", "فاره", "موس"},
            {"trackpad", "touchpad", "touch", "تراكباد", "لمس", "تتش"},
            {"sound", "sounds", "audio", "volume", "صوت", "اصوات", "ساوند"},
            {"equalizer", "eq", "bass", "treble", "بيس", "اكوالايزر"},
            {"microphone", "mic", "مايك", "مايكروفون"},
            {"music", "موسيقى", "موسيقي", "اغاني"},
            {"battery", "power", "بطاريه", "شحن"},
            {"heat", "thermal", "hot", "حراره", "سخونه"},
            {"resolution", "1080p", "720p", "دقه", "ريزولوشن"},
            {"quality", "picture", "جوده", "صوره"},
            {"fps", "frame", "frames", "refresh", "فريم", "فريمات", "اطارات"},
            {"bitrate", "mbps", "بتريت", "بيتريت"},
            {"latency", "delay", "lag", "pacing", "تاخير", "لاق", "تقطيع"},
            {"brightness", "display", "screen", "سطوع", "اضاءه", "شاشه"},
            {"hdr", "اتشديار"},
            {"gyro", "motion", "tilt", "جايرو"},
            {"rumble", "vibration", "haptics", "haptic", "اهتزاز", "فايبريشن"},
            {"radial", "ring", "wheel", "رديال", "راديال", "ريديل", "عجله"},
            {"button", "buttons", "remap", "زر", "ازرار", "ازره"},
            {"stick", "sticks", "deadzone", "analog", "انالوق", "عصا"},
            {"controller", "gamepad", "كنترولر", "يد", "تحكم"},
            {"macro", "macros", "shortcut", "shortcuts", "ماكرو", "اختصار", "اختصارات"},
            {"notification", "notifications", "اشعار", "اشعارات"},
            {"overlay", "performance", "hud", "stats", "اداء", "بيرفورمنس"},
            {"break", "timer", "reminder", "sleep", "راحه", "تذكير", "مؤقت"},
            {"wifi", "wi", "network", "connection", "internet", "واي", "وايفاي", "شبكه", "اتصال", "نت"},
            {"usb", "cable", "tethering", "كيبل", "سلك", "يواسبي"},
            {"pc", "computer", "بي", "كمبيوتر", "جهاز"},
            {"update", "updates", "version", "تحديث", "تحديثات", "نسخه"},
            {"backup", "restore", "profile", "profiles", "باك", "نسخ", "استعاده", "بروفايل"},
            {"storage", "cache", "clear", "تخزين", "مساحه", "كاش"},
            {"language", "لغه", "عربي"},
            {"library", "games", "layout", "sort", "مكتبه", "العاب", "لعبه", "ترتيب"},
            {"art", "cover", "covers", "logo", "logos", "غلاف", "اغلفه", "شعار"},
            {"steam", "account", "ستيم", "حساب"},
            {"cocoon", "launcher", "home", "كاكون", "كوكون", "رييسيه"},
            {"lossless", "lsfg", "generation", "توليد", "لوسليس"},
            {"reset", "default", "defaults", "اعاده", "ضبط", "افتراضي"},
            {"tv", "dock", "docked", "تلفزيون", "تلفاز"},
    };
    private static Map<String, List<String>> same;

    private static synchronized Map<String, List<String>> same() {
        if (same == null) {
            same = new HashMap<>();
            for (String[] line : SAME) {
                List<String> words = new ArrayList<>();
                for (String w : line) {
                    words.add(plain(w));
                }
                for (String w : words) {
                    List<String> had = same.get(w);
                    if (had == null) {
                        same.put(w, words);
                    }
                    else {
                        // A word of two lines ("motion") means both
                        List<String> both = new ArrayList<>(had);
                        both.addAll(words);
                        same.put(w, both);
                    }
                }
            }
        }
        return same;
    }

    /** Lower case, one way of writing each Arabic letter, no vowel marks. */
    static String plain(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        String low = s.toLowerCase(Locale.ROOT);
        for (int i = 0; i < low.length(); i++) {
            char c = low.charAt(i);
            if (c >= '\u064B' && c <= '\u0652' || c == '\u0640') {
                continue; // harakat, tatweel
            }
            switch (c) {
                case '\u0623':
                case '\u0625':
                case '\u0622':
                    c = '\u0627';
                    break;
                case '\u0629':
                    c = '\u0647';
                    break;
                case '\u0649':
                    c = '\u064A';
                    break;
                default:
                    break;
            }
            out.append(c);
        }
        return out.toString();
    }

    static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        String p = plain(s);
        int from = -1;
        for (int i = 0; i <= p.length(); i++) {
            boolean letter = i < p.length() && Character.isLetterOrDigit(p.charAt(i));
            if (letter && from < 0) {
                from = i;
            }
            else if (!letter && from >= 0) {
                out.add(p.substring(from, i));
                from = -1;
            }
        }
        return out;
    }

    /** The ways a typed word may be written in a setting: itself, and what means the same. */
    private static List<String> ways(String word) {
        List<String> out = new ArrayList<>();
        out.add(word);
        String bare = word;
        // "al-" in front ("the") doesn't change what is looked for
        if (word.length() > 4 && word.startsWith("\u0627\u0644")) {
            bare = word.substring(2);
            out.add(bare);
        }
        Map<String, List<String>> all = same();
        List<String> others = all.get(bare);
        if (others == null) {
            others = all.get(word);
        }
        if (others == null && bare.length() >= 3) {
            // Still typing it, or its plural
            for (Map.Entry<String, List<String>> e : all.entrySet()) {
                if (e.getKey().startsWith(bare)) {
                    others = e.getValue();
                    break;
                }
            }
        }
        if (others != null) {
            out.addAll(others);
        }
        return out;
    }

    private static int score(List<String> field, List<String> ways, int whole, int start) {
        int best = 0;
        for (int i = 0; i < ways.size(); i++) {
            String way = ways.get(i);
            // What was typed counts for more than a word that means the same
            int own = i == 0 ? 2 : 0;
            for (String word : field) {
                if (word.equals(way)) {
                    best = Math.max(best, whole + own);
                }
                else if (way.length() >= 2 && word.startsWith(way)) {
                    best = Math.max(best, start + own);
                }
            }
        }
        return best;
    }

    /** How well a setting answers the words (0: it doesn't). */
    static int match(Entry e, List<String> typed) {
        if (typed.isEmpty()) {
            return 0;
        }
        List<String> title = words(e.title);
        List<String> help = words(e.help);
        List<String> place = words((e.section != null ? e.section : "") + " " + (e.fold != null ? e.fold : ""));
        int sum = 0;
        for (String word : typed) {
            List<String> ways = ways(word);
            int best = Math.max(score(title, ways, 24, 18), Math.max(score(place, ways, 9, 7), score(help, ways, 6, 4)));
            if (best == 0) {
                return 0;
            }
            sum += best;
        }
        // Among equals: the ones out in the open, then the short titles
        return sum * 100 + (e.fold == null ? 30 : 0) + Math.max(0, 20 - title.size());
    }

    /** The settings that answer, best first. */
    static List<Entry> find(String query, List<Entry> all) {
        final List<String> typed = words(query);
        final List<Entry> out = new ArrayList<>();
        final Map<Entry, Integer> scores = new HashMap<>();
        for (Entry e : all) {
            int s = match(e, typed);
            if (s > 0) {
                out.add(e);
                scores.put(e, s);
            }
        }
        Collections.sort(out, (a, b) -> Integer.compare(scores.get(b), scores.get(a)));
        return out;
    }
}
