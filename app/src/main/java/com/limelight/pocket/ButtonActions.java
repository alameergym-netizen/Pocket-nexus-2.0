package com.limelight.pocket;

import android.content.Context;
import android.content.SharedPreferences;

import com.limelight.R;

/**
 * What each special button does while streaming, per gesture (tap / double press / hold),
 * plus the eight slots of the radial menu.
 */
public final class ButtonActions {
    private ButtonActions() {}

    public static final int BUTTON_BACK = 0;
    public static final int BUTTON_HOME = 1;
    /** M1: the button assigned as the menu button (any key: M1, M2, a remapped one...). */
    public static final int BUTTON_MENU = 2;
    /** M2: a second assignable button. */
    public static final int BUTTON_M2 = 3;
    public static final int BUTTON_COUNT = 4;

    public static final int GESTURE_TAP = 0;
    public static final int GESTURE_DOUBLE = 1;
    public static final int GESTURE_HOLD = 2;

    public static final int RADIAL_SLOTS = 8;
    /** The radial menu has pages of eight slices; L1 / R1 turn them. */
    public static final int RADIAL_PAGES = 3;

    private static final String[] BUTTON_KEYS = {"back", "home", "menu", "m2"};
    private static final String[] GESTURE_KEYS = {"tap", "double", "hold"};

    private static final PocketAction[][] DEFAULTS = {
            // Back, as Artemis Pocket had it: tap = Xbox Guide, double = quick menu, hold = radial menu
            {PocketAction.GUIDE, PocketAction.QUICK_MENU, PocketAction.RADIAL},
            // Home: a real Xbox Guide button (tap and long press both reach the PC as they are)
            {PocketAction.GUIDE, PocketAction.NONE, PocketAction.GUIDE},
            // M1 (the menu button): quick menu / radial
            {PocketAction.QUICK_MENU, PocketAction.NONE, PocketAction.RADIAL},
            // M2: a screenshot on the PC; set it to any controller button to use it as a paddle
            {PocketAction.SCREENSHOT, PocketAction.NONE, PocketAction.NONE},
    };

    private static final PocketAction[] RADIAL_DEFAULTS = {
            PocketAction.GUIDE,
            PocketAction.GAME_BAR,
            PocketAction.SCREENSHOT,
            PocketAction.ALT_TAB,
            PocketAction.ESC,
            PocketAction.TASK_MANAGER,
            // The PC keyboard you tap on the screen (Esc, Ctrl, Alt, F-keys...)
            PocketAction.TOUCH_KEYBOARD,
            PocketAction.KEYBOARD,
            // Page 2, the game: close it from the top, full screen right, the Steam overlay below
            PocketAction.ALT_F4,
            PocketAction.QUICK_SAVE,
            PocketAction.ALT_ENTER,
            PocketAction.QUICK_LOAD,
            PocketAction.STEAM_OVERLAY,
            PocketAction.ENTER,
            PocketAction.TASK_VIEW,
            PocketAction.EXPLORER,
            // Page 3, media and the PC: play / pause on top, tracks left and right, volume between
            PocketAction.PLAY_PAUSE,
            PocketAction.VOLUME_UP,
            PocketAction.NEXT_TRACK,
            PocketAction.VOLUME_DOWN,
            PocketAction.MUTE,
            PocketAction.RECORD,
            PocketAction.PREV_TRACK,
            PocketAction.DESKTOP,
    };

    public static int buttonLabel(int button) {
        switch (button) {
            case BUTTON_BACK: return R.string.pocket_button_back;
            case BUTTON_HOME: return R.string.pocket_button_home;
            case BUTTON_M2: return R.string.pocket_button_m2;
            default: return R.string.pocket_button_menu;
        }
    }

    public static int gestureLabel(int gesture) {
        switch (gesture) {
            case GESTURE_TAP: return R.string.pocket_gesture_tap;
            case GESTURE_DOUBLE: return R.string.pocket_gesture_double;
            default: return R.string.pocket_gesture_hold;
        }
    }

    private static String key(int button, int gesture) {
        return "pocket_btn_" + BUTTON_KEYS[button] + "_" + GESTURE_KEYS[gesture];
    }

    public static PocketAction get(Context context, int button, int gesture) {
        SharedPreferences prefs = PocketPrefs.prefs(context);
        String stored = prefs.getString(key(button, gesture), null);
        PocketAction fallback = DEFAULTS[button][gesture];
        if (stored == null && button == BUTTON_HOME && gesture == GESTURE_HOLD
                && CocoonLink.isHomeAppCached(context)) {
            // With Cocoon as the Home app: tap Home is the Xbox button, hold it to go back to Cocoon
            fallback = PocketAction.ANDROID_HOME;
        }
        return PocketAction.fromId(stored, fallback);
    }

    public static void set(Context context, int button, int gesture, PocketAction action) {
        PocketPrefs.prefs(context).edit().putString(key(button, gesture), action.id).apply();
    }

    public static PocketAction getRadial(Context context, int slot) {
        if (slot < 0 || slot >= RADIAL_DEFAULTS.length) {
            return PocketAction.NONE;
        }
        return PocketAction.fromId(PocketPrefs.prefs(context).getString("pocket_radial_" + slot, null),
                RADIAL_DEFAULTS[slot]);
    }

    public static void setRadial(Context context, int slot, PocketAction action) {
        PocketPrefs.prefs(context).edit().putString("pocket_radial_" + slot, action.id).apply();
    }

    /** What a slice does unless it was changed (page by page: slot 8 is page 2's top). */
    static PocketAction defaultRadial(int slot) {
        return slot >= 0 && slot < RADIAL_DEFAULTS.length ? RADIAL_DEFAULTS[slot] : PocketAction.NONE;
    }

    /** One page of the radial menu: its eight slices. */
    public static PocketAction[] radialPage(Context context, int page) {
        PocketAction[] out = new PocketAction[RADIAL_SLOTS];
        for (int i = 0; i < RADIAL_SLOTS; i++) {
            out[i] = getRadial(context, page * RADIAL_SLOTS + i);
        }
        return out;
    }

    /** Which pages have something on them (the first always counts). */
    public static boolean[] radialPagesUsed(Context context) {
        boolean[] used = new boolean[RADIAL_PAGES];
        used[0] = true;
        for (int p = 1; p < RADIAL_PAGES; p++) {
            for (PocketAction a : radialPage(context, p)) {
                used[p] |= a != PocketAction.NONE;
            }
        }
        return used;
    }

    /** The page L1 (-1) or R1 (+1) turns to, round the pages, past empty ones; from if none. */
    public static int nextRadialPage(int from, int direction, boolean[] used) {
        int n = used.length;
        for (int step = 1; step < n; step++) {
            int p = ((from + direction * step) % n + n) % n;
            if (used[p]) {
                return p;
            }
        }
        return from;
    }

    /** How long a hold takes: quick, normal (as before), relaxed. */
    public static final int[] HOLD_TIMES = {300, 420, 600};
    /** The ring's size in percent: small, normal, large. */
    public static final int[] RING_SIZES = {85, 100, 110};
    private static final String KEY_HOLD_MS = "pocket_btn_hold_ms";
    private static final String KEY_RING_SIZE = "pocket_radial_size";
    private static final String KEY_OPEN_LAST = "pocket_radial_open_last";
    private static final String KEY_LAST_PAGE = "pocket_radial_last_page";
    private static final String KEY_SPIN = "pocket_radial_spin";

    /** How a page turns: 0 = the wheel (three chambers), 1 = quick (one). */
    public static int radialSpinChoice(Context context) {
        int choice = PocketPrefs.prefs(context).getInt(KEY_SPIN, 0);
        return choice == 1 ? 1 : 0;
    }

    public static void setRadialSpinChoice(Context context, int index) {
        PocketPrefs.prefs(context).edit().putInt(KEY_SPIN, index == 1 ? 1 : 0).apply();
    }

    /** Where value is in values, or fallback. */
    static int indexIn(int[] values, int value, int fallback) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == value) {
                return i;
            }
        }
        return fallback;
    }

    public static int holdChoice(Context context) {
        return indexIn(HOLD_TIMES, PocketPrefs.prefs(context).getInt(KEY_HOLD_MS, HOLD_TIMES[1]), 1);
    }

    public static void setHoldChoice(Context context, int index) {
        PocketPrefs.prefs(context).edit().putInt(KEY_HOLD_MS, HOLD_TIMES[index]).apply();
    }

    public static long holdMs(Context context) {
        return HOLD_TIMES[holdChoice(context)];
    }

    public static int ringSizeChoice(Context context) {
        return indexIn(RING_SIZES, PocketPrefs.prefs(context).getInt(KEY_RING_SIZE, RING_SIZES[1]), 1);
    }

    public static void setRingSizeChoice(Context context, int index) {
        PocketPrefs.prefs(context).edit().putInt(KEY_RING_SIZE, RING_SIZES[index]).apply();
    }

    public static float ringScale(Context context) {
        return RING_SIZES[ringSizeChoice(context)] / 100f;
    }

    /** Off: it always opens on Quick. On: where it was left. */
    public static boolean radialOpensOnLastPage(Context context) {
        return PocketPrefs.prefs(context).getBoolean(KEY_OPEN_LAST, false);
    }

    public static void setRadialOpensOnLastPage(Context context, boolean on) {
        PocketPrefs.prefs(context).edit().putBoolean(KEY_OPEN_LAST, on).apply();
    }

    public static int lastRadialPage(Context context) {
        int page = PocketPrefs.prefs(context).getInt(KEY_LAST_PAGE, 0);
        return page >= 0 && page < RADIAL_PAGES ? page : 0;
    }

    public static void rememberRadialPage(Context context, int page) {
        PocketPrefs.prefs(context).edit().putInt(KEY_LAST_PAGE, page).apply();
    }

    public static int radialPageName(int page) {
        switch (page) {
            case 1: return R.string.pocket_radial_page_game;
            case 2: return R.string.pocket_radial_page_media;
            default: return R.string.pocket_radial_page_quick;
        }
    }

    // ---- On the home screens (not streaming) ------------------------------------------------

    /** What M1 / M2 do on the home screen and in the library. */
    public static final String LAUNCHER_SETTINGS = "settings";
    public static final String LAUNCHER_QUICK_RESUME = "quick";
    public static final String LAUNCHER_RESUME_LAST = "last";
    public static final String LAUNCHER_NONE = "none";
    public static final String[] LAUNCHER_ACTIONS = {LAUNCHER_SETTINGS, LAUNCHER_QUICK_RESUME,
            LAUNCHER_RESUME_LAST, LAUNCHER_NONE};

    public static int launcherLabel(String action) {
        switch (action) {
            case LAUNCHER_QUICK_RESUME: return R.string.pocket_launcher_quick;
            case LAUNCHER_RESUME_LAST: return R.string.pocket_launcher_last;
            case LAUNCHER_NONE: return R.string.pocket_act_none;
            default: return R.string.pocket_launcher_settings;
        }
    }

    /** M1 opens the settings there by default (as before), M2 Quick Resume. */
    public static String getLauncher(Context context, int button) {
        String def = button == BUTTON_M2 ? LAUNCHER_QUICK_RESUME : LAUNCHER_SETTINGS;
        String v = PocketPrefs.prefs(context).getString("pocket_launcher_" + BUTTON_KEYS[button], def);
        for (String a : LAUNCHER_ACTIONS) {
            if (a.equals(v)) {
                return a;
            }
        }
        return def;
    }

    public static void setLauncher(Context context, int button, String action) {
        PocketPrefs.prefs(context).edit().putString("pocket_launcher_" + BUTTON_KEYS[button], action).apply();
    }

    // ---- Macros -------------------------------------------------------------------------------

    public static final int MACRO_SLOTS = 4;

    public static Macro getMacro(Context context, int slot) {
        return Macro.parse(PocketPrefs.prefs(context).getString("pocket_macro_" + slot, null));
    }

    public static void setMacro(Context context, int slot, Macro macro) {
        if (macro == null || macro.isEmpty()) {
            PocketPrefs.prefs(context).edit().remove("pocket_macro_" + slot).apply();
        }
        else {
            PocketPrefs.prefs(context).edit().putString("pocket_macro_" + slot, macro.encode()).apply();
        }
    }

    /** True if any gesture of the Home button does something (needs the accessibility service). */
    public static boolean homeIsUsed(Context context) {
        for (int g = 0; g < 3; g++) {
            PocketAction a = get(context, BUTTON_HOME, g);
            if (a != PocketAction.NONE && a != PocketAction.ANDROID_HOME && a != PocketAction.DEFAULT) {
                return true;
            }
        }
        return false;
    }
}
