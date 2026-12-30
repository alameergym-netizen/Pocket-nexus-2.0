package com.limelight.pocket;

/** The handheld's Wi-Fi in words a player can use: its band and how strong it is. */
public final class WifiSignal {

    /** At this level the stream starts to stutter and drop. */
    static final int WEAK_DBM = -75;

    private WifiSignal() {
    }

    /** False when the system gives no real level. */
    static boolean known(int rssi) {
        return rssi < 0 && rssi > -127;
    }

    /** 0 to 100: -90 dBm is as good as nothing, -50 dBm and better is full. */
    public static int percent(int rssi) {
        return Math.max(0, Math.min(100, Math.round((rssi + 90) * 100f / 40f)));
    }

    public static boolean weak(int rssi) {
        return known(rssi) && rssi <= WEAK_DBM;
    }

    /** "2.4 GHz", "5 GHz", "6 GHz", or null when it isn't known. */
    public static String band(int mhz) {
        if (mhz >= 2400 && mhz < 2500) {
            return "2.4 GHz";
        }
        if (mhz >= 4900 && mhz < 5925) {
            return "5 GHz";
        }
        if (mhz >= 5925 && mhz < 7200) {
            return "6 GHz";
        }
        return null;
    }
}
