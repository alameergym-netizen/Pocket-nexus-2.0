package com.limelight.pocket.mouse;

import android.os.Handler;
import android.os.Looper;

import com.limelight.binding.input.StickMotion;

/**
 * The mouse as Android's own: the helper (MouseHelper) holds one, and moves and clicks it as it is
 * told here. The pointer is Android's, and so is everything apps do for a mouse: they see it pass
 * over them, a right click opens their menus, the wheel turns.
 */
final class RealWay implements Way {
    private static final int AFTER_CLICK_MS = 60;
    /** A key goes to who has the focus: the app keeps it until the key is up again. */
    private static final int AFTER_KEY_MS = 170;
    private static final int CLICK_MS = 36;
    private static final int BETWEEN_MS = 70;

    /** The wheel, in notches a second: the stick just pushed, and all the way over. */
    private static final float SLOWEST = 3f;
    private static final float FASTEST = 22f;
    /** A button turns it by one notch; held, it goes on after a moment. */
    private static final float BUTTON = 10f;
    private static final int BUTTON_PAUSE_MS = 330;

    private final RealMouse.Link link;
    private final Focus focus;
    private final Handler main = new Handler(Looper.getMainLooper());
    private int down;
    private float toX;
    private float toY;
    private boolean running;
    private float wheelUp;
    private float wheelRight;

    RealWay(RealMouse.Link link, Focus focus) {
        this.link = link;
        this.focus = focus;
    }

    private static int bits(float v) {
        return Float.floatToIntBits(v);
    }

    @Override
    public void aim(float x, float y, boolean runs) {
        if (x != toX || y != toY || runs != running) {
            toX = x;
            toY = y;
            running = runs;
            link.tell(MouseHand.AIM, bits(x), bits(y), runs ? 1 : 0);
        }
    }

    @Override
    public void scroll(float x, float y, float times, boolean button) {
        boolean across = Math.abs(x) > Math.abs(y);
        float share = StickMotion.share(Math.abs(across ? x : y));
        float rate = share <= 0f ? 0f : (button ? BUTTON : SLOWEST + (FASTEST - SLOWEST) * share) * times;
        float right = across ? Math.signum(x) * rate : 0f;
        float up = across ? 0f : -Math.signum(y) * rate;
        if (right != wheelRight || up != wheelUp) {
            wheelRight = right;
            wheelUp = up;
            link.tell(MouseHand.WHEEL, bits(up), bits(right), button ? BUTTON_PAUSE_MS : 0);
        }
    }

    private void set(int buttons) {
        if (buttons != down) {
            down = buttons;
            link.tell(MouseHand.BUTTONS, buttons, 0, 0);
        }
    }

    @Override
    public boolean isDown(int which) {
        return (down & 1 << which) != 0;
    }

    @Override
    public void button(int which, boolean isDown) {
        if (isDown) {
            set(down | 1 << which);
        }
        else if (isDown(which)) {
            // The end of a click is what an app acts on: it has the focus by then
            focus.lend(() -> {
                set(down & ~(1 << which));
                focus.takeBackIn(AFTER_CLICK_MS);
            });
        }
    }

    @Override
    public void click(int which, int times) {
        focus.lend(() -> press(which, times));
    }

    private void press(int which, int times) {
        set(down | 1 << which);
        main.postDelayed(() -> {
            set(down & ~(1 << which));
            if (times > 1) {
                main.postDelayed(() -> press(which, times - 1), BETWEEN_MS);
            }
            else {
                focus.takeBackIn(AFTER_CLICK_MS);
            }
        }, CLICK_MS);
    }

    @Override
    public void key(int modifiers, int key) {
        focus.lend(() -> {
            link.tell(MouseHand.KEY, modifiers, key, 0);
            focus.takeBackIn(AFTER_KEY_MS);
        });
    }

    @Override
    public void size(float size) {
        // (the pointer is Android's)
    }

    @Override
    public void rest() {
        aim(0f, 0f, false);
        scroll(0f, 0f, 1f, false);
        set(0);
    }

    @Override
    public void stop() {
        main.removeCallbacksAndMessages(null);
        rest();
    }
}
