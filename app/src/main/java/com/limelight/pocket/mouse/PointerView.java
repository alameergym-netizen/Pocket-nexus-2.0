package com.limelight.pocket.mouse;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.CornerPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathEffect;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.ui.Skin;

/** The pointer: an arrow with its tip in the middle of the view, and a ring where it taps. */
public final class PointerView extends View {
    /** How far the view reaches round the tip. */
    private static final float REACH_DP = 48f;
    private static final int PRESS_MS = 110;
    private static final int RING_MS = 380;
    /** The arrow round its tip, in dp: down its left side, round the tail and back up. */
    private static final float[] ARROW = {0f, 0f, 0f, 20.6f, 4.9f, 16.4f, 8.3f, 24.2f, 12f, 22.6f, 8.7f, 15f, 15.2f, 15f};

    private final float d;
    private final int half;
    private final int accent;
    private final boolean animated;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PathEffect round;
    private final Path arrow;
    private float size = 1f;
    private boolean pressed;
    private long pressedAt;
    private long ringAt;

    public PointerView(Context context) {
        super(context);
        d = context.getResources().getDisplayMetrics().density;
        half = Math.round(REACH_DP * d);
        accent = Skin.of(context).accent;
        animated = PocketPrefs.animationsEnabled(context);
        round = new CornerPathEffect(1.7f * d);
        arrow = arrow(d);
    }

    /** The arrow, its tip at 0, 0; unit: how many pixels make a dp of it. */
    static Path arrow(float unit) {
        Path p = new Path();
        p.moveTo(ARROW[0] * unit, ARROW[1] * unit);
        for (int i = 2; i < ARROW.length; i += 2) {
            p.lineTo(ARROW[i] * unit, ARROW[i + 1] * unit);
        }
        p.close();
        return p;
    }

    /** An icon of it: the arrow on the theme's two colours. */
    public static Bitmap icon(Context context, int size) {
        Skin skin = Skin.of(context);
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, size, size, skin.accent, skin.accent2, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, size, size, p);
        p.setShader(null);
        float unit = size / 62f;
        c.translate(size / 2f - 6.4f * unit, size / 2f - 11.6f * unit);
        p.setPathEffect(new CornerPathEffect(1.7f * unit));
        p.setColor(skin.onAccent);
        c.drawPath(arrow(unit), p);
        return b;
    }

    /** 1: the usual size. */
    public void setSize(float size) {
        this.size = size;
        invalidate();
    }

    int side() {
        return half * 2;
    }

    /** Its tip goes here (in the window). */
    public void place(float x, float y) {
        setTranslationX(x - half);
        setTranslationY(y - half);
    }

    void press(boolean down) {
        if (pressed != down) {
            pressed = down;
            pressedAt = SystemClock.uptimeMillis();
            invalidate();
        }
    }

    /** It tapped: a ring runs out from the tip. */
    void ring() {
        if (animated) {
            ringAt = SystemClock.uptimeMillis();
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(half * 2, half * 2);
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        boolean again = false;
        paint.setPathEffect(null);
        if (ringAt != 0) {
            float t = (now - ringAt) / (float) RING_MS;
            if (t >= 1f) {
                ringAt = 0;
            }
            else {
                float out = 1f - (1f - t) * (1f - t) * (1f - t);
                float r = (6f + 22f * out) * d * size;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Skin.withAlpha(accent, Math.round(64 * (1f - t))));
                c.drawCircle(half, half, r, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth((3.2f - 2f * t) * d);
                paint.setColor(Skin.withAlpha(accent, Math.round(235 * (1f - t))));
                c.drawCircle(half, half, r, paint);
                again = true;
            }
        }

        float in = animated ? Math.min(1f, (now - pressedAt) / (float) PRESS_MS) : 1f;
        again |= in < 1f;
        in = 1f - (1f - in) * (1f - in);
        float press = pressed ? in : 1f - in;
        c.save();
        c.translate(half, half);
        float scale = size * (1f - 0.15f * press);
        c.scale(scale, scale);
        // Dark round it, so it shows on white pages too
        paint.setPathEffect(round);
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeWidth(2.8f * d);
        paint.setColor(0xF0101014);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            paint.setShadowLayer(6f * d, 0f, 2.4f * d, 0x8C000000);
        }
        c.drawPath(arrow, paint);
        paint.clearShadowLayer();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ColorUtils.blendARGB(0xFFFFFFFF, accent | 0xFF000000, press));
        c.drawPath(arrow, paint);
        c.restore();
        if (again) {
            postInvalidateOnAnimation();
        }
    }
}
