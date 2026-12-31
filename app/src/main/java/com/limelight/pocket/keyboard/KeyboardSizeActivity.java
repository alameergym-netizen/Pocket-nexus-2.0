package com.limelight.pocket.keyboard;

import android.content.Context;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ConsoleActivity;
import com.limelight.pocket.DockMode;
import com.limelight.pocket.PocketSounds;
import com.limelight.pocket.ui.ConsoleScreen;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketMotion;
import com.limelight.pocket.ui.Skin;

/**
 * The keyboard's size and place, changed on the keyboard itself: it is on the screen as large as
 * it is over any app, and its edges and corners are dragged (or pushed with the left stick) until
 * it suits. The handheld's own screen and a TV each keep theirs (L1 and R1 go from one to the
 * other). Everything is kept as it is changed.
 */
public class KeyboardSizeActivity extends ConsoleActivity {

    /** The sticks, all the way over: this many dp a second. */
    private static final float SPEED = 420f;

    private KeyboardView keys;
    private View head;
    private Skin skin;
    private float d;
    private boolean tv;
    private final TextView[] tabs = new TextView[2];
    private TextView sizeName;

    /** What a finger has hold of: edges, or the panel itself. */
    private int edges;
    private boolean moving;
    private float gripX;
    private float gripY;

    private float growX;
    private float growY;
    private float goX;
    private float goY;
    private long last;
    private final Runnable pace = new Runnable() {
        @Override
        public void run() {
            boolean pushed = growX != 0f || growY != 0f || goX != 0f || goY != 0f;
            if (!pushed) {
                last = 0;
                keys.savePlace();
                return;
            }
            long now = PocketMotion.now();
            float way = last == 0 ? 0f : SPEED * density() * Math.max(0f, Math.min(0.05f, (now - last) / 1000f));
            last = now;
            if (growX != 0f || growY != 0f) {
                keys.grow(growX * way, -growY * way);
            }
            if (goX != 0f || goY != 0f) {
                keys.nudge(goX * way * 1.6f, goY * way * 1.6f);
            }
            changed();
            keys.postOnAnimation(this);
        }
    };

    /** The size that counts now, in words, for the settings. */
    public static String says(Context c) {
        KeyboardPlace now = KeyboardPlace.now(c);
        String name = c.getString(name(now.size()));
        return now.tv ? c.getString(R.string.pocket_kse_on_tv, name) : name;
    }

    private static int name(int size) {
        return size == KeyboardPlace.SMALL ? R.string.pocket_kb_size_small
                : size == KeyboardPlace.LARGE ? R.string.pocket_kb_size_large
                : size == KeyboardPlace.OWN ? R.string.pocket_kse_own : R.string.pocket_kb_size_medium;
    }

    @Override
    protected boolean allowsAutoResume() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        d = getResources().getDisplayMetrics().density;
        ConsoleScreen screen = ConsoleScreen.stage(this);
        skin = screen.skin;

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(30), dp(20), dp(30), 0);
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.TOP);
        line.addView(screen.header(getString(R.string.pocket_kse_title), getString(R.string.pocket_kse_how)),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        line.addView(tabBar());
        top.addView(line);
        LinearLayout does = new LinearLayout(this);
        does.setGravity(Gravity.CENTER_VERTICAL);
        sizeName = word();
        does.addView(button("X", sizeName, this::nextSize));
        TextView reset = word();
        reset.setText(R.string.pocket_kse_reset);
        does.addView(button("Y", reset, this::reset));
        TextView done = word();
        done.setText(R.string.pocket_kb_done);
        does.addView(button("B", done, this::finish));
        top.addView(does);
        head = top;
        screen.main.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // As large as it is over any app: the app's own scale doesn't count for it
        keys = new KeyboardView(getApplicationContext(), key -> { });
        keys.setGreeting(true);
        keys.setOffers(true);
        keys.setPreview("", "", true);
        keys.setEnterLabel(getString(R.string.pocket_kb_search));
        keys.setPlaceholder(getString(R.string.pocket_kse_title));
        FrameLayout hand = new FrameLayout(this) {
            @Override
            public boolean onInterceptTouchEvent(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                return touch(e);
            }
        };
        hand.addView(keys, ConsoleScreen.fill());
        screen.main.addView(hand, ConsoleScreen.fill());
        setContentView(screen.root);
        go(DockMode.isDocked(this));
        keys.setSizing(true);
    }

    @Override
    protected void playEntrance(boolean fromBoot) {
        if (com.limelight.pocket.PocketPrefs.animationsEnabled(this)) {
            PocketMotion.arrive(head, 60, 0, -14, 1f);
        }
    }

    private float density() {
        return keys.getResources().getDisplayMetrics().density;
    }

    private TextView word() {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        t.setTypeface(PocketFonts.semibold());
        t.setTextColor(skin.text);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        return t;
    }

    private LinearLayout pill() {
        LinearLayout p = new LinearLayout(this);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setTag("glass");
        return p;
    }

    private View cap(String button, int before, int after) {
        TextView key = keyCap(this, skin, button);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) key.getLayoutParams();
        lp.setMarginStart(dp(before));
        lp.setMarginEnd(dp(after));
        key.setLayoutParams(lp);
        return key;
    }

    private View button(String key, TextView says, Runnable does) {
        LinearLayout p = pill();
        p.addView(cap(key, 7, 7));
        p.addView(says);
        p.setPadding(0, 0, dp(13), 0);
        p.setOnClickListener(v -> does.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        lp.setMarginEnd(dp(8));
        p.setLayoutParams(lp);
        return p;
    }

    /** The handheld or a TV. */
    private View tabBar() {
        LinearLayout p = pill();
        p.addView(cap("L1", 7, 4));
        for (int i = 0; i < 2; i++) {
            final boolean forTv = i == 1;
            TextView t = word();
            t.setText(forTv ? R.string.pocket_kse_tv : R.string.pocket_kse_handheld);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(12), 0, dp(12), 0);
            t.setOnClickListener(v -> go(forTv));
            tabs[i] = t;
            p.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(24)));
        }
        p.addView(cap("R1", 4, 7));
        p.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));
        return p;
    }

    private void go(boolean forTv) {
        if (keys.sizing()) {
            keys.savePlace();
        }
        tv = forTv;
        keys.usePlace(KeyboardPlace.read(PocketKeyboardService.prefs(this), tv, DockMode.safeAreaDp(this)));
        for (int i = 0; i < 2; i++) {
            boolean on = (i == 1) == tv;
            tabs[i].setTextColor(on ? skin.onPrimary : skin.text);
            GradientDrawable face = null;
            if (on) {
                face = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{skin.primaryA, skin.primaryB});
                face.setCornerRadius(dp(12));
            }
            tabs[i].setBackground(face);
        }
        changed();
    }

    private void nextSize() {
        int now = keys.place().size();
        keys.place().size(now >= KeyboardPlace.LARGE ? KeyboardPlace.SMALL : now + 1);
        again();
    }

    private void reset() {
        keys.place().reset();
        again();
    }

    private void again() {
        keys.usePlace(keys.place());
        keys.savePlace();
        PocketSounds.play(this, PocketSounds.TOGGLE_ON);
        changed();
    }

    /** Says the size; the words at the top give way to a keyboard that reaches them. */
    private void changed() {
        sizeName.setText(getString(R.string.pocket_kse_size, getString(name(keys.place().size()))));
        boolean under = head.getHeight() > 0 && keys.panelRect().top < head.getBottom();
        head.setAlpha(under ? 0.25f : 1f);
    }

    // ---- Touch --------------------------------------------------------------------------

    /** Which edges a finger here takes hold of: one, or two at a corner; 0: none. */
    static int edgesAt(RectF panel, float x, float y, float outside, float inside) {
        if (x < panel.left - outside || x > panel.right + outside || y < panel.top - outside || y > panel.bottom + outside) {
            return 0;
        }
        int e = x < panel.left + inside ? KeyboardPlace.LEFT : x > panel.right - inside ? KeyboardPlace.RIGHT : 0;
        return e | (y < panel.top + inside ? KeyboardPlace.TOP : y > panel.bottom - inside ? KeyboardPlace.BOTTOM : 0);
    }

    private boolean touch(MotionEvent e) {
        RectF p = keys.panelRect();
        float atX = (edges & KeyboardPlace.RIGHT) != 0 ? p.right : p.left;
        float atY = (edges & KeyboardPlace.BOTTOM) != 0 ? p.bottom : p.top;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                edges = edgesAt(p, e.getX(), e.getY(), 30 * d, 22 * d);
                moving = edges == 0 && p.contains(e.getX(), e.getY());
                gripX = e.getX() - ((edges & KeyboardPlace.RIGHT) != 0 ? p.right : p.left);
                gripY = e.getY() - ((edges & KeyboardPlace.BOTTOM) != 0 ? p.bottom : p.top);
                return edges != 0 || moving;
            case MotionEvent.ACTION_MOVE:
                // Where the finger has it, whatever it could not follow on the way
                if (edges != 0) {
                    keys.dragEdges(edges, e.getX() - gripX - atX, e.getY() - gripY - atY);
                }
                else if (moving) {
                    keys.nudge(e.getX() - gripX - atX, e.getY() - gripY - atY);
                }
                changed();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                edges = 0;
                moving = false;
                keys.savePlace();
                return true;
            default:
                return true;
        }
    }

    // ---- The controller -------------------------------------------------------------------

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK
                || e.getActionMasked() != MotionEvent.ACTION_MOVE) {
            return super.dispatchGenericMotionEvent(e);
        }
        boolean was = growX != 0f || growY != 0f || goX != 0f || goY != 0f;
        growX = PocketKeyboardService.stickCurve(e.getAxisValue(MotionEvent.AXIS_X));
        growY = PocketKeyboardService.stickCurve(e.getAxisValue(MotionEvent.AXIS_Y));
        goX = PocketKeyboardService.stickCurve(e.getAxisValue(MotionEvent.AXIS_Z));
        goY = PocketKeyboardService.stickCurve(e.getAxisValue(MotionEvent.AXIS_RZ));
        if (!was && (growX != 0f || growY != 0f || goX != 0f || goY != 0f)) {
            keys.removeCallbacks(pace);
            keys.postOnAnimation(pace);
        }
        float hx = e.getAxisValue(MotionEvent.AXIS_HAT_X);
        float hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
        // (a D-pad told as a hat comes back as key presses when nobody takes it)
        return hx == 0f && hy == 0f || super.dispatchGenericMotionEvent(e);
    }

    private void step(float dw, float dh) {
        keys.grow(dw * density(), dh * density());
        keys.savePlace();
        changed();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean first = down && e.getRepeatCount() == 0;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) {
                    step(e.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT ? -8 : 8, 0);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) {
                    step(0, e.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP ? 5 : -5);
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_L1:
            case KeyEvent.KEYCODE_BUTTON_R1:
                if (first) {
                    go(!tv);
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_X:
                if (first) {
                    nextSize();
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_Y:
                if (first) {
                    reset();
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
                if (first) {
                    PocketSounds.play(this, PocketSounds.BACK);
                    finish();
                }
                return true;
            default:
                return super.dispatchKeyEvent(e);
        }
    }

    @Override
    protected void onPause() {
        keys.savePlace();
        super.onPause();
    }
}
