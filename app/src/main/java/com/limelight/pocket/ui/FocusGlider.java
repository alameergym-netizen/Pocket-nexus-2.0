package com.limelight.pocket.ui;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;

import com.limelight.pocket.PocketPrefs;

/**
 * The look's selection, gliding between the items of a list as focus moves (settings rows,
 * categories), stretching to each item's size with spring physics, instead of each item lighting
 * up on its own. It is drawn as the list's background, over whatever background it had, so it
 * sits under the items and scrolls with them.
 */
public final class FocusGlider extends Drawable implements ViewTreeObserver.OnGlobalFocusChangeListener {
    private final ViewGroup host;
    private final Drawable inner;
    private final float radiusDp;
    private final float d;
    private Skin skin;
    private Skin.Selection face;
    private float radius;
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Spring x = new Spring(560f, 0.84f, 0f);
    private final Spring y = new Spring(560f, 0.84f, 0f);
    private final Spring w = new Spring(560f, 0.84f, 0f);
    private final Spring h = new Spring(560f, 0.84f, 0f);
    private final Spring shown = new Spring(400f, 1f, 0f);
    private final RectF rect = new RectF();
    private final boolean animated;
    private View target;
    private boolean placed;
    private long lastFrame;

    private FocusGlider(ViewGroup host, float radiusDp) {
        this.host = host;
        this.inner = host.getBackground();
        this.radiusDp = radiusDp;
        this.d = host.getResources().getDisplayMetrics().density;
        this.animated = PocketPrefs.animationsEnabled(host.getContext());
        glow.setStyle(Paint.Style.STROKE);
        wear(Skin.of(host.getContext()));
    }

    /** Puts a gliding selection under the focusable children of host. */
    public static FocusGlider install(ViewGroup host, float radiusDp) {
        FocusGlider glider = new FocusGlider(host, radiusDp);
        host.setBackground(glider);
        host.getViewTreeObserver().addOnGlobalFocusChangeListener(glider);
        return glider;
    }

    /** Another look: the selection changes where it is. */
    public void wear(Skin skin) {
        this.skin = skin;
        face = skin.selection(host.getContext(), radiusDp);
        radius = skin.corner(radiusDp) * d;
        invalidateSelf();
    }

    /** Whether the light is under this one (or on its way there). */
    boolean isUnder(View child) {
        return target == child && shown.target == 1f;
    }

    private View childHolding(View focused) {
        View v = focused;
        while (v != null) {
            ViewParent parent = v.getParent();
            if (parent == host) {
                return v;
            }
            v = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    @Override
    public void onGlobalFocusChanged(View oldFocus, View newFocus) {
        View child = childHolding(newFocus);
        target = child;
        if (child != null) {
            moveTo(child, !placed || shown.value < 0.05f || !animated);
            shown.target = 1f;
        }
        else {
            shown.target = 0f;
        }
        if (!animated) {
            shown.snap(shown.target);
        }
        lastFrame = 0;
        invalidateSelf();
    }

    private void moveTo(View child, boolean snap) {
        if (snap) {
            x.snap(child.getLeft());
            y.snap(child.getTop());
            w.snap(child.getWidth());
            h.snap(child.getHeight());
        }
        else {
            x.target = child.getLeft();
            y.target = child.getTop();
            w.target = child.getWidth();
            h.target = child.getHeight();
        }
        placed = true;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        if (inner != null) {
            inner.draw(canvas);
        }
        if (target == null && host.getFocusedChild() != null) {
            // Focused before the screen was on its window: nobody was told, the light is just there
            target = host.getFocusedChild();
            moveTo(target, true);
            shown.snap(1f);
        }
        // Follow the target if the list re-laid out (rows rebuilt, scroll, resize)
        if (target != null && target.getParent() == host
                && (x.target != target.getLeft() || y.target != target.getTop()
                || w.target != target.getWidth() || h.target != target.getHeight())) {
            moveTo(target, !animated);
        }
        long now = PocketMotion.now();
        float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        boolean moving = x.step(dt);
        moving |= y.step(dt);
        moving |= w.step(dt);
        moving |= h.step(dt);
        moving |= shown.step(dt);
        float a = Math.max(0f, Math.min(1f, shown.value));
        if (a > 0.01f && w.value > 1 && h.value > 1) {
            // Stretch a little while travelling, like something with weight
            float speed = Math.abs(y.velocity) + Math.abs(x.velocity);
            float stretch = Math.min(1f, speed / 4000f);
            float insetX = -2f * stretch;
            rect.set(x.value + insetX, y.value, x.value + w.value - insetX, y.value + h.value);
            float r = Math.min(radius, rect.height() / 2f);
            if (a > 0.5f && !Skin.SELECT_BAR.equals(skin.select)) {
                // Its light on the glass around it, fainter further out (and a little of
                // it inwards, where its face is glass)
                glow.setShader(skin.across(rect.left, rect.right, Math.round(0x13 * a)));
                for (int i = 1; i <= 3; i++) {
                    glow.setStrokeWidth(3 * i * d);
                    canvas.drawRoundRect(rect, r, r, glow);
                }
            }
            face.setBounds(Math.round(rect.left), Math.round(rect.top), Math.round(rect.right), Math.round(rect.bottom));
            face.setAlpha(Math.round(255 * a));
            face.draw(canvas);
        }
        if (moving) {
            invalidateSelf();
        }
        else {
            lastFrame = 0;
        }
    }

    @Override
    protected void onBoundsChange(@NonNull Rect bounds) {
        super.onBoundsChange(bounds);
        if (inner != null) {
            inner.setBounds(bounds);
        }
    }

    @Override
    public void getOutline(@NonNull Outline outline) {
        if (inner != null) {
            inner.getOutline(outline);
        }
        else {
            super.getOutline(outline);
        }
    }

    @Override
    public void setAlpha(int alpha) {
        if (inner != null) {
            inner.setAlpha(alpha);
        }
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        if (inner != null) {
            inner.setColorFilter(colorFilter);
        }
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
