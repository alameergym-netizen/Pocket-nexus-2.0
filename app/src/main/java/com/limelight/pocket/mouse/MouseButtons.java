package com.limelight.pocket.mouse;

import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Which button does what. The real mouse and the finger each have their own, so neither changes
 * with the other; what was never changed is as below.
 */
public final class MouseButtons {
    private static final String KEY = "pocket_amouse_do_";

    private MouseButtons() {
    }

    private static String key(boolean real, MouseButton b, boolean whenHeld) {
        return KEY + (real ? "real_" : "touch_") + b.name().toLowerCase(Locale.ROOT) + (whenHeld ? "_held" : "");
    }

    /** What it does when it is pressed, or once it was held a moment. */
    public static MouseAction get(SharedPreferences prefs, boolean real, MouseButton b, boolean whenHeld) {
        String chosen = prefs.getString(key(real, b, whenHeld), null);
        if (chosen != null) {
            try {
                MouseAction a = MouseAction.valueOf(chosen);
                if (a.can(real)) {
                    return a;
                }
            } catch (IllegalArgumentException ignored) {
                // (one that a newer version has)
            }
        }
        return usual(real, b, whenHeld);
    }

    public static void set(SharedPreferences prefs, boolean real, MouseButton b, boolean whenHeld, MouseAction a) {
        SharedPreferences.Editor e = prefs.edit();
        if (a == usual(real, b, whenHeld)) {
            e.remove(key(real, b, whenHeld));
        }
        else {
            e.putString(key(real, b, whenHeld), a.name());
        }
        e.apply();
    }

    /** How many are not as they came. */
    public static int changed(SharedPreferences prefs, boolean real) {
        int n = 0;
        for (MouseButton b : MouseButton.values()) {
            n += get(prefs, real, b, false) != usual(real, b, false) ? 1 : 0;
            n += get(prefs, real, b, true) != usual(real, b, true) ? 1 : 0;
        }
        return n;
    }

    /** All as they came. */
    public static void reset(SharedPreferences prefs, boolean real) {
        SharedPreferences.Editor e = prefs.edit();
        for (MouseButton b : MouseButton.values()) {
            e.remove(key(real, b, false)).remove(key(real, b, true));
        }
        e.apply();
    }

    static MouseAction usual(boolean real, MouseButton b, boolean whenHeld) {
        return whenHeld ? real ? realHeld(b) : MouseAction.NONE : real ? real(b) : touch(b);
    }

    /** A and B are its two buttons; the rest is what touching the screen is otherwise needed for. */
    private static MouseAction real(MouseButton b) {
        switch (b) {
            case A:
                return MouseAction.CLICK;
            case B:
                return MouseAction.MENU;
            case X:
                return MouseAction.BACK;
            case Y:
                return MouseAction.KEYBOARD;
            case L1:
                return MouseAction.RECENTS;
            case R1:
                return MouseAction.HOME;
            case L3:
                return MouseAction.MIDDLE;
            case R3:
                return MouseAction.GRIP;
            case START:
                return MouseAction.QUICK_PANEL;
            case SELECT:
                return MouseAction.NOTIFICATIONS;
            case M1:
                return MouseAction.COPY;
            case M2:
                return MouseAction.PASTE;
            default:
                return shared(b);
        }
    }

    private static MouseAction realHeld(MouseButton b) {
        switch (b) {
            case L1:
                return MouseAction.LAST_APP;
            case R1:
                return MouseAction.SCREENSHOT;
            case START:
                return MouseAction.POWER;
            case SELECT:
                return MouseAction.HELP;
            case M1:
                return MouseAction.CUT;
            case M2:
                return MouseAction.SELECT_ALL;
            default:
                return MouseAction.NONE;
        }
    }

    /** As the finger always had them; M1 and M2 did nothing before. */
    private static MouseAction touch(MouseButton b) {
        switch (b) {
            case A:
            case R1:
                return MouseAction.CLICK;
            case B:
                return MouseAction.BACK;
            case X:
                return MouseAction.MENU;
            case Y:
                return MouseAction.KEYBOARD;
            case L1:
                return MouseAction.SLOW;
            case M1:
                return MouseAction.RECENTS;
            case M2:
                return MouseAction.HOME;
            default:
                return shared(b);
        }
    }

    private static MouseAction shared(MouseButton b) {
        switch (b) {
            case L2:
                return MouseAction.SLOW;
            case R2:
                return MouseAction.FAST;
            case UP:
                return MouseAction.WHEEL_UP;
            case DOWN:
                return MouseAction.WHEEL_DOWN;
            case LEFT:
                return MouseAction.WHEEL_LEFT;
            case RIGHT:
                return MouseAction.WHEEL_RIGHT;
            default:
                return MouseAction.NONE;
        }
    }
}
