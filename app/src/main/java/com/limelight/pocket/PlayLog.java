package com.limelight.pocket;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every session played on the handheld (when it ended, how long, which game): what "Your play"
 * draws its week, its totals and the most played games from. Kept as plain lines in the
 * settings, the newest last, at most {@link #MAX} of them.
 */
public final class PlayLog {

    static final String KEY = "pocket_play_log";
    static final int MAX = 600;

    public static final class Session {
        public final long endedAt;
        public final long seconds;
        public final String game;

        public Session(long endedAt, long seconds, String game) {
            this.endedAt = endedAt;
            this.seconds = seconds;
            this.game = game != null ? game : "";
        }
    }

    private PlayLog() {
    }

    /** Played on soon after a pause (the screen off a while): still the same session. */
    static final long JOIN_MS = 15 * 60000L;

    /** Some play that ended now (picked up again soon after, it joins the session before). */
    public static void add(Context c, String game, long seconds) {
        if (seconds <= 0) {
            return;
        }
        String now = PocketPrefs.prefs(c).getString(KEY, "");
        PocketPrefs.prefs(c).edit().putString(KEY, record(now, game, seconds, System.currentTimeMillis(), MAX)).apply();
    }

    /** Seconds played in the last seven days. */
    public static long weekTotal(Context c) {
        return sum(perDay(all(c), System.currentTimeMillis(), 7));
    }

    public static long sum(long[] values) {
        long t = 0;
        for (long v : values) {
            t += v;
        }
        return t;
    }

    public static List<Session> all(Context c) {
        return parse(PocketPrefs.prefs(c).getString(KEY, ""));
    }

    static String line(Session s) {
        return s.endedAt + "\t" + s.seconds + "\t" + s.game.replace('\t', ' ').replace('\n', ' ');
    }

    /**
     * The log with this play in it: the same game again soon after its last session makes that
     * session longer, anything else is a new one. The oldest go past max.
     */
    static String record(String log, String game, long seconds, long now, int max) {
        List<Session> all = parse(log);
        String name = game != null ? game : "";
        Session last = all.isEmpty() ? null : all.get(all.size() - 1);
        if (last != null && last.game.equals(name) && now >= last.endedAt && now - last.endedAt < JOIN_MS) {
            all.set(all.size() - 1, new Session(now, last.seconds + seconds, last.game));
        }
        else {
            all.add(new Session(now, seconds, name));
        }
        while (all.size() > max) {
            all.remove(0);
        }
        StringBuilder b = new StringBuilder();
        for (Session one : all) {
            if (b.length() > 0) {
                b.append('\n');
            }
            b.append(line(one));
        }
        return b.toString();
    }

    static List<Session> parse(String log) {
        List<Session> out = new ArrayList<>();
        if (log == null || log.isEmpty()) {
            return out;
        }
        for (String l : log.split("\n")) {
            String[] f = l.split("\t", 3);
            if (f.length < 3) {
                continue;
            }
            try {
                out.add(new Session(Long.parseLong(f[0]), Long.parseLong(f[1]), f[2]));
            } catch (NumberFormatException ignored) {
                // A broken line is skipped, never the whole log
            }
        }
        return out;
    }

    /** The start of the day `back` days before the one holding `now` (local time). */
    static long dayStart(long now, int back) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.DAY_OF_YEAR, -back);
        return cal.getTimeInMillis();
    }

    /** Seconds played on each of the last `days` days, the oldest first and today last. */
    public static long[] perDay(List<Session> sessions, long now, int days) {
        long[] out = new long[days];
        long[] starts = new long[days + 1];
        for (int i = 0; i < days; i++) {
            starts[i] = dayStart(now, days - 1 - i);
        }
        starts[days] = dayStart(now, -1);
        for (Session s : sessions) {
            for (int i = 0; i < days; i++) {
                if (s.endedAt >= starts[i] && s.endedAt < starts[i + 1]) {
                    out[i] += s.seconds;
                    break;
                }
            }
        }
        return out;
    }

    public static long total(List<Session> sessions) {
        long t = 0;
        for (Session s : sessions) {
            t += s.seconds;
        }
        return t;
    }

    public static long longest(List<Session> sessions) {
        long t = 0;
        for (Session s : sessions) {
            t = Math.max(t, s.seconds);
        }
        return t;
    }

    /** The games played most (name and seconds), the most first, at most n. */
    public static List<Map.Entry<String, Long>> top(List<Session> sessions, int n) {
        Map<String, Long> by = new LinkedHashMap<>();
        for (Session s : sessions) {
            String k = s.game.isEmpty() ? "?" : s.game;
            Long had = by.get(k);
            by.put(k, (had != null ? had : 0L) + s.seconds);
        }
        List<Map.Entry<String, Long>> out = new ArrayList<>(by.entrySet());
        Collections.sort(out, (a, b) -> Long.compare(b.getValue(), a.getValue()));
        return out.size() > n ? new ArrayList<>(out.subList(0, n)) : out;
    }

    /** Days in a row (ending today or yesterday) with some play. */
    public static int streak(List<Session> sessions, long now) {
        long[] days = perDay(sessions, now, 60);
        int i = days.length - 1;
        if (days[i] == 0) {
            // Not yet today: the run up to yesterday still counts
            i--;
        }
        int run = 0;
        while (i >= 0 && days[i] > 0) {
            run++;
            i--;
        }
        return run;
    }
}
