package com.limelight.pocket.mouse;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.RequiresApi;

import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.binding.input.StickMotion;
import com.limelight.pocket.PocketPrefs;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * A mouse for Android itself: the left stick moves a pointer over whatever is on the screen, and
 * every button does what it was given to do (MouseButtons). How that reaches the screen is one of
 * two ways: a real mouse, where the handheld lets one be made, or a finger (see Way).
 *
 * Android tells where the sticks are only to the window that has the focus, so a window of ours
 * (which lets every touch through) takes it. The app underneath needs the focus only for a
 * moment: when a click ends (a text field then opens its keyboard, whichever that is), for Back,
 * for keys and for the keyboard. It is lent the focus then, and the pointer keeps the way it was
 * going.
 */
@RequiresApi(Build.VERSION_CODES.O)
final class AndroidMouse implements MouseLayer.Ears, Way.Focus {

    /** What Android lets the service do. */
    interface Hands extends VirtualFinger.Touch {
        /** Something Android has a button or a gesture for: back, home, the volume... */
        void does(MouseAction action);

        /** Asks the controller keyboard to show itself; false when another keyboard is in use. */
        boolean keyboard();

        /** The shortcut that switches it off, in words; null: none. */
        String offWith();

        /** Switches it off. */
        void off();

        /** The other kind of mouse. */
        void swap();
    }

    /** The stick all the way over, at 100%: this share of the screen's width a second. */
    private static final float SPEED = 0.55f;
    private static final float SLOW = 0.3f;
    private static final float FAST = 2f;

    /** A real mouse is there within this; until then nothing shows, after that the finger does. */
    static final int WAIT_MS = 1300;
    /** A button that does something else when it is held does it after this. */
    static final int HOLD_MS = 420;
    private static final int REPEAT_AFTER_MS = 400;
    private static final int REPEAT_MS = 95;

    /** Android moves the focus within a frame or two; if it doesn't say so, go on after this. */
    private static final int LENT_MS = 90;
    private static final int AFTER_BACK_MS = 140;
    private static final int AFTER_KEYBOARD_MS = 450;
    /** It is never lent for longer than this. */
    private static final int LENT_MOST_MS = 900;
    /** With the focus away, the pointer goes on as the stick last said for this long. */
    private static final int COAST_MS = 250;
    /** Back in focus with a stick pushed, it is let go if nothing is heard of it for this long. */
    private static final int SILENT_MS = 170;

    private final Context context;
    private final Hands hands;
    private final WindowManager windows;
    private final Handler main = new Handler(Looper.getMainLooper());

    private MouseLayer layer;
    private WindowManager.LayoutParams params;
    /** null while a real mouse is waited for. */
    private Way way;
    private boolean real;
    /** Where the finger's pointer was last. */
    private final float[] place = {-1f, -1f};
    private int width;
    private int speed;
    private int shortcut;
    private boolean rightHand;

    private float px;
    private float py;
    private float sx;
    private float sy;

    /** The buttons that are down, as their keys say and as their axes do (some tell both). */
    private final Set<MouseButton> byKey = EnumSet.noneOf(MouseButton.class);
    private final Set<MouseButton> byAxis = EnumSet.noneOf(MouseButton.class);
    /** Buttons whose turn is over though they are still down: they were part of the shortcut. */
    private final Set<MouseButton> spent = EnumSet.noneOf(MouseButton.class);
    /** Pressed, and not known yet whether it is held. */
    private MouseButton undecided;
    private MouseAction repeating;

    /** The window asks for the focus (not lent, not left to the keyboard). */
    private boolean ours;
    /** The window has it. */
    private boolean here;
    private final ArrayDeque<Runnable> waiting = new ArrayDeque<>();
    private boolean asleep;

    private final Runnable handOver = this::handOver;
    private final Runnable takeBack = this::takeBack;
    private final Runnable unheard = this::rest;
    private final Runnable noReal = () -> begin(null, 0);
    private final Runnable longer = this::heldLonger;
    private final Runnable again = this::again;

    AndroidMouse(Context context, Hands hands) {
        this.context = context;
        this.hands = hands;
        windows = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }

    boolean isOn() {
        return layer != null;
    }

    boolean isReal() {
        return layer != null && real;
    }

    /** Whether its window asks for the focus now (it is not lent). */
    boolean hasFocus() {
        return ours;
    }

    float pointerX() {
        return place[0];
    }

    float pointerY() {
        return place[1];
    }

    /** realSoon: a real mouse is on its way (use); without one it is the finger's. */
    boolean start(boolean realSoon) {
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
        l.pointer.setVisibility(View.INVISIBLE);
        try {
            windows.addView(l, params);
        } catch (RuntimeException e) {
            LimeLog.warning("Android mouse: " + e);
            return false;
        }
        layer = l;
        ours = true;
        here = false;
        asleep = false;
        if (realSoon) {
            main.postDelayed(noReal, WAIT_MS);
        }
        else {
            begin(null, 0);
        }
        return true;
    }

    /** The real mouse is there; null: there is none (any more), and why, in words to show (0: no need). */
    void use(RealMouse.Link link, int why) {
        if (layer == null) {
            return;
        }
        if (link != null || real || way == null) {
            begin(link, why);
        }
        else if (why != 0) {
            layer.say(context.getString(why), 5200);
        }
    }

    private void begin(RealMouse.Link link, int why) {
        main.removeCallbacks(noReal);
        if (way != null) {
            way.stop();
        }
        real = link != null;
        layer.pointer.setVisibility(real ? View.INVISIBLE : View.VISIBLE);
        way = real ? new RealWay(link, this) : new TouchWay(context, windows, layer, hands, this, place);
        SharedPreferences prefs = PocketPrefs.prefs(context);
        readPrefs(prefs);
        // What the buttons do: long enough to read the first times, a glance after that
        String key = real ? AndroidMouseService.KEY_SEEN_REAL : AndroidMouseService.KEY_SEEN;
        int seen = prefs.getInt(key, 0);
        if (seen < 5) {
            prefs.edit().putInt(key, seen + 1).apply();
        }
        if (why != 0) {
            layer.say(context.getString(why), 5200);
        }
        else if (!asleep) {
            layer.hint(seen < 5 ? 8000 : 2600, hints(context, real, hands.offWith(), false));
        }
        aim();
    }

    /**
     * The buttons and what they do, as the note at the foot shows them: each thing once, and the
     * ones that are used most; or everything.
     */
    static String[] hints(Context c, boolean real, String off, boolean all) {
        SharedPreferences prefs = PocketPrefs.prefs(c);
        List<String> pairs = new ArrayList<>();
        Set<MouseAction> said = EnumSet.of(MouseAction.NONE);
        MouseButton[] some = {MouseButton.A, MouseButton.B, MouseButton.X, MouseButton.Y, MouseButton.L1, MouseButton.R1,
                MouseButton.L2, MouseButton.M1, MouseButton.M2};
        for (MouseButton b : all ? MouseButton.values() : some) {
            MouseAction does = MouseButtons.get(prefs, real, b, false);
            MouseAction held = all && !does.whileDown() ? MouseButtons.get(prefs, real, b, true) : MouseAction.NONE;
            if (all ? does == MouseAction.NONE && held == MouseAction.NONE : !said.add(does)) {
                continue;
            }
            String words = c.getString(does.label(real));
            pairs.add(b.cap);
            pairs.add(held == MouseAction.NONE ? words
                    : c.getString(R.string.pocket_am_hint_held, words, c.getString(held.label(real))));
        }
        pairs.add(rightHanded(prefs) ? "LS" : "RS");
        pairs.add(c.getString(real ? R.string.pocket_am_hint_wheel : R.string.pocket_am_hint_scroll));
        if (off != null) {
            pairs.add(off);
            pairs.add(c.getString(R.string.pocket_am_hint_off));
        }
        return pairs.toArray(new String[0]);
    }

    private static boolean rightHanded(SharedPreferences prefs) {
        return prefs.getInt(AndroidMouseService.KEY_STICK, 0) == 1;
    }

    void readPrefs(SharedPreferences prefs) {
        speed = prefs.getInt(AndroidMouseService.KEY_SPEED, 100);
        shortcut = prefs.getInt(AndroidMouseService.KEY_SHORTCUT, MouseShortcut.STICKS);
        rightHand = rightHanded(prefs);
        if (way != null) {
            way.size(AndroidMouseService.sizeOf(prefs.getInt(AndroidMouseService.KEY_SIZE, 1)));
        }
    }

    void stop() {
        if (layer == null) {
            return;
        }
        final MouseLayer l = layer;
        main.removeCallbacksAndMessages(null);
        if (way != null) {
            way.stop();
            way = null;
        }
        px = py = sx = sy = 0f;
        byKey.clear();
        byAxis.clear();
        spent.clear();
        undecided = null;
        repeating = null;
        waiting.clear();
        real = false;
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

    @Override
    public void lend(Runnable then) {
        if (layer == null) {
            return;
        }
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

    @Override
    public void takeBackIn(int ms) {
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
        main.removeCallbacks(unheard);
        if (!has) {
            main.postDelayed(unheard, COAST_MS);
            if (!waiting.isEmpty()) {
                handOver();
            }
        }
        else if (pushed() || !byAxis.isEmpty()) {
            // If it was let go meanwhile nobody says so: no word of it soon, and it is
            main.postDelayed(unheard, SILENT_MS);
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
            forget();
            rest();
            if (way != null) {
                way.rest();
            }
            if (ours) {
                setFocus(false);
            }
            layer.fade(0.15f);
        }
        else {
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
        trigger(MouseButton.L2, Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)));
        trigger(MouseButton.R2, Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)));
        float hx = e.getAxisValue(MotionEvent.AXIS_HAT_X);
        float hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
        axis(MouseButton.LEFT, hx < -0.5f);
        axis(MouseButton.RIGHT, hx > 0.5f);
        axis(MouseButton.UP, hy < -0.5f);
        axis(MouseButton.DOWN, hy > 0.5f);
        float lx = e.getAxisValue(MotionEvent.AXIS_X);
        float ly = e.getAxisValue(MotionEvent.AXIS_Y);
        float rx = e.getAxisValue(ax);
        float ry = e.getAxisValue(ay);
        if (rightHand) {
            sticks(rx, ry, lx, ly);
        }
        else {
            sticks(lx, ly, rx, ry);
        }
        return true;
    }

    /** Where the sticks are, the pointer's and the wheel's: -1..1 each way (down and right are 1). */
    void sticks(float pointX, float pointY, float scrollX, float scrollY) {
        main.removeCallbacks(unheard);
        px = pointX;
        py = pointY;
        sx = scrollX;
        sy = scrollY;
        aim();
    }

    private boolean pushed() {
        return StickMotion.share(length(px, py)) > 0f || StickMotion.share(length(sx, sy)) > 0f;
    }

    private static float length(float a, float b) {
        return (float) Math.sqrt(a * a + b * b);
    }

    /** The sticks and what else only the focus tells of are as if let go. */
    private void rest() {
        px = py = sx = sy = 0f;
        for (MouseButton b : EnumSet.copyOf(byAxis)) {
            axis(b, false);
        }
        aim();
    }

    @SuppressWarnings("deprecation")
    private int width() {
        if (layer.getWidth() > 0) {
            return layer.getWidth();
        }
        if (width == 0) {
            Point size = new Point();
            windows.getDefaultDisplay().getRealSize(size);
            width = size.x;
        }
        return width;
    }

    private void aim() {
        if (way == null || layer == null) {
            return;
        }
        if (asleep) {
            way.aim(0f, 0f, false);
            way.scroll(0f, 0f, 1f, false);
            return;
        }
        boolean slowly = wanted(MouseAction.SLOW);
        boolean quickly = !slowly && wanted(MouseAction.FAST);
        float length = length(px, py);
        float share = StickMotion.share(length);
        float full = share <= 0f ? 0f : share / length * width() * SPEED * speed / 100f * (slowly ? SLOW : quickly ? FAST : 1f);
        way.aim(px * full, py * full, !slowly && length >= StickMotion.EDGE);
        float x = (wanted(MouseAction.WHEEL_RIGHT) ? 1f : 0f) - (wanted(MouseAction.WHEEL_LEFT) ? 1f : 0f);
        float y = (wanted(MouseAction.WHEEL_DOWN) ? 1f : 0f) - (wanted(MouseAction.WHEEL_UP) ? 1f : 0f);
        boolean button = x != 0f || y != 0f;
        // One way at a time, so a page never drifts sideways
        way.scroll(button ? x : Math.abs(sx) > Math.abs(sy) ? sx : 0f, button ? (x != 0f ? 0f : y) : Math.abs(sx) > Math.abs(sy) ? 0f : sy,
                slowly ? 0.4f : quickly ? 1.6f : 1f, button);
    }

    // ---- The buttons ----------------------------------------------------------------------

    /** The key it counts as: the ones set as M1 and M2 in the settings are those here too. */
    static int codeOf(Context c, KeyEvent e) {
        int code = e.getKeyCode();
        MouseButton plain = MouseButton.of(code);
        if ((plain == null || plain == MouseButton.M1 || plain == MouseButton.M2) && code != KeyEvent.KEYCODE_BACK) {
            if (PocketPrefs.matchesHotkey(PocketPrefs.getMenuHotkey(c), e)) {
                return MouseButton.M1.code;
            }
            if (PocketPrefs.matchesHotkey(PocketPrefs.getM2Hotkey(c), e)) {
                return MouseButton.M2.code;
            }
        }
        return code;
    }

    @Override
    public boolean button(KeyEvent e) {
        return key(codeOf(context, e), e.getAction() == KeyEvent.ACTION_DOWN, e.getRepeatCount() > 0);
    }

    /** A button: true when it is the mouse's (no app gets it then). */
    boolean key(int code, boolean down, boolean repeat) {
        if (layer == null || asleep) {
            return false;
        }
        if (code == KeyEvent.KEYCODE_BACK) {
            // (the handheld's own Back)
            if (down && !repeat) {
                act(MouseAction.BACK);
            }
            return true;
        }
        MouseButton b = MouseButton.of(code);
        if (b == null) {
            return false;
        }
        if (!repeat) {
            if (down && byKey.remove(b)) {
                changed(b, true); // (nobody said that it was let go)
            }
            boolean was = isDown(b);
            if (down) {
                byKey.add(b);
            }
            else {
                byKey.remove(b);
            }
            changed(b, was);
        }
        return true;
    }

    private void trigger(MouseButton b, float how) {
        axis(b, how > (byAxis.contains(b) ? 0.25f : 0.45f));
    }

    private void axis(MouseButton b, boolean down) {
        boolean was = isDown(b);
        if (down ? byAxis.add(b) : byAxis.remove(b)) {
            changed(b, was);
        }
    }

    private boolean isDown(MouseButton b) {
        return byKey.contains(b) || byAxis.contains(b);
    }

    private MouseAction given(MouseButton b, boolean whenHeld) {
        return MouseButtons.get(PocketPrefs.prefs(context), real, b, whenHeld);
    }

    /** A button that does this is down. */
    private boolean wanted(MouseAction a) {
        for (MouseButton b : MouseButton.values()) {
            if (isDown(b) && given(b, false) == a) {
                return true;
            }
        }
        return false;
    }

    private void changed(MouseButton b, boolean was) {
        boolean down = isDown(b);
        if (down == was || way == null || layer == null || asleep) {
            return;
        }
        if (down && !waiting.isEmpty()) {
            handOver(); // (what came before goes first)
        }
        if (down && MouseShortcut.uses(shortcut, b) && shortcut == MouseShortcut.STICKS
                && isDown(MouseButton.L3) && isDown(MouseButton.R3)) {
            // Both sticks: that is how it is switched off, and nothing else
            undecided = null;
            stopRepeating();
            main.removeCallbacks(longer);
            spent.add(MouseButton.L3);
            spent.add(MouseButton.R3);
            return;
        }
        if (!down && spent.remove(b)) {
            return;
        }
        boolean switches = MouseShortcut.uses(shortcut, b);
        MouseAction does = given(b, false);
        if (does.whileDown()) {
            int click = does == MouseAction.CLICK ? Way.LEFT : does == MouseAction.MENU ? Way.RIGHT
                    : does == MouseAction.MIDDLE ? Way.MIDDLE : -1;
            if (click < 0) {
                aim();
            }
            else if (!switches) {
                way.button(click, down);
            }
            else if (!down) {
                // Held it switches the mouse off, so it only clicks once it is let go
                way.click(click, 1);
            }
            return;
        }
        if (!down) {
            stopRepeating();
            if (undecided == b) {
                undecided = null;
                main.removeCallbacks(longer);
                act(does);
            }
            return;
        }
        boolean alone = shortcut == MouseShortcut.STICKS || !switches; // (one stick held is not the shortcut)
        boolean hold = alone && given(b, true) != MouseAction.NONE;
        if (switches || hold) {
            decide();
            undecided = b;
            if (hold) {
                main.postDelayed(longer, HOLD_MS);
            }
            return;
        }
        act(does);
        if (does.repeats()) {
            repeating = does;
            main.postDelayed(again, REPEAT_AFTER_MS);
        }
    }

    /** Another button is pressed: the one before was only pressed too. */
    private void decide() {
        MouseButton before = undecided;
        undecided = null;
        main.removeCallbacks(longer);
        if (before != null) {
            act(given(before, false));
        }
    }

    private void heldLonger() {
        MouseButton b = undecided;
        undecided = null;
        if (b != null && layer != null && !asleep) {
            act(given(b, true));
        }
    }

    private void again() {
        if (repeating != null && layer != null) {
            act(repeating);
            main.postDelayed(again, REPEAT_MS);
        }
    }

    private void stopRepeating() {
        repeating = null;
        main.removeCallbacks(again);
    }

    /** Nothing more comes of the buttons that are down. */
    private void forget() {
        stopRepeating();
        undecided = null;
        main.removeCallbacks(longer);
        byKey.clear();
    }

    private void act(MouseAction a) {
        switch (a) {
            case NONE:
                break;
            case DOUBLE:
                way.click(Way.LEFT, 2);
                break;
            case FORWARD:
                way.click(Way.FORWARD, 1);
                break;
            case GRIP:
                boolean on = !way.isDown(Way.LEFT);
                way.button(Way.LEFT, on);
                layer.say(context.getString(on ? R.string.pocket_am_grip_on : R.string.pocket_am_grip_off), 1600);
                break;
            case BACK:
                lend(() -> {
                    hands.does(MouseAction.BACK);
                    takeBackIn(AFTER_BACK_MS);
                });
                break;
            case KEYBOARD:
                lend(() -> {
                    if (!hands.keyboard() && layer != null) {
                        layer.say(context.getString(R.string.pocket_am_other_keyboard), 3200);
                    }
                    takeBackIn(AFTER_KEYBOARD_MS);
                });
                break;
            case HELP:
                layer.hint(12000, hints(context, real, hands.offWith(), true));
                break;
            case SWAP:
                hands.swap();
                break;
            case OFF:
                hands.off();
                break;
            default:
                if (a.key != 0) {
                    way.key(a.modifiers, a.key);
                }
                else {
                    hands.does(a);
                }
                break;
        }
    }
}
