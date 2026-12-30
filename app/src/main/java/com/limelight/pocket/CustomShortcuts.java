package com.limelight.pocket;

import android.content.Context;

import com.limelight.R;
import com.limelight.pocket.ui.StreamMenuView;

import java.util.ArrayList;
import java.util.List;

/**
 * Shortcuts people put together themselves: four of them, each some keys held (Ctrl, Shift,
 * Alt, Win) and one key pressed, sent to the PC from a radial slice or a button.
 */
public final class CustomShortcuts {
    private CustomShortcuts() {}

    public static final int COUNT = 4;

    static final short CTRL = 0xA2;
    static final short SHIFT = 0xA0;
    static final short ALT = 0xA4;
    static final short WIN = 0x5B;

    /** The keys held, as offered: none, one, a pair, or Ctrl + Shift + Alt. */
    static final short[][] HELD = {
            {}, {CTRL}, {SHIFT}, {ALT}, {WIN},
            {CTRL, SHIFT}, {CTRL, ALT}, {ALT, SHIFT}, {WIN, SHIFT}, {WIN, CTRL}, {CTRL, SHIFT, ALT},
    };

    /** The key pressed (its Windows key code), and its name, in the order they are offered. */
    static final short[] KEYS;
    static final String[] KEY_NAMES;

    static {
        List<Short> codes = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (int f = 1; f <= 12; f++) {
            codes.add((short) (0x6F + f));
            names.add("F" + f);
        }
        for (char c = 'A'; c <= 'Z'; c++) {
            codes.add((short) c);
            names.add(String.valueOf(c));
        }
        for (char c = '0'; c <= '9'; c++) {
            codes.add((short) c);
            names.add(String.valueOf(c));
        }
        int[] more = {0x1B, 0x09, 0x0D, 0x20, 0x08, 0x2E, 0x2D, 0x24, 0x23, 0x21, 0x22,
                0x26, 0x28, 0x25, 0x27, 0x2C, 0x13, 0xC0, 0xBD, 0xBB, 0xDB, 0xDD, 0xBA, 0xDE, 0xBC, 0xBE, 0xBF, 0xDC};
        String[] moreNames = {"Esc", "Tab", "Enter", "Space", "Backspace", "Delete", "Insert", "Home", "End",
                "Page Up", "Page Down", "\u2191", "\u2193", "\u2190", "\u2192", "PrtSc", "Pause",
                "`", "-", "=", "[", "]", ";", "'", ",", ".", "/", "\\"};
        for (int i = 0; i < more.length; i++) {
            codes.add((short) more[i]);
            names.add(moreNames[i]);
        }
        KEYS = new short[codes.size()];
        KEY_NAMES = names.toArray(new String[0]);
        for (int i = 0; i < KEYS.length; i++) {
            KEYS[i] = codes.get(i);
        }
    }

    private static String prefKey(int n) {
        return "pocket_shortcut_" + n;
    }

    /** Shortcut n's keys, held ones first (empty when it isn't set). */
    public static short[] keys(Context context, int n) {
        return decode(PocketPrefs.prefs(context).getString(prefKey(n), null));
    }

    static void set(Context context, int n, short[] keys) {
        PocketPrefs.prefs(context).edit().putString(prefKey(n), encode(keys)).apply();
    }

    static String encode(short[] keys) {
        StringBuilder out = new StringBuilder();
        for (short key : keys) {
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(key & 0xFFFF);
        }
        return out.toString();
    }

    static short[] decode(String stored) {
        if (stored == null || stored.trim().isEmpty()) {
            return new short[0];
        }
        String[] parts = stored.split(",");
        if (parts.length > 6) {
            return new short[0];
        }
        short[] out = new short[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) {
                int code = Integer.parseInt(parts[i].trim());
                if (code <= 0 || code > 0xFE) {
                    return new short[0];
                }
                out[i] = (short) code;
            }
        } catch (NumberFormatException e) {
            return new short[0];
        }
        return out;
    }

    static String name(short code) {
        switch (code) {
            case CTRL: return "Ctrl";
            case SHIFT: return "Shift";
            case ALT: return "Alt";
            case WIN: return "Win";
            default:
                for (int i = 0; i < KEYS.length; i++) {
                    if (KEYS[i] == code) {
                        return KEY_NAMES[i];
                    }
                }
                return "0x" + Integer.toHexString(code & 0xFFFF).toUpperCase(java.util.Locale.ROOT);
        }
    }

    /** "Ctrl + Shift + M", or "" for none. */
    public static String describe(short[] keys) {
        StringBuilder out = new StringBuilder();
        for (short key : keys) {
            if (out.length() > 0) {
                out.append(" + ");
            }
            out.append(name(key));
        }
        return out.toString();
    }

    static short[] with(short[] held, short key) {
        short[] out = new short[held.length + 1];
        System.arraycopy(held, 0, out, 0, held.length);
        out[held.length] = key;
        return out;
    }

    /** Puts shortcut n together on the console panel: the keys held, then the key pressed. */
    public static void build(final ConsoleActivity activity, final int n, final Runnable done) {
        List<StreamMenuView.Item> held = new ArrayList<>();
        for (final short[] mods : HELD) {
            String title = mods.length == 0 ? activity.getString(R.string.pocket_shortcut_no_held)
                    : describe(mods) + " +";
            held.add(StreamMenuView.Item.submenu(title, () -> {
                List<StreamMenuView.Item> keys = new ArrayList<>();
                for (final short key : KEYS) {
                    final short[] combo = with(mods, key);
                    keys.add(StreamMenuView.Item.action(describe(combo), () -> {
                        set(activity, n, combo);
                        activity.hideConsolePanel();
                        PocketSounds.play(activity, PocketSounds.TOGGLE_ON);
                        if (done != null) {
                            done.run();
                        }
                    }));
                }
                activity.pushConsolePage(activity.getString(R.string.pocket_shortcut_pick_key), keys);
            }));
        }
        if (keys(activity, n).length > 0) {
            held.add(StreamMenuView.Item.action(activity.getString(R.string.pocket_shortcut_clear), () -> {
                set(activity, n, new short[0]);
                activity.hideConsolePanel();
                PocketSounds.play(activity, PocketSounds.TOGGLE_OFF);
                if (done != null) {
                    done.run();
                }
            }));
        }
        PocketSounds.play(activity, PocketSounds.OPEN);
        String now = describe(keys(activity, n));
        activity.showConsolePanel(activity.getString(R.string.pocket_shortcut_n, n + 1),
                now.isEmpty() ? activity.getString(R.string.pocket_shortcut_pick_held)
                        : now + "  \u00b7  " + activity.getString(R.string.pocket_shortcut_pick_held),
                null, held);
    }
}
