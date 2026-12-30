package com.limelight.pocket.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * A list's background: the rows of each section on one card of glass (what's behind the screen
 * shows through it, blurred), with hairlines between them. It goes under a FocusGlider.
 */
public final class RowCards extends Drawable {
    private static final float RADIUS_DP = 17f;
    /** How far a card goes past its rows. */
    public static final int PAD_DP = 5;

    private final ViewGroup host;
    private final String rowTag;
    private final float d;
    private final Paint hair = new Paint();
    private final RectF box = new RectF();
    private final List<Skin.Face> faces = new ArrayList<>();
    private Skin skin;
    private LiveGlass.Lens lens;

    public RowCards(ViewGroup host, String rowTag) {
        this.host = host;
        this.rowTag = rowTag;
        d = host.getResources().getDisplayMetrics().density;
        skin = Skin.of(host.getContext());
        hair.setStrokeWidth(Math.max(1f, d * 0.6f));
        hair.setColor(skin.line);
    }

    /** The look it is made of, and the blurred backdrop (null: none, the cards are a flat tint). */
    public void wear(Skin skin, LiveGlass.Lens lens) {
        this.skin = skin;
        this.lens = lens;
        faces.clear();
        invalidateSelf();
    }

    private boolean isRow(View v) {
        return v.getVisibility() == View.VISIBLE && rowTag.equals(v.getTag());
    }

    private void card(Canvas canvas, int n, View first, View last) {
        float pad = PAD_DP * d;
        box.set(first.getLeft() - pad, first.getTop() - pad, first.getRight() + pad, last.getBottom() + pad);
        float r = Math.min(skin.corner(RADIUS_DP) * d, box.height() / 2f);
        if (lens != null) {
            lens.draw(canvas, box, r);
        }
        while (faces.size() <= n) {
            faces.add(skin.cardFace(host.getContext(), RADIUS_DP));
        }
        Skin.Face face = faces.get(n);
        face.setBounds(Math.round(box.left), Math.round(box.top), Math.round(box.right), Math.round(box.bottom));
        face.draw(canvas);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        int n = host.getChildCount();
        int cards = 0;
        View first = null;
        View last = null;
        for (int i = 0; i <= n; i++) {
            View v = i < n ? host.getChildAt(i) : null;
            if (v != null && isRow(v)) {
                if (first == null) {
                    first = v;
                }
                last = v;
                continue;
            }
            if (v != null && v.getVisibility() != View.VISIBLE) {
                continue; // a hidden title does not split a card
            }
            if (first != null) {
                card(canvas, cards++, first, last);
            }
            first = null;
            last = null;
        }
        // Hairlines between a card's rows, from where the words start
        boolean rtl = host.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        View prev = null;
        for (int i = 0; i < n; i++) {
            View v = host.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) {
                continue;
            }
            if (!rowTag.equals(v.getTag())) {
                prev = null;
                continue;
            }
            if (prev != null) {
                float y = v.getTop();
                float inset = v.getPaddingStart() + 40 * d;
                if (rtl) {
                    canvas.drawLine(v.getLeft() + 12 * d, y, v.getRight() - inset, y, hair);
                }
                else {
                    canvas.drawLine(v.getLeft() + inset, y, v.getRight() - 12 * d, y, hair);
                }
            }
            prev = v;
        }
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
