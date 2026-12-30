package com.limelight.pocket.ui;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.limelight.R;

/**
 * Where the games will be, while the PC is asked for them: the outlines of their cards in the
 * screen's own layout, light passing over them now and then.
 */
public final class GhostCards extends View {

    private static final float RADIUS_DP = 14f;
    private static final long PASS_MS = 1700;

    private final float d;
    private final boolean grid;
    private final boolean list;
    private final float cardW;
    private final float cardH;
    private final float room;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Matrix at = new Matrix();
    private LinearGradient light;
    private ValueAnimator pass;

    /** Puts them over the games' space of a library screen (laid out already); null when it has none. */
    public static GhostCards over(Activity a) {
        View holder = a.findViewById(R.id.appFragmentContainer);
        if (!(holder instanceof FrameLayout)) {
            return null;
        }
        GhostCards g = new GhostCards(a);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        View column = ((FrameLayout) holder).getChildAt(0);
        if (column != null && column.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            lp.setMarginEnd(((ViewGroup.MarginLayoutParams) column.getLayoutParams()).getMarginEnd());
        }
        ((FrameLayout) holder).addView(g, lp);
        return g;
    }

    private GhostCards(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        String mode = LibraryLayout.viewMode(c);
        grid = LibraryLayout.MODE_GRID.equals(mode);
        list = LibraryLayout.MODE_XMB.equals(mode);
        cardW = LibraryLayout.cardWidthDp(c) * d;
        cardH = LibraryLayout.cardHeightDp(c) * d;
        room = LibraryLayout.framePaddingDp(c) * d;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The games are here (or there are none): they fade away and leave. */
    public void leave() {
        stop();
        Runnable out = () -> {
            if (getParent() instanceof ViewGroup) {
                ((ViewGroup) getParent()).removeView(this);
            }
        };
        if (PocketMotion.on(this)) {
            animate().alpha(0f).setDuration(220).withEndAction(out).start();
        }
        else {
            post(out);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!PocketMotion.on(this)) {
            return;
        }
        pass = ValueAnimator.ofFloat(0f, 1f);
        pass.setDuration(PASS_MS);
        pass.setRepeatCount(ValueAnimator.INFINITE);
        pass.setInterpolator(PocketUi.EASE);
        pass.addUpdateListener(v -> invalidate());
        pass.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    private void stop() {
        if (pass != null) {
            pass.cancel();
            pass = null;
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        light = new LinearGradient(0, 0, Math.max(1, w * 0.6f), 0, new int[]{0x12FFFFFF, 0x2EFFFFFF, 0x12FFFFFF},
                null, Shader.TileMode.CLAMP);
        fill.setShader(light);
    }

    private void card(Canvas canvas, float x, float y, float w, float h, float r) {
        box.set(x, y, x + w, y + h);
        canvas.drawRoundRect(box, r, r, fill);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (light == null || w <= 0 || h <= 0) {
            return;
        }
        float t = pass != null ? (Float) pass.getAnimatedValue() : 0f;
        at.setTranslate(-w * 0.6f + t * w * 1.6f, 0);
        light.setLocalMatrix(at);
        float r = RADIUS_DP * d;
        int save = canvas.save();
        canvas.clipRect(0, 0, w, h);
        if (list) {
            // Lines: a box as wide as the games' space, with an icon and a few words in it
            float tall = cardH + 2 * room;
            float pitch = tall + LibraryLayout.LINE_GAP_DP * d;
            float x = LibraryLayout.LINES_START_DP * d;
            float wide = w - x - LibraryLayout.LINES_END_DP * d;
            float words = x + room + cardW + LibraryLayout.LINE_WORDS_DP * d;
            float y = LibraryLayout.LINES_TOP_DP * d;
            for (int i = 0; y < h; i++, y += pitch) {
                card(canvas, x, y, wide, tall, LibraryLayout.LINE_RADIUS_DP * d);
                card(canvas, x + room, y + room, cardW, cardH, LibraryLayout.LINE_ICON_RADIUS_DP * d);
                card(canvas, words, y + tall / 2f - 13 * d, (i & 1) == 0 ? 170 * d : 120 * d, 11 * d, 5.5f * d);
                card(canvas, words, y + tall / 2f + 5 * d, 84 * d, 8 * d, 4 * d);
            }
        }
        else if (grid) {
            float pitchX = cardW + 2 * room;
            float pitchY = cardH + 2 * room;
            for (float y = 14 * d + room; y < h; y += pitchY) {
                for (float x = 15 * d + room; x + cardW <= w + 1; x += pitchX) {
                    card(canvas, x, y, cardW, cardH, r);
                }
            }
        }
        else {
            float y = Math.max(0, (h - cardH) / 2f - 5 * d);
            for (float x = 16 * d + room; x < w; x += cardW + 2 * room) {
                card(canvas, x, y, cardW, cardH, r);
            }
        }
        canvas.restoreToCount(save);
    }
}
