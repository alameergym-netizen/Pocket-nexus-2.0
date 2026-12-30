package com.limelight.pocket.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.OvershootInterpolator;

/**
 * On / off: a small switch whose knob slides across (with a little bounce) as the track fills
 * with the look's two colours. On a lit row it turns with the selection, so it always shows.
 */
public final class SkinSwitch extends View {
    private Skin skin;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint full = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF track = new RectF();
    private boolean on;
    private boolean set;
    private float pos;
    private ValueAnimator anim;

    public SkinSwitch(Context context, Skin skin) {
        super(context);
        this.skin = skin;
        setDuplicateParentStateEnabled(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void wear(Skin skin) {
        this.skin = skin;
        shade();
        invalidate();
    }

    public void setOn(boolean value, boolean animate) {
        if (set && value == on) {
            return;
        }
        boolean first = !set;
        set = true;
        on = value;
        float to = value ? 1f : 0f;
        if (anim != null) {
            anim.cancel();
        }
        if (first || !animate) {
            pos = to;
            invalidate();
            return;
        }
        anim = ValueAnimator.ofFloat(pos, to);
        anim.setDuration(320);
        anim.setInterpolator(new OvershootInterpolator(1.6f));
        anim.addUpdateListener(a -> {
            pos = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float th = Math.min(h, w * 0.58f);
        float top = (h - th) / 2f;
        track.set(0, top, w, top + th);
        shade();
    }

    private void shade() {
        int w = getWidth();
        if (w <= 0) {
            return;
        }
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        full.setShader(new LinearGradient(0, 0, w, 0, rtl ? skin.accent2 : skin.accent, rtl ? skin.accent : skin.accent2,
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float th = track.height();
        float r = th / 2f;
        float t = Math.max(0f, Math.min(1f, pos));
        // On a face of its own colours (white, or the accent) it is drawn in the words' colour
        boolean solid = IconTile.lit(this) && (skin.selectLight || Skin.SELECT_ACCENT.equals(skin.select));
        paint.setColor(solid ? Skin.withAlpha(skin.onSelect, 0x3D) : 0x33FFFFFF);
        canvas.drawRoundRect(track, r, r, paint);
        int knobOn;
        if (solid) {
            paint.setColor(Skin.withAlpha(skin.onSelect, Math.round(0xF0 * t)));
            canvas.drawRoundRect(track, r, r, paint);
            knobOn = skin.onSelect == 0xFFFFFFFF ? skin.accent : 0xFFFFFFFF;
        }
        else {
            full.setAlpha(Math.round(255 * t));
            canvas.drawRoundRect(track, r, r, full);
            knobOn = skin.onAccent;
        }
        float knob = r - th * 0.13f;
        float cx = r + (w - th) * pos;
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
            cx = w - cx;
        }
        paint.setColor(Skin.mix(0xFFF4F4F6, knobOn, t));
        canvas.drawCircle(cx, track.centerY(), knob, paint);
    }
}
