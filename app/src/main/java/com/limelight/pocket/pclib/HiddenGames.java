package com.limelight.pocket.pclib;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import java.util.HashSet;
import java.util.Set;

/** PC games hidden on the handheld (each PC its own list): they leave the row, and wait under Hidden. */
public final class HiddenGames {

    private HiddenGames() {
    }

    private static String key(String uuid) {
        return "pocket_pclib_hidden_" + uuid;
    }

    @SuppressWarnings("deprecation")
    private static SharedPreferences prefs(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c);
    }

    /** The hidden games' keys (a copy). */
    public static Set<String> get(Context c, String uuid) {
        return new HashSet<>(prefs(c).getStringSet(key(uuid), new HashSet<String>()));
    }

    public static boolean isHidden(Context c, String uuid, PcGame g) {
        return get(c, uuid).contains(g.key());
    }

    public static void set(Context c, String uuid, PcGame g, boolean hidden) {
        Set<String> all = get(c, uuid);
        if (hidden) {
            all.add(g.key());
        }
        else {
            all.remove(g.key());
        }
        prefs(c).edit().putStringSet(key(uuid), all).apply();
    }
}
