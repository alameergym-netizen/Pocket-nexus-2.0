package com.limelight.pocket.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.LinearInterpolator;

import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.SessionSummary;

/**
 * Time played per day as bars in the accent's light: today lit fully, the others softer, three
 * even steps behind them. The bars grow in one after the other when the data is set.
 */
public class PlayChart extends View {
    private long[] values = new long[0];
    private String[] labels = new String[0];
    private float grow = 1f;
    private ValueAnimator growth;

    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint empty = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axis = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint value = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Skin skin;
    private final float d;

    public PlayChart(Context context) {
        super(context);
        d = getResources().getDisplayMetrics().density;
        skin = Skin.of(context);
        grid.setColor(0x17FFFFFF);
        grid.setStrokeWidth(Math.max(1f, 0.75f * d));
        grid.setPathEffect(new DashPathEffect(new float[]{3 * d, 4 * d}, 0));
        base.setColor(0x29FFFFFF);
        base.setStrokeWidth(Math.max(1f, 0.75f * d));
        axis.setColor(0x66FFFFFF);
        axis.setTextSize(sp(9));
        axis.setTypeface(PocketFonts.medium());
        label.setTextSize(sp(9.5f));
        label.setTextAlign(Paint.Align.CENTER);
        label.setTypeface(PocketFonts.medium());
        value.setColor(0xFFFFFFFF);
        value.setTextSize(sp(10));
        value.setTextAlign(Paint.Align.CENTER);
        value.setTypeface(PocketFonts.semibold());
        empty.setColor(0x2EFFFFFF);
        halo.setColor(Skin.withAlpha(skin.accent, 0x26));
        setWillNotDraw(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }

    /** Seconds per day (the oldest first, today last) and a label under each ("" for none). */
    public void setData(long[] values, String[] labels) {
        this.values = values;
        this.labels = labels;
        if (growth != null) {
            growth.cancel();
        }
        if (PocketPrefs.animationsEnabled(getContext())) {
            grow = 0f;
            growth = ValueAnimator.ofFloat(0f, 1f);
            growth.setDuration(860);
            growth.setInterpolator(new LinearInterpolator());
            growth.addUpdateListener(a -> {
                grow = (float) a.getAnimatedValue();
                invalidate();
            });
            growth.start();
        }
        else {
            grow = 1f;
        }
        invalidate();
    }

    /** The chart's top, in seconds: three even steps (15 min, 30 min, 1 h...) that hold the biggest day. */
    static long scaleTop(long max) {
        long[] steps = {15, 30, 60, 120, 180, 240, 360, 480};
        long minutes = (max + 59) / 60;
        for (long s : steps) {
            if (s * 3 >= minutes) {
                return s * 3 * 60;
            }
        }
        return ((minutes + 179) / 180) * 180 * 60;
    }

    /** How far bar i has grown: each starts a little after the one before. */
    private float grown(int i, int n) {
        float delay = n <= 1 ? 0f : 0.45f * i / (n - 1);
        float t = Math.max(0f, Math.min(1f, (grow - delay) / 0.55f));
        return PocketUi.EASE.getInterpolation(t);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (growth != null) {
            growth.cancel();
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        int n = values.length;
        float w = getWidth();
        float h = getHeight();
        float left = 38 * d;
        float top = 18 * d;
        float bottom = h - 20 * d;
        if (n == 0 || bottom - top < 24 * d) {
            return;
        }
        long max = 0;
        int maxAt = -1;
        for (int i = 0; i < n; i++) {
            if (values[i] > max) {
                max = values[i];
                maxAt = i;
            }
        }
        long scale = scaleTop(max);
        for (int g = 1; g <= 3; g++) {
            float y = bottom - (bottom - top) * g / 3f;
            c.drawLine(left, y, w, y, grid);
            c.drawText(SessionSummary.shortDuration(getContext(), scale * g / 3), 0, y + axis.getTextSize() * 0.35f, axis);
        }
        c.drawLine(left, bottom, w, bottom, base);

        float slot = (w - left) / n;
        float bw = Math.min(slot * (n > 10 ? 0.62f : 0.5f), 28 * d);
        for (int i = 0; i < n; i++) {
            float cx = left + slot * (i + 0.5f);
            boolean today = i == n - 1;
            float f = grown(i, n);
            if (values[i] <= 0) {
                c.drawCircle(cx, bottom - 2.5f * d, Math.min(2f * d, bw / 2), empty);
            }
            else {
                float bh = Math.max(3 * d, (bottom - top) * values[i] / (float) scale) * f;
                if (bh >= 1f) {
                    rect.set(cx - bw / 2, bottom - bh, cx + bw / 2, bottom);
                    float r = Math.min(bw / 2, 6 * d);
                    if (today && f > 0.95f) {
                        // Today's bar glows a little
                        c.drawRoundRect(rect.left - 3 * d, rect.top - 3 * d, rect.right + 3 * d, rect.bottom,
                                r + 3 * d, r + 3 * d, halo);
                    }
                    // The accent on top, running down into the look's second colour
                    bar.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                            today ? skin.accent : Skin.withAlpha(skin.accent, 0xB0),
                            Skin.withAlpha(skin.accent2, today ? 0x80 : 0x33), Shader.TileMode.CLAMP));
                    c.drawRoundRect(rect, r, r, bar);
                    if ((today || i == maxAt) && f > 0.6f) {
                        value.setAlpha((int) (255 * Math.min(1f, (f - 0.6f) / 0.4f)));
                        String v = SessionSummary.shortDuration(getContext(), values[i]);
                        float tw = value.measureText(v);
                        c.drawText(v, Math.max(left + tw / 2, Math.min(w - tw / 2, cx)), rect.top - 5 * d, value);
                    }
                }
            }
            if (i < labels.length && labels[i] != null && !labels[i].isEmpty()) {
                label.setColor(today ? skin.accent : 0x8CFFFFFF);
                float tw = label.measureText(labels[i]);
                c.drawText(labels[i], Math.max(left + tw / 2, Math.min(w - tw / 2, cx)), h - 5 * d, label);
            }
        }
    }
}
