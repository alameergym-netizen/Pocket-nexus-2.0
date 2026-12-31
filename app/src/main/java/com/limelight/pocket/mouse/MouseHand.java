package com.limelight.pocket.mouse;

import android.os.Process;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import java.io.FileDescriptor;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * The hand that holds the real mouse, in the helper's process (see MouseHelper). While something
 * moves it tells Android so 250 times a second from a thread of its own, so the pointer is smooth
 * whatever else the handheld is busy with; while nothing does it sleeps.
 */
final class MouseHand {
    /** What it can be told, with up to three numbers. */
    static final int AIM = 1;
    static final int WHEEL = 2;
    static final int BUTTONS = 3;
    static final int KEY = 4;

    private static final long EVERY_NS = 4_000_000L;
    private static final int OPEN_MS = 1500;
    /** A key stays down this long: a short press for a finger. */
    private static final int KEY_MS = 24;

    /** A port of the handheld's that no cable leads to: a device is plugged in and pulled out here. */
    private static final class Port {
        private final FileDescriptor fd;
        private final byte[] device;
        private volatile CountDownLatch heard = new CountDownLatch(1);
        private boolean listened;
        private boolean in;

        Port(byte[] device) throws ErrnoException {
            this.device = device;
            fd = Os.open(Uhid.DEVICE, OsConstants.O_RDWR, 0);
        }

        void plug() throws ErrnoException, IOException {
            if (in) {
                return;
            }
            heard = new CountDownLatch(1);
            if (!listened) {
                listened = true;
                Thread listener = new Thread(this::listen, "uhid");
                listener.setDaemon(true);
                listener.start();
            }
            say(device);
            in = true;
        }

        /** Android has seen it and hears it from now on. */
        boolean heard() {
            try {
                return heard.await(OPEN_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                return false;
            }
        }

        /** What Linux answers must be read, or its queue fills up; only one of the answers matters. */
        private void listen() {
            byte[] answer = new byte[Uhid.LONGEST];
            try {
                while (Os.read(fd, answer, 0, answer.length) >= 4) {
                    if (Uhid.kind(answer) == Uhid.OPEN) {
                        heard.countDown();
                    }
                }
            } catch (ErrnoException | IOException ignored) {
                // (the program is ending)
            }
        }

        void say(byte[] event) throws ErrnoException, IOException {
            Os.write(fd, event, 0, event.length);
        }

        void pull() {
            if (in) {
                in = false;
                try {
                    say(Uhid.destroy());
                } catch (ErrnoException | IOException ignored) {
                }
            }
        }
    }

    private final Object lock = new Object();
    private final MouseMotor motor = new MouseMotor();
    private final byte[] report = new byte[MouseMotor.REPORT];
    private final byte[] moved = Uhid.input(report);
    private Port mouse;
    private boolean shown;
    /** Its keyboard has a lock of its own: a key takes a moment. */
    private final Object keysLock = new Object();
    private Port keys;
    private Thread mover;

    /** Opens the ports, which not everybody may; "" when that went well, else what went wrong. */
    String open() {
        try {
            if (mouse == null) {
                mouse = new Port(Uhid.create(Uhid.MOUSE_NAME, 1, Uhid.MOUSE));
            }
            if (keys == null) {
                keys = new Port(Uhid.create(Uhid.KEYS_NAME, 2, Uhid.KEYBOARD));
            }
            return "";
        } catch (ErrnoException | RuntimeException e) {
            return String.valueOf(e);
        }
    }

    /** Plugs the mouse in; "" when Android has it, else what went wrong. */
    String show() {
        String wrong = open();
        if (!wrong.isEmpty()) {
            return wrong;
        }
        try {
            mouse.plug();
        } catch (ErrnoException | IOException e) {
            return String.valueOf(e);
        }
        if (!mouse.heard()) {
            mouse.pull();
            return "Android didn't take it";
        }
        synchronized (lock) {
            motor.stop();
            shown = true;
            // There and back: Android shows a mouse's pointer once it has moved
            motor.nudge(1, report);
            report();
            motor.nudge(-1, report);
            report();
            if (mover == null) {
                mover = new Thread(this::move, "mouse");
                mover.setDaemon(true);
                mover.start();
            }
        }
        // The keyboard comes with it, so the first key is not lost while Android looks at it
        synchronized (keysLock) {
            try {
                keys.plug();
            } catch (ErrnoException | IOException ignored) {
            }
        }
        return "";
    }

    /** Pulls it out: Android's pointer goes with it. */
    void hide() {
        synchronized (lock) {
            motor.stop();
            shown = false;
            if (mouse != null) {
                mouse.pull();
            }
        }
        synchronized (keysLock) {
            if (keys != null) {
                keys.pull();
            }
        }
    }

    void tell(int what, int a, int b, int c) {
        if (what == KEY) {
            synchronized (keysLock) {
                if (keys != null && keys.in) {
                    key(a, b);
                }
            }
            return;
        }
        synchronized (lock) {
            if (!shown) {
                return;
            }
            switch (what) {
                case AIM:
                    motor.aim(Float.intBitsToFloat(a), Float.intBitsToFloat(b), c != 0);
                    break;
                case WHEEL:
                    motor.wheel(Float.intBitsToFloat(a), Float.intBitsToFloat(b), c / 1000f);
                    break;
                case BUTTONS:
                    motor.buttons(a);
                    motor.still(report);
                    report();
                    break;
                default:
                    break;
            }
            lock.notifyAll();
        }
    }

    /** Tells Android what the report says. */
    private void report() {
        System.arraycopy(report, 0, moved, moved.length - report.length, report.length);
        say(mouse, moved);
    }

    private static void say(Port to, byte[] event) {
        try {
            to.say(event);
        } catch (ErrnoException | IOException ignored) {
            // (pulled out meanwhile)
        }
    }

    /** Presses a key with Ctrl and the like held. */
    private void key(int modifiers, int key) {
        if (modifiers != 0) {
            say(keys, Uhid.input(Uhid.keys(modifiers, 0)));
        }
        say(keys, Uhid.input(Uhid.keys(modifiers, key)));
        LockSupport.parkNanos(KEY_MS * 1_000_000L);
        say(keys, Uhid.input(Uhid.keys(modifiers, 0)));
        if (modifiers != 0) {
            say(keys, Uhid.input(Uhid.keys(0, 0)));
        }
    }

    private void move() {
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY);
        } catch (RuntimeException ignored) {
        }
        long last = 0;
        while (true) {
            synchronized (lock) {
                while (!shown || motor.still()) {
                    last = 0;
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                long now = System.nanoTime();
                float s = last == 0 ? EVERY_NS / 1e9f : Math.min(0.05f, (now - last) / 1e9f);
                last = now;
                if (motor.step(s, report)) {
                    report();
                }
            }
            LockSupport.parkNanos(EVERY_NS);
        }
    }
}
