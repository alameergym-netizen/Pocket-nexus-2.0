package com.limelight.binding.input;

/**
 * A stick's push turned into smooth movement. A stick reports in steps, so the speed is eased
 * over a few thousandths of a second; held all the way over it picks up speed after a moment (to
 * cross a big screen); and the part of a pixel left over stays for the next step, so slow and
 * diagonal movement never steps either. Plain arithmetic, so the tests can check it.
 */
public final class StickMotion {
    /** A small dead zone, so a stick at rest never makes the pointer creep. */
    static final float DEADZONE = 0.08f;
    /** Pushed this far, the stick is held all the way over (few sticks quite reach 1). */
    public static final float EDGE = 0.95f;
    /** How closely the speed follows the stick (seconds to get most of the way there). */
    static final float EASE_S = 0.008f;
    /** Held all the way over this long, it starts to pick up speed... */
    static final float RUN_AFTER_S = 0.3f;
    /** ...growing for this long... */
    static final float RUN_GROW_S = 0.5f;
    /** ...to this many times as fast. */
    static final float RUN_MOST = 1.7f;
    /** Slower than this (pixels a second) with the stick at rest is standing still. */
    private static final float STILL = 2f;

    private float toX;
    private float toY;
    private boolean edge;
    private float edgeFor;
    private float vx;
    private float vy;
    private float restX;
    private float restY;

    /** How far the stick is pushed (0..1, its length), as a share of full speed (0..1). */
    public static float share(float length) {
        if (length <= DEADZONE) {
            return 0f;
        }
        float t = Math.min(1f, (length - DEADZONE) / (1f - DEADZONE));
        // Mostly a square, for precision near the centre, with a little straight part so the
        // first push already moves
        return 0.2f * t + 0.8f * t * t;
    }

    /** Aims it by where a stick is (-1..1 each way); full: the speed with it all the way over. */
    public void steer(float x, float y, float full, boolean runs) {
        float length = (float) Math.sqrt(x * x + y * y);
        float share = share(length);
        if (share <= 0f) {
            aim(0f, 0f, false);
            return;
        }
        aim(x / length * share * full, y / length * share * full, runs && length >= EDGE);
    }

    /** The speed the stick asks for (pixels a second); edge: it is held all the way over. */
    public void aim(float x, float y, boolean edge) {
        toX = x;
        toY = y;
        this.edge = edge;
    }

    /** At rest: nothing moves until the stick is pushed again. */
    public boolean still() {
        return toX == 0f && toY == 0f && vx == 0f && vy == 0f;
    }

    public void stop() {
        aim(0f, 0f, false);
        vx = vy = restX = restY = edgeFor = 0f;
    }

    /** How many times the normal speed, after being held all the way over this long. */
    static float run(float seconds) {
        float t = Math.max(0f, Math.min(1f, (seconds - RUN_AFTER_S) / RUN_GROW_S));
        return 1f + (RUN_MOST - 1f) * t * t * (3f - 2f * t);
    }

    /** This many seconds go by. */
    public void step(float seconds) {
        edgeFor = edge ? edgeFor + seconds : 0f;
        float run = run(edgeFor);
        float follow = 1f - (float) Math.exp(-seconds / EASE_S);
        vx += (toX * run - vx) * follow;
        vy += (toY * run - vy) * follow;
        if (toX == 0f && toY == 0f && Math.abs(vx) < STILL && Math.abs(vy) < STILL) {
            // At rest: no stray part of a pixel is left behind
            vx = vy = restX = restY = 0f;
            return;
        }
        restX += vx * seconds;
        restY += vy * seconds;
    }

    /** The whole pixels to move across now (the rest is kept). */
    public int takeX() {
        int whole = (int) restX;
        restX -= whole;
        return whole;
    }

    public int takeY() {
        int whole = (int) restY;
        restY -= whole;
        return whole;
    }

    /** All of it, parts of a pixel too (for a pointer drawn here). */
    public float allX() {
        float all = restX;
        restX = 0f;
        return all;
    }

    public float allY() {
        float all = restY;
        restY = 0f;
        return all;
    }
}
