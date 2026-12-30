package com.limelight.pocket.video;

import android.content.Context;
import android.content.SharedPreferences;

import com.limelight.R;
import com.limelight.pocket.PocketPrefs;

import java.util.Arrays;

/**
 * How the stream's picture is shown on the handheld: sharpness, colour, contrast, dark areas and
 * warmth, each a few steps around 0 (= as the PC sent it). One for every game, or a game's own.
 * Never changes; every change gives a new one.
 */
public final class Picture {

    public static final int SHARPNESS = 0;
    public static final int COLOUR = 1;
    public static final int CONTRAST = 2;
    public static final int SHADOWS = 3;
    public static final int WARMTH = 4;
    public static final int COUNT = 5;

    private static final int[] MIN = {0, -4, -3, 0, -3};
    private static final int[] MAX = {5, 5, 3, 5, 5};

    public static final Picture OFF = new Picture(new int[]{0, 0, 0, 0, 0});

    /** The looks in one choice, the first is "off". */
    private static final Picture[] PRESETS = {
            OFF,
            new Picture(new int[]{3, 0, 0, 0, 0}),
            new Picture(new int[]{2, 2, 1, 0, 0}),
            new Picture(new int[]{2, 1, 0, 3, 0}),
            new Picture(new int[]{1, 0, 0, 0, 4}),
    };
    public static final int[] PRESET_NAMES = {R.string.pocket_pic_off, R.string.pocket_pic_sharp,
            R.string.pocket_pic_vivid, R.string.pocket_pic_dark, R.string.pocket_pic_night};

    static final String KEY = "pocket_picture";

    private final int[] values;

    private Picture(int[] values) {
        this.values = values;
    }

    public static Picture preset(int index) {
        return PRESETS[index];
    }

    public int get(int what) {
        return values[what];
    }

    /** One step up or down, stopping at the ends. */
    public Picture step(int what, int direction) {
        int[] v = values.clone();
        v[what] = clamp(what, v[what] + (direction < 0 ? -1 : 1));
        return new Picture(v);
    }

    private static int clamp(int what, int value) {
        return Math.max(MIN[what], Math.min(MAX[what], value));
    }

    /** Nothing to do: the stream can go straight to the screen. */
    public boolean isOff() {
        return equals(OFF);
    }

    /** Which preset this is, or -1 when it was set by hand. */
    public int presetIndex() {
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i].equals(this)) {
                return i;
            }
        }
        return -1;
    }

    public int nameRes() {
        int i = presetIndex();
        return i >= 0 ? PRESET_NAMES[i] : R.string.pocket_value_custom;
    }

    /** The preset before / after this one, going round (from a custom one: the first look). */
    public Picture nextPreset(int direction) {
        int at = presetIndex();
        if (at < 0) {
            return PRESETS[direction < 0 ? PRESETS.length - 1 : 1];
        }
        return PRESETS[(at + (direction < 0 ? PRESETS.length - 1 : 1)) % PRESETS.length];
    }

    // ---- What the shader is told ---------------------------------------------------------

    float sharp() {
        return values[SHARPNESS] / 5f;
    }

    float saturation() {
        return 1f + values[COLOUR] * 0.1f;
    }

    /** How far towards an S curve (or, below 0, away from it). */
    float contrast() {
        return values[CONTRAST] * 0.15f;
    }

    float lift() {
        return values[SHADOWS] * 0.3f;
    }

    /** Red, green and blue gains: less blue the warmer it is, less red the cooler. */
    float[] tint() {
        int w = values[WARMTH];
        return w >= 0 ? new float[]{1f, 1f - 0.02f * w, 1f - 0.07f * w}
                : new float[]{1f + 0.05f * w, 1f + 0.015f * w, 1f};
    }

    // ---- Kept ----------------------------------------------------------------------------

    @Override
    public String toString() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < COUNT; i++) {
            b.append(i > 0 ? "," : "").append(values[i]);
        }
        return b.toString();
    }

    /** From toString(); anything odd in it counts as off, values past the ends stop there. */
    static Picture parse(String text) {
        String[] f = text != null ? text.split(",") : new String[0];
        if (f.length != COUNT) {
            return OFF;
        }
        int[] v = new int[COUNT];
        try {
            for (int i = 0; i < COUNT; i++) {
                v[i] = clamp(i, Integer.parseInt(f[i].trim()));
            }
        } catch (NumberFormatException e) {
            return OFF;
        }
        return new Picture(v);
    }

    private static String key(String uuid, int game) {
        return uuid == null || game == 0 ? KEY : KEY + "_" + uuid + "_" + game;
    }

    /** True when the game keeps its own picture. */
    public static boolean own(Context c, String uuid, int game) {
        return !KEY.equals(key(uuid, game)) && PocketPrefs.prefs(c).contains(key(uuid, game));
    }

    /** The game's own picture, else the one for every game. */
    public static Picture load(Context c, String uuid, int game) {
        SharedPreferences p = PocketPrefs.prefs(c);
        return parse(p.getString(own(c, uuid, game) ? key(uuid, game) : KEY, null));
    }

    /** Kept for this game only, or for every game (then the game has none of its own). */
    public void save(Context c, String uuid, int game, boolean own) {
        SharedPreferences.Editor e = PocketPrefs.prefs(c).edit();
        String key = key(uuid, game);
        if (own) {
            e.putString(key, toString());
        }
        else {
            if (!KEY.equals(key)) {
                e.remove(key);
            }
            e.putString(KEY, toString());
        }
        e.apply();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Picture && Arrays.equals(values, ((Picture) o).values);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(values);
    }
}
