package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** How far something has got (a game being installed): a thin track filling with the look's two colours. */
public final class LevelBar extends View {

    private final Skin skin;
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Spring level = new Spring(120f, 1f, 0f);
    private final FrameClock clock = new FrameClock(this::invalidate);
    private long last;

    public LevelBar(Context context, Skin skin) {
        super(context);
        this.skin = skin;
        track.setColor(0x3DFFFFFF);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** percent: 0 to 100. It glides there when it is already on the screen. */
    public void set(int percent) {
        float to = Math.max(0, Math.min(100, percent)) / 100f;
        if (!isShown() || !PocketMotion.on(this)) {
            level.snap(to);
        }
        else {
            level.target = to;
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        fill.setShader(w > 0 ? skin.across(0, w, 0xFF) : null);
    }

    @Override
    protected void onDetachedFromWindow() {
        clock.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float r = h / 2f;
        long now = clock.now();
        float dt = last == 0 ? 1f / 120f : Math.max(0f, Math.min(0.05f, (now - last) / 1e9f));
        last = now;
        boolean moving = level.step(dt);
        box.set(0, 0, w, h);
        canvas.drawRoundRect(box, r, r, track);
        // (never shorter than its own round ends)
        box.right = Math.max(h, w * level.value);
        canvas.drawRoundRect(box, r, r, fill);
        if (moving) {
            clock.request();
        }
        else {
            last = 0;
        }
    }
}
