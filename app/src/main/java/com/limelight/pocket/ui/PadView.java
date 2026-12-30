package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.view.KeyEvent;
import android.view.View;

import com.limelight.pocket.PocketPrefs;

import java.util.Locale;

/**
 * A drawing of a handheld that does what the real one does: a button is lit for as long as it is
 * held, the sticks lean, the triggers fill. Each stick's own numbers stand under it, in amber
 * when it rests away from the middle. What its screen says is a view of the screen it is on.
 */
public final class PadView extends View {
    public static final int A = 0;
    public static final int B = 1;
    public static final int X = 2;
    public static final int Y = 3;
    public static final int UP = 4;
    public static final int DOWN = 5;
    public static final int LEFT = 6;
    public static final int RIGHT = 7;
    public static final int L1 = 8;
    public static final int R1 = 9;
    public static final int L2 = 10;
    public static final int R2 = 11;
    public static final int L3 = 12;
    public static final int R3 = 13;
    public static final int SELECT = 14;
    public static final int START = 15;
    public static final int HOME = 16;
    public static final int BACK = 17;
    public static final int M1 = 18;
    public static final int M2 = 19;
    private static final int PARTS = 20;

    /** How wide it is for its height, and the room above and below it (of its height). */
    private static final float WIDE = 2.2f;
    private static final float EDGE = 0.17f;
    /** Its screen, of its width. */
    private static final float SCREEN = 0.52f;

    /** A stick is still after this long, and off the middle from here on. */
    private static final long STILL_MS = 1200;
    private static final float OFF = 0.05f;

    private final boolean[] held = new boolean[PARTS];
    private final Spring[] lit = new Spring[PARTS];
    private final float[] stick = new float[4];
    private final long[] movedAt = new long[2];
    private final String[] numbers = {"", ""};
    private float pullL;
    private float pullR;

    private final Skin skin;
    private final float d;
    /** A and B, X and Y the way this handheld has them printed. */
    private final boolean swapped = aOnTheRight(Build.MANUFACTURER + " " + Build.BRAND + " " + Build.MODEL);
    private final int button;
    private final int cap;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint words = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF part = new RectF();
    private long lastFrame;

    public PadView(Context c) {
        super(c);
        skin = Skin.of(c);
        d = c.getResources().getDisplayMetrics().density;
        button = Skin.mix(0xFF000000 | skin.panel, 0xFF000000, 0.42f);
        cap = Skin.mix(0xFF000000 | skin.panelHi, 0xFFFFFFFF, 0.16f);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, d));
        glow.setStyle(Paint.Style.STROKE);
        words.setTextAlign(Paint.Align.CENTER);
        words.setTypeface(PocketFonts.semibold());
        for (int i = 0; i < PARTS; i++) {
            lit[i] = new Spring(420f, 1f, 0f);
        }
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        sticks(0f, 0f, 0f, 0f);
    }

    /** Retroid prints A on the right and X on top; most others A at the bottom and Y on top. */
    static boolean aOnTheRight(String maker) {
        return maker.toLowerCase(Locale.ROOT).contains("retroid");
    }

    /** Which part of it a key is; -1: none that is drawn. */
    public static int of(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_A:
                return A;
            case KeyEvent.KEYCODE_BUTTON_B:
                return B;
            case KeyEvent.KEYCODE_BUTTON_X:
                return X;
            case KeyEvent.KEYCODE_BUTTON_Y:
                return Y;
            case KeyEvent.KEYCODE_DPAD_UP:
                return UP;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return RIGHT;
            case KeyEvent.KEYCODE_BUTTON_L1:
                return L1;
            case KeyEvent.KEYCODE_BUTTON_R1:
                return R1;
            case KeyEvent.KEYCODE_BUTTON_L2:
                return L2;
            case KeyEvent.KEYCODE_BUTTON_R2:
                return R2;
            case KeyEvent.KEYCODE_BUTTON_THUMBL:
                return L3;
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
                return R3;
            case KeyEvent.KEYCODE_BUTTON_SELECT:
                return SELECT;
            case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_MENU:
                return START;
            case KeyEvent.KEYCODE_HOME:
            case KeyEvent.KEYCODE_BUTTON_MODE:
                return HOME;
            case KeyEvent.KEYCODE_BACK:
                return BACK;
            default:
                return -1;
        }
    }

    /** A button goes down or comes up. */
    public void press(int part, boolean down) {
        if (part < 0 || part >= PARTS || held[part] == down) {
            return;
        }
        held[part] = down;
        lit[part].target = down ? 1f : 0f;
        if (down) {
            // At once: a quick tap shows too
            lit[part].snap(1f);
        }
        invalidate();
    }

    public boolean isHeld(int part) {
        return held[part];
    }

    /** Where the sticks are, each way from -1 to 1. */
    public void sticks(float lx, float ly, float rx, float ry) {
        float[] now = {lx, ly, rx, ry};
        for (int side = 0; side < 2; side++) {
            float x = now[side * 2];
            float y = now[side * 2 + 1];
            if (Math.abs(x - stick[side * 2]) > 0.012f || Math.abs(y - stick[side * 2 + 1]) > 0.012f) {
                movedAt[side] = PocketMotion.now();
                postInvalidateDelayed(STILL_MS + 60);
            }
            stick[side * 2] = x;
            stick[side * 2 + 1] = y;
            // (never "-0.00")
            numbers[side] = String.format(Locale.US, "%.2f   %.2f", x + 0f, y + 0f).replace("-0.00", "0.00");
        }
        invalidate();
    }

    /** How far the triggers are pulled, 0 to 1. */
    public void triggers(float left, float right) {
        pullL = Math.max(0f, Math.min(1f, left));
        pullR = Math.max(0f, Math.min(1f, right));
        invalidate();
    }

    /** The directions as an axis each (how most controllers send them). */
    public void hat(float x, float y) {
        press(LEFT, x < -0.5f);
        press(RIGHT, x > 0.5f);
        press(UP, y < -0.5f);
        press(DOWN, y > 0.5f);
    }

    /** Left alone, this stick rests away from the middle. */
    public boolean drifts(boolean left) {
        int side = left ? 0 : 1;
        return Math.hypot(stick[side * 2], stick[side * 2 + 1]) > OFF
                && PocketMotion.now() - movedAt[side] >= STILL_MS;
    }

    /** How wide what stands on its screen may be (px), for a view of this size. */
    public float screenWidth() {
        return drawnWidth() * SCREEN * 0.92f;
    }

    private float drawnWidth() {
        return Math.min(getWidth(), getHeight() * WIDE / (1f + 2 * EDGE));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = drawnWidth();
        if (w <= 0) {
            return;
        }
        boolean moving = step();
        float h = w / WIDE;
        float x = (getWidth() - w) / 2f;
        float y = (getHeight() - h) / 2f;

        // The shoulders stand out over its edge
        trigger(c, x + w * 0.03f, y, w, h, Math.max(pullL, lit[L2].value), "L2", true);
        trigger(c, x + w * 0.79f, y, w, h, Math.max(pullR, lit[R2].value), "R2", false);
        pill(c, x + w * 0.03f, y - h * 0.072f, w * 0.18f, h * 0.06f, L1, "L1");
        pill(c, x + w * 0.79f, y - h * 0.072f, w * 0.18f, h * 0.06f, R1, "R1");

        // Its body
        box.set(x, y, x + w, y + h);
        body.setShader(new LinearGradient(0, y, 0, y + h, Skin.mix(0xFF000000 | skin.panelHi, 0xFFFFFFFF, 0.07f),
                0xFF000000 | skin.panel, Shader.TileMode.CLAMP));
        c.drawRoundRect(box, h * 0.17f, h * 0.17f, body);
        rim.setColor(skin.lineHi);
        c.drawRoundRect(box, h * 0.17f, h * 0.17f, rim);
        body.setShader(null);
        part.set(x + w * (0.5f - SCREEN / 2f), y + h * 0.08f, x + w * (0.5f + SCREEN / 2f), y + h * 0.92f);
        fill.setColor(0xFF08080B);
        c.drawRoundRect(part, h * 0.045f, h * 0.045f, fill);
        rim.setColor(skin.line);
        c.drawRoundRect(part, h * 0.045f, h * 0.045f, rim);

        float left = x + w * 0.12f;
        float right = x + w * 0.88f;
        stick(c, left, y + h * 0.30f, w, 0, L3);
        cross(c, left, y + h * 0.66f, w);
        letters(c, right, y + h * 0.30f, w);
        stick(c, right, y + h * 0.66f, w, 2, R3);
        pill(c, x + w * 0.058f, y + h * 0.895f, w * 0.05f, h * 0.045f, SELECT, null);
        round(c, x + w * 0.165f, y + h * 0.917f, w * 0.0125f, HOME, null);
        round(c, x + w * 0.835f, y + h * 0.917f, w * 0.0125f, BACK, null);
        pill(c, x + w * 0.892f, y + h * 0.895f, w * 0.05f, h * 0.045f, START, null);

        // The two on its back, under its edge, and what the sticks say
        pill(c, x + w * 0.30f, y + h * 1.022f, w * 0.12f, h * 0.06f, M1, "M1");
        pill(c, x + w * 0.58f, y + h * 1.022f, w * 0.12f, h * 0.06f, M2, "M2");
        number(c, 0, left, y + h * 1.075f, h);
        number(c, 1, right, y + h * 1.075f, h);

        if (moving) {
            postInvalidateOnAnimation();
        }
    }

    private boolean step() {
        long now = PocketMotion.now();
        float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        boolean still = !PocketPrefs.animationsEnabled(getContext());
        boolean moving = false;
        for (Spring each : lit) {
            if (still) {
                each.snap(each.target);
            }
            moving |= each.step(dt);
        }
        if (!moving) {
            lastFrame = 0;
        }
        return moving;
    }

    private void plate(Canvas c, float radius, float on) {
        on = Math.max(0f, Math.min(1f, on));
        if (on > 0.01f) {
            glow.setColor(Skin.withAlpha(skin.accent, Math.round(0x70 * on)));
            glow.setStrokeWidth(5 * d * on);
            c.drawRoundRect(part, radius, radius, glow);
        }
        fill.setColor(Skin.mix(button, 0xFF000000 | skin.primaryA, on));
        c.drawRoundRect(part, radius, radius, fill);
        rim.setColor(Skin.withAlpha(0xFFFFFFFF, Math.round(0x2B * (1f - on))));
        c.drawRoundRect(part, radius, radius, rim);
    }

    private void word(Canvas c, String s, float cx, float cy, float size, float on) {
        if (s != null) {
            words.setTextSize(size);
            words.setColor(Skin.mix(0xFFC9C9CF, 0xFF000000 | skin.onPrimary, Math.max(0f, Math.min(1f, on))));
            c.drawText(s, cx, cy - (words.ascent() + words.descent()) / 2f, words);
        }
    }

    private void pill(Canvas c, float x, float y, float w, float h, int which, String name) {
        part.set(x, y, x + w, y + h);
        plate(c, h / 2f, lit[which].value);
        word(c, name, part.centerX(), part.centerY(), h * 0.72f, lit[which].value);
    }

    private void round(Canvas c, float cx, float cy, float r, int which, String name) {
        part.set(cx - r, cy - r, cx + r, cy + r);
        plate(c, r, lit[which].value);
        word(c, name, cx, cy, r * 1.05f, lit[which].value);
    }

    /** A trigger fills from the outside in, as far as it is pulled. */
    private void trigger(Canvas c, float x, float y, float w, float h, float pull, String name, boolean left) {
        part.set(x, y - h * 0.155f, x + w * 0.18f, y - h * 0.087f);
        float r = part.height() / 2f;
        plate(c, r, 0f);
        pull = Math.max(0f, Math.min(1f, pull));
        if (pull > 0.01f) {
            c.save();
            float in = part.width() * pull;
            c.clipRect(left ? part.left : part.right - in, part.top, left ? part.left + in : part.right, part.bottom);
            fill.setColor(0xFF000000 | skin.primaryA);
            c.drawRoundRect(part, r, r, fill);
            c.restore();
        }
        word(c, name, part.centerX(), part.centerY(), part.height() * 0.64f, pull > 0.55f ? 1f : 0f);
    }

    private void stick(Canvas c, float cx, float cy, float w, int at, int which) {
        float r = w * 0.066f;
        part.set(cx - r, cy - r, cx + r, cy + r);
        plate(c, r, 0f);
        float lean = Math.min(1f, (float) Math.hypot(stick[at], stick[at + 1]));
        float reach = lean > 0f ? w * 0.024f * lean / (float) Math.hypot(stick[at], stick[at + 1]) : 0f;
        float sx = cx + stick[at] * reach;
        float sy = cy + stick[at + 1] * reach;
        float on = lit[which].value;
        if (lean > OFF) {
            // Light on the side it leans to
            glow.setColor(Skin.withAlpha(skin.accent, Math.round(0xB0 * lean)));
            glow.setStrokeWidth(2.5f * d);
            float turn = (float) Math.toDegrees(Math.atan2(stick[at + 1], stick[at]));
            c.drawArc(part, turn - 38f, 76f, false, glow);
        }
        float cr = w * 0.043f;
        part.set(sx - cr, sy - cr, sx + cr, sy + cr);
        fill.setColor(Skin.mix(cap, 0xFF000000 | skin.primaryA, Math.max(0f, Math.min(1f, on))));
        c.drawOval(part, fill);
        rim.setColor(skin.lineHi);
        c.drawOval(part, rim);
        cr *= 0.66f;
        part.set(sx - cr, sy - cr, sx + cr, sy + cr);
        rim.setColor(0x33000000);
        c.drawOval(part, rim);
    }

    private void cross(Canvas c, float cx, float cy, float w) {
        float half = w * 0.0195f;
        float far = w * 0.062f;
        float r = w * 0.009f;
        part.set(cx - half, cy - far, cx + half, cy - half * 0.6f);
        plate(c, r, lit[UP].value);
        part.set(cx - half, cy + half * 0.6f, cx + half, cy + far);
        plate(c, r, lit[DOWN].value);
        part.set(cx - far, cy - half, cx - half * 0.6f, cy + half);
        plate(c, r, lit[LEFT].value);
        part.set(cx + half * 0.6f, cy - half, cx + far, cy + half);
        plate(c, r, lit[RIGHT].value);
    }

    private void letters(Canvas c, float cx, float cy, float w) {
        float far = w * 0.046f;
        float r = w * 0.0245f;
        round(c, cx, cy + far, r, swapped ? B : A, swapped ? "B" : "A");
        round(c, cx + far, cy, r, swapped ? A : B, swapped ? "A" : "B");
        round(c, cx - far, cy, r, swapped ? Y : X, swapped ? "Y" : "X");
        round(c, cx, cy - far, r, swapped ? X : Y, swapped ? "X" : "Y");
    }

    private void number(Canvas c, int side, float cx, float cy, float h) {
        words.setTextSize(h * 0.058f);
        words.setColor(drifts(side == 0) ? Skin.WARN
                : Math.hypot(stick[side * 2], stick[side * 2 + 1]) > OFF ? 0xFFFFFFFF : skin.soft);
        c.drawText(numbers[side], cx, cy - (words.ascent() + words.descent()) / 2f, words);
    }
}
