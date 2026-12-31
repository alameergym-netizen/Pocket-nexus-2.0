package com.limelight.pocket.mouse;

import android.view.KeyEvent;

/** The buttons that switch the mouse on and off from anywhere, held for a moment. */
public final class MouseShortcut {
    public static final int OFF = 0;
    /** Both sticks pressed in: no app or launcher uses it, and few games do. */
    public static final int STICKS = 1;
    public static final int START = 2;
    public static final int SELECT = 3;

    private static final int STICKS_MS = 450;
    /** One button alone is used by games too: it takes longer. */
    private static final int ONE_MS = 900;

    private boolean left;
    private boolean right;
    private boolean start;
    private boolean select;

    static int holdMs(int which) {
        return which == STICKS ? STICKS_MS : ONE_MS;
    }

    /** Whether this button is part of that shortcut. */
    static boolean uses(int which, MouseButton b) {
        switch (b) {
            case L3:
            case R3:
                return which == STICKS;
            case START:
                return which == START;
            case SELECT:
                return which == SELECT;
            default:
                return false;
        }
    }

    /** A button went down or up. */
    void key(int code, boolean down) {
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_THUMBL:
                left = down;
                break;
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
                right = down;
                break;
            case KeyEvent.KEYCODE_BUTTON_START:
                start = down;
                break;
            case KeyEvent.KEYCODE_BUTTON_SELECT:
                select = down;
                break;
            default:
                break;
        }
    }

    /** Whether all of the shortcut's buttons are held now. */
    boolean held(int which) {
        switch (which) {
            case STICKS:
                return left && right;
            case START:
                return start;
            case SELECT:
                return select;
            default:
                return false;
        }
    }

    void forget() {
        left = right = start = select = false;
    }
}
