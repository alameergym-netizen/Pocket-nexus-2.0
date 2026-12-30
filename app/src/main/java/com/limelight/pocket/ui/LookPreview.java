package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.ViewOutlineProvider;

import com.limelight.pocket.PocketPrefs;

/**
 * A small picture of a look before it is worn: a panel with a lit row, a game with its ring and
 * a few keys, over the look's own backdrop. Drawn with the same faces the real ones wear.
 */
public final class LookPreview extends View {
    private final float d;
    private Skin skin;
    private String backdrop = PocketPrefs.BACKDROP_AMBIENT;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    private Skin.Face panel;
    private Skin.Selection lit;
    private Skin.Ring ring;

    public LookPreview(Context context) {
        super(context);
        d = getResources().getDisplayMetrics().density;
        skin = Skin.of(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius());
            }
        });
    }

    private float radius() {
        return Math.min(skin.corner(14) * d, getHeight() * 0.16f);
    }

    public void setLook(Skin skin, String backdrop) {
        this.skin = skin;
        this.backdrop = backdrop;
        panel = null;
        invalidateOutline();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        panel = null;
        invalidateOutline();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        if (w < 4 || h < 4) {
            return;
        }
        ground(canvas, w, h);
        float u = Math.min(w / 100f, h / 60f);

        // The panel, a row of it lit
        float left = w * 0.07f;
        float top = h * 0.12f;
        float pw = w * 0.50f;
        float ph = h * 0.76f;
        if (panel == null) {
            float dp = 5f * u / d;
            panel = skin.panelFace(getContext(), dp, true, true);
            lit = skin.selection(getContext(), dp * 0.62f);
            ring = skin.ring(getContext(), dp * 0.9f);
        }
        panel.setBounds(Math.round(left), Math.round(top), Math.round(left + pw), Math.round(top + ph));
        panel.draw(canvas);
        float pad = 3.6f * u;
        bar(canvas, left + pad, top + pad, pw * 0.42f, 2.4f * u, 0xF2FFFFFF);
        bar(canvas, left + pad, top + pad + 4.2f * u, pw * 0.26f, 1.5f * u, skin.faint);
        float listTop = top + pad + 8.4f * u;
        float rowH = (top + ph - pad * 0.7f - listTop) / 3f;
        for (int i = 0; i < 3; i++) {
            float y = listTop + i * rowH;
            boolean on = i == 1;
            if (on) {
                lit.setBounds(Math.round(left + pad * 0.5f), Math.round(y), Math.round(left + pw - pad * 0.5f),
                        Math.round(y + rowH));
                lit.draw(canvas);
            }
            float side = rowH * 0.6f;
            float x = left + pad * 1.25f + (on && skin.selectBar ? 1.2f * u : 0);
            r.set(x, y + (rowH - side) / 2f, x + side, y + (rowH + side) / 2f);
            p.setShader(null);
            p.setColor(on ? skin.selectTile : skin.tile);
            canvas.drawRoundRect(r, side * 0.3f, side * 0.3f, p);
            float mid = y + rowH / 2f - 0.8f * u;
            bar(canvas, x + side + 2f * u, mid, pw * (i == 0 ? 0.34f : i == 1 ? 0.28f : 0.38f), 1.7f * u,
                    on ? skin.onSelect : 0xD9FFFFFF);
            float vw = pw * (i == 1 ? 0.16f : 0.10f);
            bar(canvas, left + pw - pad * 1.25f - vw, mid, vw, 1.7f * u, on ? skin.onSelectSoft : skin.faint);
        }

        // A game, with the ring of the one you are on
        float gx = w * 0.65f;
        float gw = w * 0.27f;
        float gy = h * 0.17f;
        float gh = h * 0.40f;
        r.set(gx, gy, gx + gw, gy + gh);
        p.setShader(new LinearGradient(gx, gy, gx + gw, gy + gh, Skin.mix(skin.accent2, skin.bg, 0.30f),
                Skin.mix(skin.accent, skin.bg, 0.72f), Shader.TileMode.CLAMP));
        float gr = skin.corner(4.4f * u / d) * d;
        canvas.drawRoundRect(r, gr, gr, p);
        p.setShader(null);
        float out = 1.8f * u;
        ring.setBounds(Math.round(gx - out), Math.round(gy - out), Math.round(gx + gw + out), Math.round(gy + gh + out));
        ring.draw(canvas);

        // Keys: two plain, the lit one, Enter
        float ky = h * 0.70f;
        float kh = h * 0.155f;
        float gap = 1.3f * u;
        float kw = (gw - gap * 3) / 4f;
        int[] enter = Skin.enterFace(skin);
        for (int i = 0; i < 4; i++) {
            float x = gx + i * (kw + gap);
            boolean on = i == 1;
            float rise = on ? 1.1f * u : 0;
            r.set(x, ky - rise, x + kw, ky + kh - rise);
            p.setShader(on ? new LinearGradient(x, 0, x + kw, 0, skin.primaryA, skin.primaryB, Shader.TileMode.CLAMP)
                    : i == 3 ? new LinearGradient(x, 0, x + kw, 0, enter[0], enter[1], Shader.TileMode.CLAMP)
                    : new LinearGradient(0, ky, 0, ky + kh, skin.keyHi, skin.key, Shader.TileMode.CLAMP));
            float kr = Math.min(kw * 0.28f, skin.corner(9f) * d);
            canvas.drawRoundRect(r, kr, kr, p);
            p.setShader(null);
            p.setColor(on ? skin.onPrimary : i == 3 ? enter[2] : 0xE6FFFFFF);
            canvas.drawCircle(r.centerX(), r.centerY(), 0.9f * u, p);
        }
    }

    private void bar(Canvas canvas, float x, float y, float w, float h, int color) {
        r.set(x, y, x + w, y + h);
        p.setShader(null);
        p.setColor(color);
        canvas.drawRoundRect(r, h / 2f, h / 2f, p);
    }

    /** The backdrop, still: the look's two lights and what moves in them. */
    private void ground(Canvas canvas, float w, float h) {
        canvas.drawColor(skin.bg);
        if (PocketPrefs.BACKDROP_BLACK.equals(backdrop)) {
            return;
        }
        boolean mesh = PocketPrefs.BACKDROP_MESH.equals(backdrop);
        boolean art = PocketPrefs.BACKDROP_ART.equals(backdrop);
        pool(canvas, w * 0.16f, h * 0.10f, w * (mesh ? 0.75f : 0.66f), skin.accent, mesh ? 0x80 : 0x59);
        pool(canvas, w * 0.90f, h * 0.92f, w * (mesh ? 0.72f : 0.60f), skin.accent2, mesh ? 0x7A : 0x4D);
        if (mesh) {
            pool(canvas, w * 0.62f, h * 0.05f, w * 0.40f, Skin.mix(skin.accent, skin.accent2, 0.5f), 0x4D);
        }
        if (art) {
            // A picture: hills in both colours
            path.rewind();
            path.moveTo(0, h);
            path.lineTo(0, h * 0.62f);
            path.quadTo(w * 0.28f, h * 0.30f, w * 0.52f, h * 0.60f);
            path.quadTo(w * 0.76f, h * 0.36f, w, h * 0.56f);
            path.lineTo(w, h);
            path.close();
            p.setShader(new LinearGradient(0, h * 0.3f, w, h, Skin.withAlpha(skin.accent2, 0x66),
                    Skin.withAlpha(skin.accent, 0x1F), Shader.TileMode.CLAMP));
            canvas.drawPath(path, p);
            p.setShader(null);
        }
        else if (PocketPrefs.BACKDROP_WAVES.equals(backdrop)) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, h * 0.022f));
            for (int i = 0; i < 3; i++) {
                path.rewind();
                float y = h * (0.32f + i * 0.2f);
                path.moveTo(-w * 0.05f, y);
                path.cubicTo(w * 0.3f, y - h * 0.26f, w * 0.6f, y + h * 0.26f, w * 1.05f, y - h * 0.08f);
                p.setShader(skin.across(0, w, 0x8C - i * 0x20));
                canvas.drawPath(path, p);
            }
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
        }
        else if (PocketPrefs.BACKDROP_GRID.equals(backdrop)) {
            float horizon = h * 0.52f;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, h * 0.010f));
            p.setShader(skin.across(0, w, 0x99));
            for (int i = -6; i <= 6; i++) {
                canvas.drawLine(w / 2f + i * w * 0.045f, horizon, w / 2f + i * w * 0.20f, h, p);
            }
            float y = horizon;
            float step = h * 0.035f;
            while (y < h) {
                canvas.drawLine(0, y, w, y, p);
                y += step;
                step *= 1.55f;
            }
            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
        }
        else if (PocketPrefs.BACKDROP_STARS.equals(backdrop) || PocketPrefs.BACKDROP_DUST.equals(backdrop)) {
            boolean dust = PocketPrefs.BACKDROP_DUST.equals(backdrop);
            java.util.Random at = new java.util.Random(7);
            for (int i = 0; i < (dust ? 26 : 38); i++) {
                float x = at.nextFloat() * w;
                float y = at.nextFloat() * h;
                float size = h * (0.006f + at.nextFloat() * (dust ? 0.016f : 0.008f));
                p.setColor(Skin.withAlpha(i % 3 == 0 ? skin.accent2 : i % 3 == 1 ? skin.accent : 0xFFFFFFFF,
                        90 + at.nextInt(140)));
                canvas.drawCircle(x, y, Math.max(0.7f, size), p);
            }
        }
    }

    private void pool(Canvas canvas, float x, float y, float radius, int color, int alpha) {
        p.setShader(new RadialGradient(x, y, Math.max(1f, radius), Skin.withAlpha(color, alpha),
                Skin.withAlpha(color, 0), Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, getWidth(), getHeight(), p);
        p.setShader(null);
    }
}
