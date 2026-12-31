package com.limelight.pocket.mouse;

/**
 * Where a finger that scrolls a page goes: it takes hold near the pointer, with room ahead of it,
 * and is told when it has run out of screen (to let go and take hold again). It keeps away from
 * the screen's edges, which Android keeps for its own gestures.
 */
final class PageDrag {
    static final float SIDE = 0.08f;
    static final float TOP = 0.12f;
    static final float BOTTOM = 0.1f;
    /** It has at least this share of the screen to go before it has to take hold again. */
    static final float ROOM = 0.42f;

    float x;
    float y;
    private float left;
    private float right;
    private float top;
    private float bottom;

    /** Takes hold near the pointer; vx, vy: the way it will go. */
    void begin(float px, float py, float vx, float vy, float w, float h) {
        left = SIDE * w;
        right = w - left;
        top = TOP * h;
        bottom = h - BOTTOM * h;
        x = place(px, vx, left, right, ROOM * w);
        y = place(py, vy, top, bottom, ROOM * h);
    }

    private static float place(float p, float v, float min, float max, float room) {
        if (v > 0f) {
            max -= room;
        }
        else if (v < 0f) {
            min += room;
        }
        return Math.max(min, Math.min(max, p));
    }

    /** It moves on; true when it has run out of screen. */
    boolean step(float vx, float vy, float seconds) {
        x += vx * seconds;
        y += vy * seconds;
        boolean out = x < left || x > right || y < top || y > bottom;
        x = Math.max(left, Math.min(right, x));
        y = Math.max(top, Math.min(bottom, y));
        return out;
    }
}
