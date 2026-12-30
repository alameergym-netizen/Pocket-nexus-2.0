package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * An icon on a small rounded tile. In a row it follows the row's focus (it changes with the
 * selection under it); bright, it wears the look's two colours (the details beside the rows).
 */
public final class IconTile extends View {
    private Skin skin;
    private final boolean bright;
    private int idle;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private String name;

    public IconTile(Context context, Skin skin, String name, boolean bright) {
        super(context);
        this.name = name;
        this.bright = bright;
        wear(skin);
        setDuplicateParentStateEnabled(!bright);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void wear(Skin skin) {
        this.skin = skin;
        // The tile leans a little towards the accent (a white accent leaves it as it is)
        idle = Skin.hueSat(skin.accent)[1] < 0.12f ? skin.tile : Skin.mix(skin.tile, skin.accent, 0.12f);
        shade(getWidth(), getHeight());
        invalidate();
    }

    public void setIcon(String name) {
        this.name = name;
        invalidate();
    }

    static boolean lit(View v) {
        for (int s : v.getDrawableState()) {
            if (s == android.R.attr.state_focused) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        shade(w, h);
    }

    private void shade(int w, int h) {
        box.set(0, 0, w, h);
        if (bright && w > 0 && h > 0) {
            fill.setShader(new LinearGradient(0, 0, w, h, skin.accent, skin.accent2, Shader.TileMode.CLAMP));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float side = Math.min(box.width(), box.height());
        float r = side * (skin.corners == 1 ? 0.14f : skin.corners == 2 ? 0.42f : 0.32f);
        boolean on = !bright && lit(this);
        if (!bright) {
            fill.setColor(on ? skin.selectTile : idle);
        }
        canvas.drawRoundRect(box, r, r, fill);
        PocketIcons.draw(canvas, name, box.centerX(), box.centerY(), side * (bright ? 0.56f : 0.6f),
                bright ? skin.onAccent : on ? skin.onSelect : 0xF2FFFFFF, ink);
    }
}
