package com.limelight.pocket;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The games pinned to the start screen: any game of any PC, in the order they were pinned (and
 * moved). Each pin keeps the game's and its PC's names, so it still shows (and can wake its PC
 * and start) before that PC's game list is known again.
 */
public final class PinnedGames {

    public static final String KEY = "pocket_pins";
    /** The start screen holds this many at most. */
    public static final int MAX = 24;

    /** One pinned game. */
    public static final class Pin {
        public final String uuid;
        public final int appId;
        public final String name;
        public final String pcName;

        public Pin(String uuid, int appId, String name, String pcName) {
            this.uuid = uuid;
            this.appId = appId;
            this.name = name != null ? name : "";
            this.pcName = pcName != null ? pcName : "";
        }

        boolean is(String uuid, int appId) {
            return this.appId == appId && this.uuid.equalsIgnoreCase(uuid);
        }
    }

    private PinnedGames() {
    }

    public static synchronized List<Pin> list(Context context) {
        return decode(PocketPrefs.prefs(context).getString(KEY, null));
    }

    public static boolean isPinned(Context context, String uuid, int appId) {
        return indexOf(list(context), uuid, appId) >= 0;
    }

    /** Pins it at the end of the row. False when it already is, or the row is full. */
    public static synchronized boolean pin(Context context, String uuid, int appId, String name, String pcName) {
        if (uuid == null) {
            return false;
        }
        List<Pin> pins = list(context);
        if (indexOf(pins, uuid, appId) >= 0 || pins.size() >= MAX) {
            return false;
        }
        pins.add(new Pin(uuid, appId, name, pcName));
        save(context, pins);
        return true;
    }

    public static synchronized void unpin(Context context, String uuid, int appId) {
        List<Pin> pins = list(context);
        int at = indexOf(pins, uuid, appId);
        if (at >= 0) {
            pins.remove(at);
            save(context, pins);
        }
    }

    /** Moves it one place along the row (-1 earlier, +1 later); its new place, or -1. */
    public static synchronized int move(Context context, String uuid, int appId, int direction) {
        List<Pin> pins = list(context);
        int at = indexOf(pins, uuid, appId);
        int to = at + Integer.signum(direction);
        if (at < 0 || to < 0 || to >= pins.size()) {
            return -1;
        }
        Collections.swap(pins, at, to);
        save(context, pins);
        return to;
    }

    /** The game's or the PC's name changed: the pin shows the new one. */
    public static synchronized void rename(Context context, String uuid, int appId, String name, String pcName) {
        List<Pin> pins = list(context);
        int at = indexOf(pins, uuid, appId);
        if (at < 0) {
            return;
        }
        Pin old = pins.get(at);
        String n = name != null && !name.isEmpty() ? name : old.name;
        String p = pcName != null && !pcName.isEmpty() ? pcName : old.pcName;
        if (n.equals(old.name) && p.equals(old.pcName)) {
            return;
        }
        pins.set(at, new Pin(old.uuid, old.appId, n, p));
        save(context, pins);
    }

    /** A PC was removed: its pins go too. */
    public static synchronized void forgetPc(Context context, String uuid) {
        List<Pin> pins = list(context);
        List<Pin> keep = new ArrayList<>();
        for (Pin p : pins) {
            if (!p.uuid.equalsIgnoreCase(uuid)) {
                keep.add(p);
            }
        }
        if (keep.size() != pins.size()) {
            save(context, keep);
        }
    }

    static int indexOf(List<Pin> pins, String uuid, int appId) {
        if (uuid == null) {
            return -1;
        }
        for (int i = 0; i < pins.size(); i++) {
            if (pins.get(i).is(uuid, appId)) {
                return i;
            }
        }
        return -1;
    }

    private static void save(Context context, List<Pin> pins) {
        PocketPrefs.prefs(context).edit().putString(KEY, encode(pins)).apply();
    }

    static String encode(List<Pin> pins) {
        JSONArray out = new JSONArray();
        for (Pin p : pins) {
            try {
                out.put(new JSONObject().put("u", p.uuid).put("i", p.appId).put("n", p.name).put("p", p.pcName));
            } catch (JSONException ignored) {
            }
        }
        return out.toString();
    }

    /** What was saved (a damaged entry is skipped, a pin twice is kept once). */
    static List<Pin> decode(String saved) {
        List<Pin> pins = new ArrayList<>();
        if (saved == null || saved.isEmpty()) {
            return pins;
        }
        try {
            JSONArray in = new JSONArray(saved);
            for (int i = 0; i < in.length() && pins.size() < MAX; i++) {
                JSONObject o = in.optJSONObject(i);
                if (o == null || o.optString("u", "").isEmpty() || !o.has("i")) {
                    continue;
                }
                Pin p = new Pin(o.optString("u"), o.optInt("i"), o.optString("n", ""), o.optString("p", ""));
                if (indexOf(pins, p.uuid, p.appId) < 0) {
                    pins.add(p);
                }
            }
        } catch (JSONException e) {
            return new ArrayList<>();
        }
        return pins;
    }
}
