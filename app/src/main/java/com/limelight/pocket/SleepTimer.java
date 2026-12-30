package com.limelight.pocket;

/**
 * The stream menu's sleep timer: how long until the stream ends, and what happens then (just
 * disconnect, or the PC sleeps or shuts down too).
 */
public final class SleepTimer {

    /** The choices, in minutes (0 = off). */
    static final int[] STEPS = {0, 15, 30, 45, 60, 90, 120};

    public static final String THEN_DISCONNECT = "disconnect";
    public static final String THEN_SLEEP = "sleep";
    public static final String THEN_SHUTDOWN = "shutdown";
    static final String[] THEN = {THEN_DISCONNECT, THEN_SLEEP, THEN_SHUTDOWN};
    public static final String KEY_THEN = "pocket_sleep_then";

    // Kept outside the stream's screen: a quality change or a reconnect starts that again
    private static long endsAt;
    private static int minutes;

    private SleepTimer() {
    }

    /** Ends that many minutes from now (elapsedRealtime), 0 = off. */
    public static void set(int inMinutes, long now) {
        minutes = inMinutes;
        endsAt = inMinutes > 0 ? now + inMinutes * 60000L : 0;
    }

    /** Milliseconds left, or -1 when it is off. One that ran out with no stream on is dropped. */
    public static long left(long now) {
        if (endsAt > 0 && now >= endsAt) {
            set(0, now);
        }
        return endsAt > 0 ? endsAt - now : -1;
    }

    /** The choice it was set to (0 = off). */
    public static int minutes() {
        return minutes;
    }

    /** The choice before / after this one, going round. */
    public static int next(int minutes, int direction) {
        int at = 0;
        for (int i = 0; i < STEPS.length; i++) {
            if (STEPS[i] == minutes) {
                at = i;
            }
        }
        return STEPS[(at + (direction < 0 ? STEPS.length - 1 : 1)) % STEPS.length];
    }

    public static String nextThen(String then, int direction) {
        int at = 0;
        for (int i = 0; i < THEN.length; i++) {
            if (THEN[i].equals(then)) {
                at = i;
            }
        }
        return THEN[(at + (direction < 0 ? THEN.length - 1 : 1)) % THEN.length];
    }

    /** The time left as shown: whole minutes, rounded up, never less than one. */
    public static long secondsShown(long leftMs) {
        return Math.max(60, (leftMs + 59999) / 60000 * 60);
    }
}
