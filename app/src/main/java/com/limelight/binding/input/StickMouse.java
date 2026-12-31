package com.limelight.binding.input;

import android.os.Process;

import java.util.concurrent.locks.LockSupport;

/**
 * The stick as the PC's mouse, moved from a thread of its own.
 *
 * The PC's picture is taken 60 or 120 times a second, and the pointer must have gone the same way
 * between any two of them, or it looks like it stutters. So the movement goes out several times
 * for each frame of the stream, evenly spaced, whatever the screen here is busy with (sent from
 * the screen's own thread, every 8 to 10 ms, a frame got one step or two by chance). The thread
 * sleeps while the stick rests.
 */
final class StickMouse {
    /** Where the movement goes. */
    interface Pc {
        void move(short dx, short dy);

        void scroll(short up);

        void scrollSideways(short right);
    }

    /** About how often it is sent. */
    private static final double SEND_EVERY_NS = 2_000_000.0;
    /** Scrolling goes out this often at most: many programs take small amounts badly. */
    static final float SCROLL_EVERY_S = 0.008f;
    private static final float LONGEST_STEP_S = 0.05f;

    private final Pc pc;
    private final long period;
    private final StickMotion pointer = new StickMotion();
    private final StickMotion wheel = new StickMotion();
    private float sinceScroll = SCROLL_EVERY_S;
    private boolean on = true;

    StickMouse(Pc pc, int fps) {
        this.pc = pc;
        period = periodNanos(fps);
    }

    /** The time between two sends: a whole number of them fits in a frame of the stream. */
    static long periodNanos(int fps) {
        double frame = 1e9 / Math.max(30, Math.min(240, fps));
        return Math.round(frame / Math.max(1, Math.round(frame / SEND_EVERY_NS)));
    }

    void start() {
        Thread t = new Thread(this::run, "Stick mouse");
        t.setDaemon(true);
        t.start();
    }

    void stop() {
        synchronized (this) {
            on = false;
            pointer.stop();
            wheel.stop();
            notifyAll();
        }
    }

    /**
     * What the sticks ask for: the pointer's speed (PC pixels a second; edge: held all the way
     * over) and the wheel's (120 is a notch).
     */
    void aim(float x, float y, boolean edge, float wheelX, float wheelY) {
        synchronized (this) {
            pointer.aim(x, y, edge);
            wheel.aim(wheelX, wheelY, false);
            notifyAll();
        }
    }

    private void run() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY);
        } catch (RuntimeException ignored) {
            // Only a wish
        }
        long last = 0;
        long next = 0;
        while (true) {
            synchronized (this) {
                boolean slept = last == 0;
                while (on && pointer.still() && wheel.still()) {
                    slept = true;
                    try {
                        wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                if (!on) {
                    return;
                }
                if (slept) {
                    // The first step goes out at once
                    next = System.nanoTime();
                    last = next - period;
                }
            }
            long now = System.nanoTime();
            while (now < next) {
                LockSupport.parkNanos(next - now);
                if (Thread.interrupted()) {
                    return;
                }
                now = System.nanoTime();
            }
            step((now - last) / 1e9f);
            last = now;
            next += period;
            if (next <= now) {
                // It was held up: carry on from here, with no burst to catch up
                next = now + period;
            }
        }
    }

    /** One step: what the pointer and the wheel moved in this many seconds is sent. */
    void step(float seconds) {
        int dx;
        int dy;
        int up = 0;
        int right = 0;
        synchronized (this) {
            float s = Math.max(0f, Math.min(LONGEST_STEP_S, seconds));
            pointer.step(s);
            wheel.step(s);
            dx = pointer.takeX();
            dy = pointer.takeY();
            sinceScroll += s;
            if (sinceScroll >= SCROLL_EVERY_S) {
                sinceScroll = 0f;
                right = wheel.takeX();
                up = wheel.takeY();
            }
        }
        if (dx != 0 || dy != 0) {
            pc.move((short) dx, (short) dy);
        }
        if (up != 0) {
            pc.scroll((short) up);
        }
        if (right != 0) {
            pc.scrollSideways((short) right);
        }
    }
}
