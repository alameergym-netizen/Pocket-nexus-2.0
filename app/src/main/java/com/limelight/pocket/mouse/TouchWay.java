package com.limelight.pocket.mouse;

import android.content.Context;
import android.graphics.Point;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import androidx.annotation.RequiresApi;

import com.limelight.binding.input.StickMotion;

/**
 * The mouse as a finger: a pointer we draw ourselves, and Android touches the screen where it
 * stands. Left is a tap (held and moved: a drag), right a long press, and the wheel is another
 * finger that drags the page.
 */
@RequiresApi(Build.VERSION_CODES.O)
final class TouchWay implements Way {

    /** Scrolling with the stick all the way over: this many screen heights a second. */
    private static final float PAGE_SPEED = 1.9f;
    /** A button scrolls like the stick pushed this far. */
    private static final float BUTTON = 0.72f;
    /** The pointer goes this far with the button down before it is a drag and not a tap. */
    private static final float DRAG_DP = 11f;
    /** A page's finger starts with a jump this long: Android holds a page still for the first bit. */
    private static final float SLOP_DP = 9f;
    /** The finger rests this long before it leaves a page, so the page stops where it is. */
    private static final float PAGE_REST_S = 0.07f;
    private static final int AFTER_TAP_MS = 60;
    /** Between two taps in a row. */
    private static final int BETWEEN_MS = 70;
    private static final int FADE_AFTER_MS = 4000;

    private static final int NOTHING = -1;

    private final MouseLayer layer;
    private final Focus focus;
    private final WindowManager windows;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final VirtualFinger finger;
    private final StickMotion motion = new StickMotion();
    private final PageDrag drag = new PageDrag();
    private final int[] corner = new int[2];
    private final float d;
    /** Where the pointer is; kept by who made us, so it comes back where it left. */
    private final float[] at;
    private int w;
    private int h;

    private boolean ticking;
    private long last;
    private int held = NOTHING;
    private float pressX;
    private float pressY;
    private long stayUntil;
    private boolean dragging;

    private float pageX;
    private float pageY;
    private boolean paging;
    private float pageRest;

    private long movedAt = SystemClock.uptimeMillis();
    private boolean faded;
    private boolean over;

    private final Choreographer.FrameCallback frame = this::onFrame;
    private final Runnable letGo = this::letGo;
    private final Runnable fade = this::fadeWhenStill;

    TouchWay(Context context, WindowManager windows, MouseLayer layer, VirtualFinger.Touch touch, Focus focus, float[] at) {
        this.windows = windows;
        this.layer = layer;
        this.focus = focus;
        this.at = at;
        finger = new VirtualFinger(touch);
        d = context.getResources().getDisplayMetrics().density;
        measure();
        if (at[0] < 0f) {
            at[0] = w / 2f;
            at[1] = h / 2f;
        }
        layer.pointer.place(at[0], at[1]);
        main.postDelayed(fade, FADE_AFTER_MS);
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

    @Override
    public void size(float size) {
        layer.pointer.setSize(size);
    }

    @Override
    public void rest() {
        letGo();
        aim(0f, 0f, false);
        scroll(0f, 0f, 1f, false);
    }

    @Override
    public void stop() {
        over = true;
        main.removeCallbacksAndMessages(null);
        Choreographer.getInstance().removeFrameCallback(frame);
        ticking = false;
        if (held != NOTHING || paging) {
            finger.up(null);
        }
        held = NOTHING;
        paging = false;
        motion.stop();
    }

    // ---- The pointer -----------------------------------------------------------------------

    @Override
    public void aim(float x, float y, boolean runs) {
        motion.aim(x, y, runs);
        if (!motion.still()) {
            tick();
        }
    }

    private void tick() {
        if (!ticking && !over) {
            ticking = true;
            Choreographer.getInstance().postFrameCallback(frame);
        }
    }

    private void onFrame(long nanos) {
        ticking = false;
        if (over) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        float s = last == 0 || nanos <= last ? 1f / 120f : Math.min(0.05f, (nanos - last) / 1e9f);
        last = nanos;
        motion.step(s);
        float dx = motion.allX();
        float dy = motion.allY();
        if (dx != 0f || dy != 0f) {
            measure();
            at[0] = Math.max(0f, Math.min(w - 1, at[0] + dx));
            at[1] = Math.max(0f, Math.min(h - 1, at[1] + dy));
            layer.pointer.place(at[0], at[1]);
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
        if (over || faded) {
            return;
        }
        long still = SystemClock.uptimeMillis() - movedAt;
        if (still < FADE_AFTER_MS || held != NOTHING) {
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

    @Override
    public boolean isDown(int which) {
        return held == which;
    }

    @Override
    public void button(int which, boolean down) {
        if (which != LEFT && which != RIGHT) {
            return;
        }
        if (!down) {
            if (held == which) {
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
        leavePage();
        held = which;
        dragging = false;
        pressX = at[0];
        pressY = at[1];
        stayUntil = which == RIGHT ? SystemClock.uptimeMillis() + ViewConfiguration.getLongPressTimeout() + 150 : 0;
        measure();
        wake(SystemClock.uptimeMillis());
        layer.pointer.press(true);
        finger.down(onScreenX(at[0]), onScreenY(at[1]));
    }

    private void letGo() {
        main.removeCallbacks(letGo);
        if (held == NOTHING) {
            return;
        }
        held = NOTHING;
        layer.pointer.press(false);
        if (dragging) {
            finger.up(null);
            return;
        }
        // The end of a tap is what an app acts on: it has the focus by then
        layer.pointer.ring();
        focus.lend(() -> finger.up(() -> focus.takeBackIn(AFTER_TAP_MS)));
    }

    @Override
    public void click(int which, int times) {
        if (which == RIGHT) {
            button(RIGHT, true);
            button(RIGHT, false); // (it stays down for as long as a long press takes)
            return;
        }
        if (which != LEFT || held != NOTHING) {
            return;
        }
        leavePage();
        measure();
        wake(SystemClock.uptimeMillis());
        layer.pointer.ring();
        focus.lend(() -> tap(times));
    }

    private void tap(int times) {
        finger.down(onScreenX(at[0]), onScreenY(at[1]));
        finger.up(() -> {
            if (times > 1 && !over) {
                main.postDelayed(() -> tap(times - 1), BETWEEN_MS);
            }
            else {
                focus.takeBackIn(AFTER_TAP_MS);
            }
        });
    }

    @Override
    public void key(int modifiers, int key) {
    }

    /** With the button held, the finger goes where the pointer does once that is clearly meant. */
    private void follow(long now) {
        if (held == NOTHING || now < stayUntil) {
            return;
        }
        float dx = at[0] - pressX;
        float dy = at[1] - pressY;
        if (!dragging && Math.sqrt(dx * dx + dy * dy) > DRAG_DP * d) {
            dragging = true;
        }
        if (dragging) {
            finger.move(onScreenX(at[0]), onScreenY(at[1]));
        }
    }

    // ---- Pages -----------------------------------------------------------------------------

    @Override
    public void scroll(float x, float y, float times, boolean button) {
        boolean across = Math.abs(x) > Math.abs(y);
        float push = Math.abs(across ? x : y);
        float speed = StickMotion.share(button ? push * BUTTON : push) * PAGE_SPEED * h * times;
        // The finger goes against the stick
        pageX = across ? -Math.signum(x) * speed : 0f;
        pageY = across ? 0f : -Math.signum(y) * speed;
        if (pageX != 0f || pageY != 0f || paging) {
            tick();
        }
    }

    private void leavePage() {
        if (paging) {
            paging = false;
            finger.up(null);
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
                leavePage();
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
        drag.begin(at[0], at[1], pageX, pageY, w, h);
        finger.down(onScreenX(drag.x), onScreenY(drag.y));
        drag.x += Math.signum(pageX) * SLOP_DP * d;
        drag.y += Math.signum(pageY) * SLOP_DP * d;
        finger.move(onScreenX(drag.x), onScreenY(drag.y));
    }
}
