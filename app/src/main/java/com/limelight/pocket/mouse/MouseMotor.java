package com.limelight.pocket.mouse;

import com.limelight.binding.input.StickMotion;

/**
 * What a mouse in a hand would tell Android: how far it went since the last time, which buttons
 * are down and how many notches the wheel turned. Plain arithmetic, so the tests can check it.
 */
final class MouseMotor {
    /** Five buttons, how far (two bytes each way), the wheel and the wheel sideways. */
    static final int REPORT = 7;

    /** Android moves a mouse as fast as it says up to here (pixels a second)... */
    private static final float PLAIN = 500f;
    /** ...then more and more, until from here on it goes three times as fast. */
    private static final float FASTEST = 3000f;
    private static final float TIMES = 3f;

    private final StickMotion motion = new StickMotion();
    private float restX;
    private float restY;
    private int buttons;
    /** Notches a second: up and right are more than 0. */
    private float wheelUp;
    private float wheelRight;
    private float turnedUp;
    private float turnedRight;
    /** This long until the wheel goes on after its first notch (a button's; a stick's goes on at once). */
    private float pause;

    /** The speed it should go at (pixels a second); runs: the stick is all the way over. */
    void aim(float x, float y, boolean runs) {
        motion.aim(x, y, runs);
    }

    /** Turns the wheel for as long as it is told to; the first notch comes at once. */
    void wheel(float up, float right, float pauseAfterFirst) {
        if (up == 0f || Math.signum(up) != Math.signum(wheelUp)) {
            turnedUp = Math.signum(up);
            pause = pauseAfterFirst;
        }
        if (right == 0f || Math.signum(right) != Math.signum(wheelRight)) {
            turnedRight = Math.signum(right);
            pause = pauseAfterFirst;
        }
        wheelUp = up;
        wheelRight = right;
    }

    void buttons(int down) {
        buttons = down & 0x1F;
    }

    int buttons() {
        return buttons;
    }

    void stop() {
        motion.stop();
        restX = restY = turnedUp = turnedRight = wheelUp = wheelRight = pause = 0f;
        buttons = 0;
    }

    /** Nothing moves until it is told something else. */
    boolean still() {
        return motion.still() && wheelUp == 0f && wheelRight == 0f
                && Math.abs(turnedUp) < 1f && Math.abs(turnedRight) < 1f;
    }

    /**
     * Android goes faster than a mouse says the faster that goes: how fast to say it goes, for it
     * to go this fast.
     */
    static float says(float wanted) {
        if (wanted <= PLAIN) {
            return wanted;
        }
        if (wanted >= FASTEST * TIMES) {
            return wanted / TIMES;
        }
        // wanted = v * (1 + (v - PLAIN) / (FASTEST - PLAIN) * (TIMES - 1)), the other way round
        double a = (TIMES - 1f) / (FASTEST - PLAIN);
        double b = 1.0 - PLAIN * a;
        return (float) ((-b + Math.sqrt(b * b + 4.0 * a * wanted)) / (2.0 * a));
    }

    /** These many seconds went by: what to say now; false when there is nothing to say. */
    boolean step(float seconds, byte[] report) {
        motion.step(seconds);
        float x = motion.allX();
        float y = motion.allY();
        float far = (float) Math.sqrt(x * x + y * y);
        if (far > 0f) {
            float speed = far / seconds;
            float share = says(speed) / speed;
            restX += x * share;
            restY += y * share;
        }
        else if (motion.still()) {
            restX = restY = 0f;
        }
        if (pause > 0f) {
            pause -= seconds;
        }
        else {
            turnedUp += wheelUp * seconds;
            turnedRight += wheelRight * seconds;
        }
        int dx = whole(restX, 32767);
        int dy = whole(restY, 32767);
        int up = whole(turnedUp, 127);
        int right = whole(turnedRight, 127);
        restX -= dx;
        restY -= dy;
        turnedUp -= up;
        turnedRight -= right;
        say(report, dx, dy, up, right);
        return dx != 0 || dy != 0 || up != 0 || right != 0;
    }

    /** Only the buttons, as they are now. */
    void still(byte[] report) {
        say(report, 0, 0, 0, 0);
    }

    /** One pixel to the right (1) or back (-1). */
    void nudge(int way, byte[] report) {
        say(report, way, 0, 0, 0);
    }

    private static int whole(float v, int most) {
        return Math.max(-most, Math.min(most, (int) v));
    }

    private void say(byte[] r, int dx, int dy, int up, int right) {
        r[0] = (byte) buttons;
        r[1] = (byte) dx;
        r[2] = (byte) (dx >> 8);
        r[3] = (byte) dy;
        r[4] = (byte) (dy >> 8);
        r[5] = (byte) up;
        r[6] = (byte) right;
    }
}
