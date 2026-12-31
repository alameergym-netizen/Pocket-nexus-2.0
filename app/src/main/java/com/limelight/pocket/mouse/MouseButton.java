package com.limelight.pocket.mouse;

import android.view.KeyEvent;

/** The handheld's buttons, as far as the mouse for Android uses them. */
public enum MouseButton {
    A("A", KeyEvent.KEYCODE_BUTTON_A),
    B("B", KeyEvent.KEYCODE_BUTTON_B),
    X("X", KeyEvent.KEYCODE_BUTTON_X),
    Y("Y", KeyEvent.KEYCODE_BUTTON_Y),
    L1("L1", KeyEvent.KEYCODE_BUTTON_L1),
    R1("R1", KeyEvent.KEYCODE_BUTTON_R1),
    L2("L2", KeyEvent.KEYCODE_BUTTON_L2),
    R2("R2", KeyEvent.KEYCODE_BUTTON_R2),
    L3("L3", KeyEvent.KEYCODE_BUTTON_THUMBL),
    R3("R3", KeyEvent.KEYCODE_BUTTON_THUMBR),
    START("START", KeyEvent.KEYCODE_BUTTON_START),
    SELECT("SELECT", KeyEvent.KEYCODE_BUTTON_SELECT),
    UP("\u2191", KeyEvent.KEYCODE_DPAD_UP),
    DOWN("\u2193", KeyEvent.KEYCODE_DPAD_DOWN),
    LEFT("\u2190", KeyEvent.KEYCODE_DPAD_LEFT),
    RIGHT("\u2192", KeyEvent.KEYCODE_DPAD_RIGHT),
    /** The two on the back: the handheld calls them C and Z. */
    M1("M1", KeyEvent.KEYCODE_BUTTON_C),
    M2("M2", KeyEvent.KEYCODE_BUTTON_Z);

    /** What is written on it. */
    public final String cap;
    final int code;

    MouseButton(String cap, int code) {
        this.cap = cap;
        this.code = code;
    }

    /** null: it isn't one of them. */
    static MouseButton of(int code) {
        if (code == KeyEvent.KEYCODE_DPAD_CENTER) {
            return A;
        }
        for (MouseButton b : values()) {
            if (b.code == code) {
                return b;
            }
        }
        return null;
    }

    /** One of the D-pad's four. */
    public boolean onPad() {
        return this == UP || this == DOWN || this == LEFT || this == RIGHT;
    }
}
