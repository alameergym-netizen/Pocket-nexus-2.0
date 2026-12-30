package com.limelight.pocket;

/** How long the battery should last at the pace this session has used it so far. */
public final class BatteryEstimate {

    /** Too early to say before this much play... */
    static final long MIN_MS = 8 * 60000L;
    /** ...or before this much battery was used. */
    static final int MIN_USED = 3;

    private BatteryEstimate() {
    }

    /** Minutes left, or -1 while it can't be told (just started, charging, on mains). */
    public static int minutesLeft(int startPct, int nowPct, long elapsedMs) {
        int used = startPct - nowPct;
        if (startPct < 0 || nowPct <= 0 || used < MIN_USED || elapsedMs < MIN_MS) {
            return -1;
        }
        double perMinute = used / (elapsedMs / 60000.0);
        long left = Math.round(nowPct / perMinute);
        if (left > 30) {
            // A guess: no false precision past half an hour
            left = Math.round(left / 5.0) * 5;
        }
        return (int) Math.min(left, 24 * 60);
    }
}
