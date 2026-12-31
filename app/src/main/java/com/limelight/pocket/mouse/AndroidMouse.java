package com.limelight.pocket.mouse;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import androidx.annotation.RequiresApi;

import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.binding.input.StickMotion;
import com.limelight.pocket.PocketPrefs;

import java.util.ArrayDeque;

/**
 * A mouse for Android itself: the left stick moves a pointer over whatever is on the screen, and
 * the buttons do there what a finger would.
 *
 * Android tells where the sticks are only to the window that has the focus, so the pointer's
 * window (which lets every touch through) takes it. The app underneath needs the focus only for a
 * moment: when a tap ends (a text field then opens its keyboard, whichever that is), for Back,
 * and for the keyboard. It is lent the focus then, and the pointer keeps the way it was going.
 */
@RequiresApi(Build.VERSION_CODES.O)
final class AndroidMouse implements MouseLayer.Ears {

    /** What Android lets the service do. */
    interface Hands extends VirtualFinger.Touch {
        void back();

        /** Asks the controller keyboard to show itself; false when another keyboard is in use. */
        boolean keyboard();

        /** The shortcut that switches it off, in words. */
        String offWith();
    }

    /** The stick all the way over, at 100%: this share of the screen's width a second. */
    private static final float SPEED = 0.55f;
    private static final float SLOW = 0.3f;
    private static final float FAST = 2f;
    /** Scrolling with the stick all the way over: this many screen heights a second. */
    private static final float PAGE_SPEED = 1.9f;
    /** The D-pad scrolls like the stick pushed this far. */
    private static final float DPAD = 0.72f;
    /** The pointer goes this far with the button down before it is a drag and not a tap. */
    private static final float DRAG_DP = 11f;
    /** A page's finger starts with a jump this long: Android holds a page still for the first bit. */
    private static final float SLOP_DP = 9f;
    /** The finger rests this long before it leaves a page, so the page stops where it is. */
    private static final float PAGE_REST_S = 0.07f;

    /** Android moves the focus within a frame or two; if it doesn't say so, go on after this. */
    private static final int LENT_MS = 90;
    private static final int AFTER_TAP_MS = 60;
    private static final int AFTER_BACK_MS = 140;
    private static final int AFTER_KEYBOARD_MS = 450;
    /** It is never lent for longer than this. */
    private static final int LENT_MOST_MS = 900;
    /** With the focus away, the pointer goes on as the stick last said for this long. */
    private static final int COAST_MS = 250;
    /** Back in focus with a stick pushed, it is let go if nothing is heard of it for this long. */
    private static final int SILENT_MS = 170;
    private static final int FADE_AFTER_MS = 4000;

    private static final int NOTHING = 0;
    private static final int TAP = 1;
    private static final int LONG = 2;

    private final Context context;
    private final Hands hands;
    private final WindowManager windows;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final StickMotion motion = new StickMotion();
    private final PageDrag drag = new PageDrag();
    private final int[] corner = new int[2];

    private MouseLayer layer;
    private WindowManager.LayoutParams params;
    private VirtualFinger finger;
    private float d;
    private int w;
    private int h;
    /** Where the pointer is; kept, so it comes back where it left. */
    private float x = -1f;
    private float y = -1f;
    private int speed;

    private float lx;
    private float ly;
    private float rx;
    private float ry;
    private float padX;
    private float padY;
    private boolean slow;
    private boolean slowKey;
    private boolean fast;
    private boolean fastKey;

    private boolean ticking;
    private long last;

    /** The window asks for the focus (not lent, not left to the keyboard). */
    private boolean ours;
    /** The window has it. */
    private boolean here;
    private long leftAt;
    /** The stick must be heard of by then (0: it was). */
    private long heardBy;
    private final ArrayDeque<Runnable> waiting = new ArrayDeque<>();
    private boolean asleep;

    private int held = NOTHING;
    private float pressX;
    private float pressY;
    private long stayUntil;
    private boolean dragging;

    private float pageX;
    private float pageY;
    private boolean paging;
    private float pageRest;

    private long movedAt;
    private boolean faded;

    private final Choreographer.FrameCallback frame = this::onFrame;
    private final Runnable handOver = this::handOver;
    private final Runnable takeBack = this::takeBack;
    private final Runnable letGo = this::letGo;
    private final Runnable fade = this::fadeWhenStill;

    AndroidMouse(Context context, Hands hands) {
        this.context = context;
        this.hands = hands;
        windows = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }

    boolean isOn() {
        return layer != null;
    }

    /** Whether its window asks for the focus now (it is not lent). */
    boolean hasFocus() {
        return ours;
    }

    float pointerX() {
        return x;
    }

    float pointerY() {
        return y;
    }

    boolean start() {
        if (layer != null) {
            return true;
        }
        MouseLayer l = new MouseLayer(context, this);
        params = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                flags(true), PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.setTitle("Pocket Nexus mouse");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            params.setFitInsetsTypes(0);
        }
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            windows.addView(l, params);
        } catch (RuntimeException e) {
            LimeLog.warning("Android mouse: " + e);
            return false;
        }
        layer = l;
        finger = new VirtualFinger(hands);
        d = context.getResources().getDisplayMetrics().density;
        ours = true;
        here = false;
        asleep = false;
        faded = false;
        leftAt = movedAt = SystemClock.uptimeMillis();
        measure();
        if (x < 0f) {
            x = w / 2f;
            y = h / 2f;
        }
        SharedPreferences prefs = PocketPrefs.prefs(context);
        readPrefs(prefs);
        layer.pointer.place(x, y);
        // What the buttons do: long enough to read the first times, a glance after that
        int seen = prefs.getInt(AndroidMouseService.KEY_SEEN, 0);
        if (seen < 5) {
            prefs.edit().putInt(AndroidMouseService.KEY_SEEN, seen + 1).apply();
        }
        layer.hint(seen < 5 ? 7000 : 2600, hints(context, hands.offWith()));
        main.postDelayed(fade, FADE_AFTER_MS);
        return true;
    }

    /** The buttons and what they do, as the note at the foot shows them. */
    static String[] hints(Context c, String off) {
        String[] all = {"A", c.getString(R.string.pocket_am_hint_tap), "X", c.getString(R.string.pocket_am_hint_hold),
                "B", c.getString(R.string.pocket_am_hint_back), "Y", c.getString(R.string.pocket_am_hint_keyboard),
                "RS", c.getString(R.string.pocket_am_hint_scroll), "L2", c.getString(R.string.pocket_am_hint_slow),
                off, c.getString(R.string.pocket_am_hint_off)};
        return off != null ? all : java.util.Arrays.copyOf(all, all.length - 2);
    }

    void readPrefs(SharedPreferences prefs) {
        speed = prefs.getInt(AndroidMouseService.KEY_SPEED, 100);
        if (layer != null) {
            layer.pointer.setSize(AndroidMouseService.sizeOf(prefs.getInt(AndroidMouseService.KEY_SIZE, 1)));
        }
    }

    void stop() {
        if (layer == null) {
            return;
        }
        final MouseLayer l = layer;
        main.removeCallbacksAndMessages(null);
        Choreographer.getInstance().removeFrameCallback(frame);
        ticking = false;
        last = 0;
        if (held != NOTHING || paging) {
            finger.up(null);
        }
        held = NOTHING;
        paging = false;
        rest();
        motion.stop();
        slowKey = fastKey = false;
        waiting.clear();
        layer = null;
        params.flags = flags(false);
        try {
            windows.updateViewLayout(l, params);
        } catch (RuntimeException ignored) {
        }
        l.leave(() -> {
            try {
                windows.removeViewImmediate(l);
            } catch (RuntimeException ignored) {
                // Android took it away with the service
            }
        });
    }

    /**
     * Exactly one of the two focus flags is set, always: with both or neither, Android would place
     * the keyboard for this window and not for the app.
     */
    static int flags(boolean focus) {
        return WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                | (focus ? WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
    }

    @SuppressWarnings("deprecation")
    private void measure() {
        if (layer.getWidth() > 0) {
            w = layer.getWidth();
            h = layer.getHeight();
            layer.getLocationOnScreen(corner);
            return;
        }
        Point size = new Point();
        windows.getDefaultDisplay().getRealSize(size);
        w = size.x;
        h = size.y;
        corner[0] = corner[1] = 0;
    }

    // ---- The focus -----------------------------------------------------------------------

    private void setFocus(boolean focus) {
        ours = focus;
        params.flags = flags(focus);
        try {
            windows.updateViewLayout(layer, params);
        } catch (RuntimeException e) {
            LimeLog.warning("Android mouse: " + e);
        }
    }

    /** Runs this once the app underneath has the focus. */
    private void lend(Runnable then) {
        main.removeCallbacks(takeBack);
        main.postDelayed(takeBack, LENT_MOST_MS);
        waiting.add(then);
        if (ours) {
            setFocus(false);
            main.postDelayed(handOver, here ? LENT_MS : 0);
        }
        else if (waiting.size() == 1) {
            handOver(); // (lent already)
        }
    }

    private void handOver() {
        main.removeCallbacks(handOver);
        while (!waiting.isEmpty()) {
            waiting.poll().run();
        }
    }

    private void takeBackIn(int ms) {
        main.removeCallbacks(takeBack);
        main.postDelayed(takeBack, ms);
    }

    private void takeBack() {
        if (layer != null && !ours && !asleep) {
            handOver();
            setFocus(true);
        }
    }

    @Override
    public void focus(boolean has) {
        if (layer == null) {
            return;
        }
        here = has;
        long now = SystemClock.uptimeMillis();
        if (!has) {
            leftAt = now;
            if (!waiting.isEmpty()) {
                handOver();
            }
        }
        else if (pushed()) {
            // If it was let go meanwhile nobody says so: no word of it soon, and it is
            heardBy = now + SILENT_MS;
            tick();
        }
    }

    /**
     * The controller keyboard came up: the sticks and buttons are its own until it goes away. (Any
     * other keyboard is tapped with the pointer.)
     */
    void keyboard(boolean shown) {
        if (layer == null || asleep == shown) {
            return;
        }
        asleep = shown;
        if (shown) {
            main.removeCallbacks(takeBack);
            letGo();
            rest();
            if (ours) {
                setFocus(false);
            }
            layer.fade(0.15f);
        }
        else {
            movedAt = SystemClock.uptimeMillis();
            faded = false;
            layer.fade(1f);
            takeBackIn(120);
        }
    }

    // ---- The sticks -----------------------------------------------------------------------

    @Override
    public boolean stick(MotionEvent e) {
        if (!e.isFromSource(InputDevice.SOURCE_JOYSTICK) || e.getActionMasked() != MotionEvent.ACTION_MOVE) {
            return false;
        }
        int ax = MotionEvent.AXIS_Z;
        int ay = MotionEvent.AXIS_RZ;
        InputDevice dev = e.getDevice();
        if (dev != null && (dev.getMotionRange(MotionEvent.AXIS_Z) == null || dev.getMotionRange(MotionEvent.AXIS_RZ) == null)
                && dev.getMotionRange(MotionEvent.AXIS_RX) != null && dev.getMotionRange(MotionEvent.AXIS_RY) != null) {
            ax = MotionEvent.AXIS_RX;
            ay = MotionEvent.AXIS_RY;
        }
        here = true; // (nobody else would be told)
        slow = Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)) > 0.35f;
        fast = Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)) > 0.35f;
        float hx = e.getAxisValue(MotionEvent.AXIS_HAT_X);
        float hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
        sticks(e.getAxisValue(MotionEvent.AXIS_X), e.getAxisValue(MotionEvent.AXIS_Y),
                hx != 0f || hy != 0f ? hx * DPAD : e.getAxisValue(ax),
                hx != 0f || hy != 0f ? hy * DPAD : e.getAxisValue(ay));
        return true;
    }

    /** Where the sticks are, -1..1 each way (down and right are 1). */
    void sticks(float leftX, float leftY, float rightX, float rightY) {
        heardBy = 0;
        lx = leftX;
        ly = leftY;
        rx = rightX;
        ry = rightY;
        aim();
    }

    private boolean pushed() {
        return StickMotion.share(length(lx, ly)) > 0f || StickMotion.share(length(rx, ry)) > 0f;
    }

    private static float length(float a, float b) {
        return (float) Math.sqrt(a * a + b * b);
    }

    private void rest() {
        lx = ly = rx = ry = padX = padY = 0f;
        heardBy = 0;
        slow = fast = false;
        aim();
    }

    private void aim() {
        if (layer == null || asleep) {
            motion.aim(0f, 0f, false);
            pageX = pageY = 0f;
            return;
        }
        boolean slowly = slow || slowKey;
        boolean quickly = !slowly && (fast || fastKey);
        motion.steer(lx, ly, w * SPEED * speed / 100f * (slowly ? SLOW : quickly ? FAST : 1f), !slowly);
        float px = padX != 0f || padY != 0f ? padX : rx;
        float py = padX != 0f || padY != 0f ? padY : ry;
        float share = StickMotion.share(length(px, py)) * PAGE_SPEED * h * (slowly ? 0.4f : quickly ? 1.6f : 1f);
        // One way at a time, so a page never drifts sideways; the finger goes against the stick
        pageX = Math.abs(px) > Math.abs(py) ? -Math.signum(px) * share : 0f;
        pageY = Math.abs(px) > Math.abs(py) ? 0f : -Math.signum(py) * share;
        if (!motion.still() || pageX != 0f || pageY != 0f || paging) {
            tick();
        }
    }

    private void tick() {
        if (!ticking && layer != null) {
            ticking = true;
            Choreographer.getInstance().postFrameCallback(frame);
        }
    }

    private void onFrame(long at) {
        ticking = false;
        if (layer == null) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        float s = last == 0 || at <= last ? 1f / 120f : Math.min(0.05f, (at - last) / 1e9f);
        last = at;
        if (pushed() && (!here && now - leftAt > COAST_MS || heardBy != 0 && now > heardBy)) {
            rest();
        }
        motion.step(s);
        float dx = motion.allX();
        float dy = motion.allY();
        if (dx != 0f || dy != 0f) {
            measure();
            x = Math.max(0f, Math.min(w - 1, x + dx));
            y = Math.max(0f, Math.min(h - 1, y + dy));
            layer.pointer.place(x, y);
            wake(now);
        }
        follow(now);
        boolean page = page(s);
        if (page || !motion.still()) {
            tick();
        }
        else {
            last = 0;
        }
    }

    private void wake(long now) {
        movedAt = now;
        if (faded) {
            faded = false;
            layer.fade(1f);
            main.postDelayed(fade, FADE_AFTER_MS);
        }
    }

    private void fadeWhenStill() {
        if (layer == null || faded) {
            return;
        }
        long still = SystemClock.uptimeMillis() - movedAt;
        if (still < FADE_AFTER_MS || held != NOTHING || asleep) {
            main.postDelayed(fade, Math.max(200, FADE_AFTER_MS - still));
            return;
        }
        faded = true;
        layer.fade(0.4f);
    }

    // ---- The finger -----------------------------------------------------------------------

    private float onScreenX(float v) {
        return v + corner[0];
    }

    private float onScreenY(float v) {
        return v + corner[1];
    }

    private void press(int how, boolean down) {
        if (!down) {
            if (held == how) {
                // A long press counts as one however soon the button is let go
                long left = stayUntil - SystemClock.uptimeMillis();
                if (left > 0) {
                    main.postDelayed(letGo, left);
                }
                else {
                    letGo();
                }
            }
            return;
        }
        if (held != NOTHING) {
            return;
        }
        if (paging) {
            paging = false;
            finger.up(null);
        }
        held = how;
        dragging = false;
        pressX = x;
        pressY = y;
        stayUntil = how == LONG ? SystemClock.uptimeMillis() + ViewConfiguration.getLongPressTimeout() + 150 : 0;
        measure();
        wake(SystemClock.uptimeMillis());
        layer.pointer.press(true);
        finger.down(onScreenX(x), onScreenY(y));
    }

    private void letGo() {
        main.removeCallbacks(letGo);
        if (held == NOTHING) {
            return;
        }
        held = NOTHING;
        if (layer != null) {
            layer.pointer.press(false);
        }
        if (dragging) {
            finger.up(null);
            return;
        }
        // The end of a tap is what an app acts on: it has the focus by then
        if (layer != null) {
            layer.pointer.ring();
        }
        lend(() -> finger.up(() -> takeBackIn(AFTER_TAP_MS)));
    }

    /** With the button held, the finger goes where the pointer does once that is clearly meant. */
    private void follow(long now) {
        if (held == NOTHING || now < stayUntil) {
            return;
        }
        if (!dragging && length(x - pressX, y - pressY) > DRAG_DP * d) {
            dragging = true;
        }
        if (dragging) {
            finger.move(onScreenX(x), onScreenY(y));
        }
    }

    /** Scrolls: another finger, that drags the page. False: there is nothing (more) to do. */
    private boolean page(float s) {
        boolean wanted = (pageX != 0f || pageY != 0f) && held == NOTHING;
        if (!paging) {
            if (!wanted) {
                return false;
            }
            paging = true;
            pageRest = 0f;
            takeHold();
            return true;
        }
        if (!wanted) {
            pageRest += s;
            if (pageRest >= PAGE_REST_S) {
                paging = false;
                finger.up(null);
                return false;
            }
            return true;
        }
        pageRest = 0f;
        boolean out = drag.step(pageX, pageY, s);
        finger.move(onScreenX(drag.x), onScreenY(drag.y));
        if (out) {
            finger.up(null);
            takeHold();
        }
        return true;
    }

    private void takeHold() {
        drag.begin(x, y, pageX, pageY, w, h);
        finger.down(onScreenX(drag.x), onScreenY(drag.y));
        drag.x += Math.signum(pageX) * SLOP_DP * d;
        drag.y += Math.signum(pageY) * SLOP_DP * d;
        finger.move(onScreenX(drag.x), onScreenY(drag.y));
    }

    // ---- The buttons ----------------------------------------------------------------------

    @Override
    public boolean button(KeyEvent e) {
        return key(e.getKeyCode(), e.getAction() == KeyEvent.ACTION_DOWN, e.getRepeatCount() > 0);
    }

    /** A button: true when it is the mouse's (no app gets it then). */
    boolean key(int code, boolean down, boolean repeat) {
        if (layer == null || asleep) {
            return false;
        }
        switch (code) {
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BUTTON_R1:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                if (!repeat) {
                    press(TAP, down);
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_X:
                if (!repeat) {
                    press(LONG, down);
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BACK:
                if (down && !repeat) {
                    lend(() -> {
                        hands.back();
                        takeBackIn(AFTER_BACK_MS);
                    });
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_Y:
                if (down && !repeat) {
                    lend(() -> {
                        if (!hands.keyboard() && layer != null) {
                            layer.say(context.getString(R.string.pocket_am_other_keyboard), 3200);
                        }
                        takeBackIn(AFTER_KEYBOARD_MS);
                    });
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_L1:
            case KeyEvent.KEYCODE_BUTTON_L2:
                slowKey = down;
                aim();
                return true;
            case KeyEvent.KEYCODE_BUTTON_R2:
                fastKey = down;
                aim();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                padY = !down ? 0f : code == KeyEvent.KEYCODE_DPAD_UP ? -DPAD : DPAD;
                aim();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                padX = !down ? 0f : code == KeyEvent.KEYCODE_DPAD_LEFT ? -DPAD : DPAD;
                aim();
                return true;
            case KeyEvent.KEYCODE_BUTTON_THUMBL:
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
            case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_BUTTON_SELECT:
                return true; // (nothing underneath should answer them)
            default:
                return false;
        }
    }
}
