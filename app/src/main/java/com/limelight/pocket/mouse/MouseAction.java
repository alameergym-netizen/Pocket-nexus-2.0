package com.limelight.pocket.mouse;

import android.os.Build;

import com.limelight.R;

import java.util.ArrayList;
import java.util.List;

/** What a button can do while the mouse for Android is on. */
public enum MouseAction {
    NONE(R.string.pocket_ma_none, "NONE", 0, 0, 0, 0),

    // ---- The mouse itself
    CLICK(R.string.pocket_ma_click, "MOUSE", 1, Is.HELD, 0, 0),
    MENU(R.string.pocket_ma_menu, "POINTER", 1, Is.HELD, 0, 0),
    MIDDLE(R.string.pocket_ma_middle, "TARGET", 1, Is.HELD | Is.REAL, 0, 0),
    DOUBLE(R.string.pocket_ma_double, "REPEAT", 1, 0, 0, 0),
    GRIP(R.string.pocket_ma_grip, "LAYERS", 1, 0, 0, 0),
    WHEEL_UP(R.string.pocket_ma_wheel_up, "ARROW_UP", 1, Is.HELD, 0, 0),
    WHEEL_DOWN(R.string.pocket_ma_wheel_down, "ARROW_DOWN", 1, Is.HELD, 0, 0),
    WHEEL_LEFT(R.string.pocket_ma_wheel_left, "ARROW_LEFT", 1, Is.HELD, 0, 0),
    WHEEL_RIGHT(R.string.pocket_ma_wheel_right, "ARROW_RIGHT", 1, Is.HELD, 0, 0),
    SLOW(R.string.pocket_ma_slow, "SPEED", 1, Is.HELD, 0, 0),
    FAST(R.string.pocket_ma_fast, "BOLT", 1, Is.HELD, 0, 0),

    // ---- What Android has buttons and gestures for
    BACK(R.string.pocket_ma_back, "UNDO", 2, 0, 0, 0),
    FORWARD(R.string.pocket_ma_forward, "ARROW_RIGHT", 2, Is.REAL, 0, 0),
    HOME(R.string.pocket_ma_home, "HOME", 2, 0, 0, 0),
    RECENTS(R.string.pocket_ma_recents, "TASK_VIEW", 2, 0, 0, 0),
    LAST_APP(R.string.pocket_ma_last_app, "ALT_TAB", 2, 0, 0, 0),
    KEYBOARD(R.string.pocket_ma_keyboard, "KEYBOARD", 2, 0, 0, 0),
    NOTIFICATIONS(R.string.pocket_ma_notifications, "BELL", 2, 0, 0, 0),
    QUICK_PANEL(R.string.pocket_ma_quick_panel, "SLIDERS", 2, 0, 0, 0),
    SCREENSHOT(R.string.pocket_ma_screenshot, "SCREENSHOT", 2, 0, 0, 0),
    SPLIT(R.string.pocket_ma_split, "VIEW", 2, 0, 0, 0),
    LOCK(R.string.pocket_ma_lock, "MOON", 2, 0, 0, 0),
    POWER(R.string.pocket_ma_power, "RESTART", 2, 0, 0, 0),

    // ---- Sound
    VOLUME_UP(R.string.pocket_ma_volume_up, "VOLUME_UP", 3, Is.REPEATS, 0, 0),
    VOLUME_DOWN(R.string.pocket_ma_volume_down, "VOLUME_DOWN", 3, Is.REPEATS, 0, 0),
    MUTE(R.string.pocket_ma_mute, "MUTE", 3, 0, 0, 0),
    PLAY_PAUSE(R.string.pocket_ma_play, "PLAY_PAUSE", 3, 0, 0, 0),
    NEXT_TRACK(R.string.pocket_ma_next, "NEXT_TRACK", 3, 0, 0, 0),
    PREV_TRACK(R.string.pocket_ma_previous, "PREV_TRACK", 3, 0, 0, 0),

    // ---- Keys of a keyboard: only the real mouse brings one
    COPY(R.string.pocket_ma_copy, "COPY", 4, Is.REAL, Uhid.CTRL, Uhid.KEY_C),
    PASTE(R.string.pocket_ma_paste, "PASTE", 4, Is.REAL, Uhid.CTRL, Uhid.KEY_V),
    CUT(R.string.pocket_ma_cut, "CLIPBOARD", 4, Is.REAL, Uhid.CTRL, Uhid.KEY_X),
    SELECT_ALL(R.string.pocket_ma_select_all, "TEXT", 4, Is.REAL, Uhid.CTRL, Uhid.KEY_A),
    UNDO(R.string.pocket_ma_undo, "UNDO", 4, Is.REAL, Uhid.CTRL, Uhid.KEY_Z),
    ENTER(R.string.pocket_ma_enter, "ENTER", 4, Is.REAL, 0, Uhid.KEY_ENTER),
    ESCAPE(R.string.pocket_ma_escape, "ESC", 4, Is.REAL, 0, Uhid.KEY_ESC),
    TAB(R.string.pocket_ma_tab, "NEXT", 4, Is.REAL, 0, Uhid.KEY_TAB),
    SPACE(R.string.pocket_ma_space, "MINIMIZE", 4, Is.REAL, 0, Uhid.KEY_SPACE),
    DELETE(R.string.pocket_ma_delete, "TRASH", 4, Is.REAL | Is.REPEATS, 0, Uhid.KEY_BACKSPACE),
    KEY_UP(R.string.pocket_ma_key_up, "ARROW_UP", 4, Is.REAL | Is.REPEATS, 0, Uhid.KEY_UP),
    KEY_DOWN(R.string.pocket_ma_key_down, "ARROW_DOWN", 4, Is.REAL | Is.REPEATS, 0, Uhid.KEY_DOWN),
    KEY_LEFT(R.string.pocket_ma_key_left, "ARROW_LEFT", 4, Is.REAL | Is.REPEATS, 0, Uhid.KEY_LEFT),
    KEY_RIGHT(R.string.pocket_ma_key_right, "ARROW_RIGHT", 4, Is.REAL | Is.REPEATS, 0, Uhid.KEY_RIGHT),
    PAGE_UP(R.string.pocket_ma_page_up, "ARROW_UP", 4, Is.REAL | Is.REPEATS, 0, Uhid.KEY_PAGE_UP),
    PAGE_DOWN(R.string.pocket_ma_page_down, "ARROW_DOWN", 4, Is.REAL | Is.REPEATS, 0, Uhid.KEY_PAGE_DOWN),

    // ---- This mouse
    HELP(R.string.pocket_ma_help, "INFO", 5, 0, 0, 0),
    SWAP(R.string.pocket_ma_swap, "SWAP", 5, 0, 0, 0),
    OFF(R.string.pocket_ma_off, "QUIT", 5, 0, 0, 0);

    /** (an enum's own constants are not there yet while its values are made) */
    private static final class Is {
        /** Does something for as long as the button is down. */
        static final int HELD = 1;
        /** Again and again while the button is down. */
        static final int REPEATS = 2;
        /** Only the real mouse can. */
        static final int REAL = 4;
    }

    /** The groups they are shown in. */
    public static final int[] GROUPS = {0, R.string.pocket_ma_group_mouse, R.string.pocket_ma_group_android,
            R.string.pocket_ma_group_sound, R.string.pocket_ma_group_keys, R.string.pocket_ma_group_own};

    public final int label;
    public final String icon;
    public final int group;
    final int modifiers;
    final int key;
    private final int is;

    MouseAction(int label, String icon, int group, int is, int modifiers, int key) {
        this.label = label;
        this.icon = icon;
        this.group = group;
        this.is = is;
        this.modifiers = modifiers;
        this.key = key;
    }

    /** Whether it lasts for as long as the button is down (so there is nothing left for holding it). */
    public boolean whileDown() {
        return (is & Is.HELD) != 0;
    }

    boolean repeats() {
        return (is & Is.REPEATS) != 0;
    }

    /** Whether this kind of mouse can do it on this Android. */
    boolean can(boolean real) {
        if (!real && (is & Is.REAL) != 0) {
            return false;
        }
        return this != SCREENSHOT && this != LOCK || Build.VERSION.SDK_INT >= Build.VERSION_CODES.P;
    }

    /** What it is called: a finger taps where a mouse clicks. */
    public int label(boolean real) {
        if (!real) {
            switch (this) {
                case CLICK:
                    return R.string.pocket_ma_tap;
                case MENU:
                    return R.string.pocket_ma_press;
                case DOUBLE:
                    return R.string.pocket_ma_double_tap;
                case GRIP:
                    return R.string.pocket_ma_grip_finger;
                case WHEEL_UP:
                    return R.string.pocket_ma_scroll_up;
                case WHEEL_DOWN:
                    return R.string.pocket_ma_scroll_down;
                case WHEEL_LEFT:
                    return R.string.pocket_ma_scroll_left;
                case WHEEL_RIGHT:
                    return R.string.pocket_ma_scroll_right;
                default:
                    break;
            }
        }
        return label;
    }

    /** What can be chosen for a button; whenHeld: for when it is held a moment. */
    public static List<MouseAction> choices(boolean real, boolean whenHeld) {
        List<MouseAction> all = new ArrayList<>();
        for (MouseAction a : values()) {
            if (a.can(real) && !(whenHeld && a.whileDown())) {
                all.add(a);
            }
        }
        return all;
    }
}
