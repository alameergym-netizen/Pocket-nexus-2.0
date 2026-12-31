package com.limelight.pocket.keyboard;

import android.content.Context;
import android.content.SharedPreferences;

import com.limelight.pocket.DockMode;

/**
 * How large the keyboard is and where it sits, kept twice: for the handheld's own screen and for a
 * TV. The three sizes have keys of a natural shape, a little wider than tall, like the keyboard a
 * TV brings; its edges can be dragged to any other. All in dp.
 */
public final class KeyboardPlace {
    public static final int SMALL = 0;
    public static final int MEDIUM = 1;
    public static final int LARGE = 2;
    /** Dragged until it suited. */
    public static final int OWN = 3;

    static final int LEFT = 1;
    static final int TOP = 2;
    static final int RIGHT = 4;
    static final int BOTTOM = 8;

    /** What is on the panel is drawn for this size; it grows and shrinks with the panel. */
    static final float DRAWN_W = 465f;
    static final float DRAWN_H = 204f;
    private static final float[][] HANDHELD = {{440f, 190f}, {500f, 214f}, {560f, 234f}};
    /** Seen from the sofa: it leaves more of the picture, and its letters still read well. */
    private static final float[][] TV = {{380f, 164f}, {430f, 186f}, {500f, 214f}};
    static final float LEAST_W = 300f;
    static final float LEAST_H = 140f;
    /** It never takes more of the screen's height than this. */
    static final float MOST = 0.8f;
    /** Room round it at the screen's edges. */
    static final float RIM = 6f;

    /** Whether this is the one for a TV. */
    public final boolean tv;
    /** What the TV may cut off at its edges. */
    private final float safe;
    private int size = MEDIUM;
    private float ownW;
    private float ownH;
    private int dock = KeyboardView.DOCK_CENTER;
    /** Moved this far from its usual spot (up is less than 0). */
    private float x;
    private float y;

    KeyboardPlace(boolean tv, float safe) {
        this.tv = tv;
        this.safe = tv ? safe : 0f;
    }

    /** The one that counts now. */
    public static KeyboardPlace now(Context c) {
        SharedPreferences p = PocketKeyboardService.prefs(c);
        return read(p, DockMode.isDocked(c), DockMode.safeAreaDp(c));
    }

    public static KeyboardPlace read(SharedPreferences p, boolean tv, float safe) {
        KeyboardPlace k = new KeyboardPlace(tv, safe);
        String s = tv ? "_tv" : "";
        k.size = Math.max(SMALL, Math.min(OWN, p.getInt(PocketKeyboardService.KEY_SIZE + s, MEDIUM)));
        k.ownW = p.getFloat(PocketKeyboardService.KEY_WIDTH + s, 0f);
        k.ownH = p.getFloat(PocketKeyboardService.KEY_HEIGHT + s, 0f);
        if (k.size == OWN && (k.ownW <= 0f || k.ownH <= 0f)) {
            k.size = MEDIUM;
        }
        k.dock = Math.max(KeyboardView.DOCK_CENTER, Math.min(KeyboardView.DOCK_RIGHT,
                p.getInt(PocketKeyboardService.KEY_DOCK + s, KeyboardView.DOCK_CENTER)));
        k.x = p.getFloat(PocketKeyboardService.KEY_OFF_X + s, 0f);
        k.y = p.getFloat(PocketKeyboardService.KEY_OFF_Y + s, 0f);
        return k;
    }

    public void save(SharedPreferences.Editor e) {
        String s = tv ? "_tv" : "";
        e.putInt(PocketKeyboardService.KEY_SIZE + s, size);
        e.putInt(PocketKeyboardService.KEY_DOCK + s, dock);
        if (size == OWN) {
            e.putFloat(PocketKeyboardService.KEY_WIDTH + s, ownW).putFloat(PocketKeyboardService.KEY_HEIGHT + s, ownH);
        }
        if (x == 0f && y == 0f) {
            e.remove(PocketKeyboardService.KEY_OFF_X + s).remove(PocketKeyboardService.KEY_OFF_Y + s);
        }
        else {
            e.putFloat(PocketKeyboardService.KEY_OFF_X + s, x).putFloat(PocketKeyboardService.KEY_OFF_Y + s, y);
        }
    }

    public int size() {
        return size;
    }

    /** One of the three sizes. */
    public void size(int one) {
        size = Math.max(SMALL, Math.min(LARGE, one));
    }

    /** As it comes: the middle size, in its usual spot. */
    public void reset() {
        size = MEDIUM;
        dock = KeyboardView.DOCK_CENTER;
        home();
    }

    /** Back to its usual spot. */
    void home() {
        x = 0f;
        y = 0f;
    }

    /** Where it is on its way back there. */
    void at(float x, float y) {
        this.x = x;
        this.y = y;
    }

    float x() {
        return x;
    }

    float y() {
        return y;
    }

    int dock() {
        return dock;
    }

    /** A screen with more room than a handheld's gets a larger one. */
    private static float larger(float screenW, float screenH) {
        return Math.max(1f, Math.min(screenW / 711f, screenH / 400f));
    }

    private static float within(float v, float least, float most) {
        return Math.max(least, Math.min(most, v));
    }

    float width(float screenW, float screenH) {
        float w = size == OWN ? ownW : (tv ? TV : HANDHELD)[size][0] * larger(screenW, screenH);
        float most = screenW - 2 * RIM;
        return within(w, Math.min(LEAST_W, most), most);
    }

    float height(float screenW, float screenH) {
        float h = size == OWN ? ownH : (tv ? TV : HANDHELD)[size][1] * larger(screenW, screenH);
        float most = Math.max(LEAST_H, screenH * MOST);
        return within(h, LEAST_H, most);
    }

    /** How large what is on a panel of this size is drawn: its letters fit the keys, whichever way they are stretched. */
    static float scale(float w, float h) {
        return within(Math.min(w / DRAWN_W, h / DRAWN_H), 0.62f, 2.6f);
    }

    /** Room under the panel at its usual spot. */
    float under() {
        return Math.max(RIM, safe);
    }

    /** Where its left edge is at its usual spot. */
    float homeLeft(float w, float screenW) {
        float side = Math.max(12f, safe);
        switch (dock) {
            case KeyboardView.DOCK_LEFT:
                return Math.min(side, Math.max(0f, screenW - w));
            case KeyboardView.DOCK_RIGHT:
                return Math.max(0f, screenW - w - side);
            default:
                return (screenW - w) / 2f;
        }
    }

    /** Moves it, never off the screen and never lower than its usual spot. */
    void move(float dx, float dy, float screenW, float screenH) {
        float w = width(screenW, screenH);
        float h = height(screenW, screenH);
        float left = homeLeft(w, screenW);
        x = w >= screenW - 2 * RIM ? 0f : within(x + dx, RIM - left, screenW - RIM - w - left);
        y = Math.min(0f, Math.max(y + dy, RIM + h + under() - screenH));
    }

    /** An edge, or a corner (two of them), is dragged by this much: the side across from it stays. */
    void drag(int edges, float dx, float dy, float screenW, float screenH) {
        float w = width(screenW, screenH);
        float h = height(screenW, screenH);
        float left = homeLeft(w, screenW) + x;
        float right = left + w;
        float foot = screenH - under() + y;
        float top = foot - h;
        if ((edges & LEFT) != 0) {
            left = within(left + dx, RIM, Math.max(RIM, right - LEAST_W));
        }
        if ((edges & RIGHT) != 0) {
            right = within(right + dx, Math.min(left + LEAST_W, screenW - RIM), screenW - RIM);
        }
        if ((edges & TOP) != 0) {
            top = within(top + dy, Math.max(RIM, foot - screenH * MOST), foot - LEAST_H);
        }
        if ((edges & BOTTOM) != 0) {
            foot = within(foot + dy, top + LEAST_H, Math.min(screenH - under(), top + screenH * MOST));
        }
        size = OWN;
        ownW = right - left;
        ownH = foot - top;
        x = left - homeLeft(ownW, screenW);
        y = Math.min(0f, foot - (screenH - under()));
    }

    /** Wider and taller by this much, from where it stands. */
    void grow(float dw, float dh, float screenW, float screenH) {
        ownW = width(screenW, screenH) + dw;
        ownH = height(screenW, screenH) + dh;
        size = OWN;
        ownW = width(screenW, screenH);
        ownH = height(screenW, screenH);
        move(0f, 0f, screenW, screenH);
    }
}
