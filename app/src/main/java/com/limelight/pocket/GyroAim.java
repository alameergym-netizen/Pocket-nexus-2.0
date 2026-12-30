package com.limelight.pocket;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Display;
import android.view.Surface;

/**
 * Gyro aim: turning and tilting the handheld moves the aim on the PC, as the mouse or as the
 * right stick, all the time or only while L2 is held. Motion input, the other gyro mode, is the
 * stream's own motion passthrough (the handheld's gyro sent as the controller's), set up when
 * the stream starts.
 */
public final class GyroAim implements SensorEventListener {
    public static final int OFF = 0;
    public static final int MOUSE = 1;
    public static final int STICK = 2;
    public static final int MOTION = 3;

    public static final int ALWAYS = 0;
    public static final int HOLD_L2 = 1;

    /** Low, normal, high, very high. */
    public static final float[] SENSITIVITY = {0.5f, 1f, 1.6f, 2.5f};
    /** Mouse pixels for each degree the handheld turns, at normal sensitivity. */
    static final float PIXELS_PER_DEGREE = 9f;
    /** The turn rate (degrees a second) that pushes the stick all the way, at normal sensitivity. */
    static final float STICK_FULL_DPS = 160f;
    /** Slower than this is a still hand: it fades to nothing rather than drifting. */
    static final float STILL_DPS = 0.8f;
    /** Games ignore a stick barely pushed: a turn starts past their dead zone. */
    static final float ANTI_DEADZONE = 0.14f;
    private static final float RAD_TO_DEG = 57.2957795f;

    private static final String KEY_MODE = "pocket_gyro_mode";
    private static final String KEY_WHEN = "pocket_gyro_when";
    private static final String KEY_SPEED = "pocket_gyro_speed";
    private static final String KEY_INVERT = "pocket_gyro_invert";

    /** Where the aim goes, and when it should not move. Called on the gyro's own thread. */
    public interface Output {
        void mouse(int dx, int dy);

        void stick(short x, short y);

        /** True while a menu is open over the game. */
        boolean paused();

        /** True while L2 is held on the handheld. */
        boolean triggerHeld();
    }

    // ---- Settings ------------------------------------------------------------------------

    public static int mode(Context context) {
        int m = PocketPrefs.prefs(context).getInt(KEY_MODE, OFF);
        return m >= OFF && m <= MOTION ? m : OFF;
    }

    public static void setMode(Context context, int mode) {
        PocketPrefs.prefs(context).edit().putInt(KEY_MODE, mode).apply();
    }

    public static int when(Context context) {
        return PocketPrefs.prefs(context).getInt(KEY_WHEN, ALWAYS) == HOLD_L2 ? HOLD_L2 : ALWAYS;
    }

    public static void setWhen(Context context, int when) {
        PocketPrefs.prefs(context).edit().putInt(KEY_WHEN, when).apply();
    }

    public static int speedChoice(Context context) {
        int s = PocketPrefs.prefs(context).getInt(KEY_SPEED, 1);
        return s >= 0 && s < SENSITIVITY.length ? s : 1;
    }

    public static void setSpeedChoice(Context context, int index) {
        PocketPrefs.prefs(context).edit().putInt(KEY_SPEED, index).apply();
    }

    public static boolean invertY(Context context) {
        return PocketPrefs.prefs(context).getBoolean(KEY_INVERT, false);
    }

    public static void setInvertY(Context context, boolean on) {
        PocketPrefs.prefs(context).edit().putBoolean(KEY_INVERT, on).apply();
    }

    public static boolean hasGyro(Context context) {
        SensorManager sm = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        return sm != null && sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null;
    }

    // ---- The maths (tested) ----------------------------------------------------------------

    /**
     * The gyro's turn rates (round the device's own x, y, z) as turns round the screen as it is
     * held: {round the screen's right, round its up, round its face}.
     */
    static float[] screenRates(float x, float y, float z, int rotation) {
        switch (rotation) {
            case Surface.ROTATION_90:
                return new float[]{y, -x, z};
            case Surface.ROTATION_180:
                return new float[]{-x, -y, z};
            case Surface.ROTATION_270:
                return new float[]{-y, x, z};
            default:
                return new float[]{x, y, z};
        }
    }

    /** Under the still rate a turn fades out smoothly (no step, no drift). */
    static float soften(float v, float still) {
        float a = Math.abs(v);
        return a >= still || still <= 0 ? v : v * (a / still);
    }

    /** A turn rate as how far the stick is pushed (-1..1), starting past a game's dead zone. */
    static float stickOut(float rate, float fullRate) {
        float x = Math.max(-1f, Math.min(1f, rate / fullRate));
        float a = Math.abs(x);
        if (a < 0.02f) {
            return 0f;
        }
        return Math.signum(x) * (ANTI_DEADZONE + (1f - ANTI_DEADZONE) * a);
    }

    // ---- Running ---------------------------------------------------------------------------

    private final SensorManager sensors;
    private final Display display;
    private final Output out;
    private final int mode;
    private final boolean onL2;
    private final float speed;
    private final boolean invert;
    private HandlerThread thread;
    private boolean running;
    private volatile boolean enabled = true;
    private long lastNanos;
    private float restX;
    private float restY;
    private short lastStickX;
    private short lastStickY;

    public GyroAim(Context context, Display display, Output out) {
        this.sensors = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        this.display = display;
        this.out = out;
        this.mode = mode(context);
        this.onL2 = when(context) == HOLD_L2;
        this.speed = SENSITIVITY[speedChoice(context)];
        this.invert = invertY(context);
    }

    /** Aiming with the gyro (the mouse or the right stick), not off or motion input. */
    public boolean isAimMode() {
        return mode == MOUSE || mode == STICK;
    }

    /** Listening and switched on (the radial menu's slice turns it on and off). */
    public boolean isRunning() {
        return running && enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void start() {
        if (running || !isAimMode() || sensors == null) {
            return;
        }
        Sensor gyro = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        if (gyro == null) {
            return;
        }
        thread = new HandlerThread("PocketGyro");
        thread.start();
        lastNanos = 0;
        // 200 a second: as fast as an app may ask without a special permission
        running = sensors.registerListener(this, gyro, 5000, new Handler(thread.getLooper()));
        if (!running) {
            thread.quitSafely();
            thread = null;
        }
    }

    public void stop() {
        if (!running) {
            return;
        }
        running = false;
        sensors.unregisterListener(this);
        if (thread != null) {
            thread.quitSafely();
            thread = null;
        }
        release();
    }

    public void setEnabled(boolean on) {
        enabled = on;
        if (!on) {
            release();
        }
    }

    /** Nothing left over: the mouse keeps no part-pixel, the stick goes back to the middle. */
    private void release() {
        restX = 0f;
        restY = 0f;
        if (mode == STICK && (lastStickX != 0 || lastStickY != 0)) {
            lastStickX = 0;
            lastStickY = 0;
            out.stick((short) 0, (short) 0);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        float dt = lastNanos == 0 ? 0f : (event.timestamp - lastNanos) / 1e9f;
        lastNanos = event.timestamp;
        if (!enabled || out.paused() || (onL2 && !out.triggerHeld())) {
            release();
            return;
        }
        if (dt <= 0f || dt > 0.1f) {
            return;
        }
        float[] r = screenRates(event.values[0], event.values[1], event.values[2],
                display != null ? display.getRotation() : Surface.ROTATION_0);
        // Turning (round the screen's up, and a steering-wheel roll) moves it sideways; tilting, up and down
        float yaw = soften((r[1] + r[2]) * RAD_TO_DEG, STILL_DPS);
        float pitch = soften(r[0] * RAD_TO_DEG, STILL_DPS);
        if (invert) {
            pitch = -pitch;
        }
        if (mode == MOUSE) {
            restX += -yaw * dt * PIXELS_PER_DEGREE * speed;
            restY += -pitch * dt * PIXELS_PER_DEGREE * speed;
            int dx = (int) restX;
            int dy = (int) restY;
            restX -= dx;
            restY -= dy;
            if (dx != 0 || dy != 0) {
                out.mouse(dx, dy);
            }
        }
        else {
            float full = STICK_FULL_DPS / speed;
            // In steps, so a steady hand doesn't send a new stick position 200 times a second
            short sx = (short) ((Math.round(stickOut(-yaw, full) * 32767) / 256) * 256);
            short sy = (short) ((Math.round(stickOut(pitch, full) * 32767) / 256) * 256);
            if (sx != lastStickX || sy != lastStickY) {
                lastStickX = sx;
                lastStickY = sy;
                out.stick(sx, sy);
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
