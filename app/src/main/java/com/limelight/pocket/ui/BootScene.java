package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/**
 * The boot's picture: points of light drift over the dark, linked to their neighbours, a
 * constellation in the theme's two colours. They gather, each with its tail, onto the outlines of
 * the mark, and on the chord it is there: a flash, a flare, two rings of light. At the end the
 * mark becomes a window: it opens onto the home screen and flies past.
 *
 * Everything is drawn from the time it is given, so any moment can be drawn on its own; the lines
 * and points go to the GPU in a handful of batches.
 */
final class BootScene extends View {
    /** The moment the mark lands (seconds), on the boot sound's chord. */
    static final float CHORD = 1.25f;
    private static final float GLINT = 2.2f;

    // The mark, in its 64-unit design: two pillars and the beam between them
    private static final float M_W = 9.5f;
    private static final float M_X0 = 11.5f;
    private static final float M_X1 = 52.5f;
    private static final float M_Y0 = 11f;
    private static final float M_Y1 = 53f;
    private static final float M_GAP = 1.8f;
    private static final float M_BEAM = 15f;
    private static final float M_R = 2.4f;
    static final float MARK_UNITS = M_Y1 - M_Y0;

    /** How many points land on each of the three pieces. */
    private static final int[] PER_PIECE = {30, 26, 30};
    static final int POINTS = 86;
    private static final int COLUMNS = 12;
    /** How far the window has to open to be past every corner of the screen. */
    private static final float FLY = 52f;
    private static final int LINK_LEVELS = 4;
    private static final int TAIL_STEPS = 3;
    private static final int SIZES = 3;

    private final float d;
    private final int colorA;
    private final int colorB;
    private final int ground;

    private float time = -1f;
    private float exit;
    private float cx;
    private float cy;
    private float unit;
    private float size;

    // Each point: where it starts and drifts, where it lands, when, and how much it curves
    private final float[] landX = new float[POINTS];
    private final float[] landY = new float[POINTS];
    private final int[] piece = new int[POINTS];
    private final int[] cell = new int[POINTS];
    private final float[] jitterX = new float[POINTS];
    private final float[] jitterY = new float[POINTS];
    private final float[] driftX = new float[POINTS];
    private final float[] driftY = new float[POINTS];
    private final float[] born = new float[POINTS];
    private final float[] start = new float[POINTS];
    private final float[] land = new float[POINTS];
    private final float[] curl = new float[POINTS];
    private final int[] sizeOf = new int[POINTS];
    private final int rows;

    // This frame's
    private final float[] nowX = new float[POINTS];
    private final float[] nowY = new float[POINTS];
    private final float[] fade = new float[POINTS];
    private final float[] at = new float[3];
    private final float[][] links = new float[LINK_LEVELS][];
    private final int[] linkCount = new int[LINK_LEVELS];
    private final float[] lines = new float[POINTS * 4];
    private final float[] dots = new float[POINTS * 2];

    private final Paint poolA = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint poolB = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint link = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tail = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint core = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flare = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint leftFace = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rightFace = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamFace = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mirror = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hole = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wholeFace = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path left = new Path();
    private final Path right = new Path();
    private final Path beam = new Path();
    private final Path all = new Path();
    private final RectF box = new RectF();
    private float poolR;

    BootScene(Context context, Skin skin) {
        super(context);
        d = getResources().getDisplayMetrics().density;
        colorA = skin.accent;
        colorB = skin.accent2;
        // A breath of the look's own dark, darker still
        ground = Skin.mix(0xFF000000, skin.bg, 0.6f);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

        PorterDuffXfermode add = new PorterDuffXfermode(PorterDuff.Mode.ADD);
        poolA.setXfermode(add);
        poolB.setXfermode(add);
        link.setXfermode(add);
        tail.setXfermode(add);
        halo.setXfermode(add);
        flare.setXfermode(add);
        ring.setXfermode(add);
        link.setStyle(Paint.Style.STROKE);
        link.setStrokeWidth(0.8f * d);
        tail.setStyle(Paint.Style.STROKE);
        tail.setStrokeCap(Paint.Cap.ROUND);
        halo.setStyle(Paint.Style.STROKE);
        halo.setStrokeCap(Paint.Cap.ROUND);
        core.setStyle(Paint.Style.STROKE);
        core.setStrokeCap(Paint.Cap.ROUND);
        ring.setStyle(Paint.Style.STROKE);
        flash.setColor(0xFFFFFFFF);
        hole.setColor(0xFF000000);
        hole.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeJoin(Paint.Join.ROUND);

        // The points spread evenly along the outlines of the three pieces...
        float bx0 = M_X0 + M_W + M_GAP;
        float bx1 = M_X1 - M_W - M_GAP;
        float[][] outlines = {
                {M_X0, M_Y0, M_X0 + M_W, M_Y0, M_X0 + M_W, M_Y1, M_X0, M_Y1},
                {bx0, M_Y0, bx1, M_Y1 - M_BEAM, bx1, M_Y1, bx0, M_Y0 + M_BEAM},
                {M_X1 - M_W, M_Y0, M_X1, M_Y0, M_X1, M_Y1, M_X1 - M_W, M_Y1}};
        int n = 0;
        for (int p = 0; p < outlines.length; p++) {
            for (int i = 0; i < PER_PIECE[p]; i++) {
                along(outlines[p], i / (float) PER_PIECE[p], at);
                landX[n] = at[0];
                landY[n] = at[1];
                piece[n] = p;
                n++;
            }
        }
        // ... and start anywhere on the screen, no two in the same place
        Random random = new Random(7);
        rows = (POINTS + COLUMNS - 1) / COLUMNS;
        int[] cells = new int[COLUMNS * rows];
        for (int i = 0; i < cells.length; i++) {
            cells[i] = i;
        }
        for (int i = cells.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int swap = cells[i];
            cells[i] = cells[j];
            cells[j] = swap;
        }
        for (int i = 0; i < POINTS; i++) {
            cell[i] = cells[i];
            jitterX[i] = (random.nextFloat() - 0.5f) * 0.95f;
            jitterY[i] = (random.nextFloat() - 0.5f) * 0.95f;
            driftX[i] = (random.nextFloat() - 0.5f) * 46f * d;
            driftY[i] = (random.nextFloat() - 0.5f) * 30f * d;
            born[i] = random.nextFloat() * 0.22f;
            start[i] = 0.34f + random.nextFloat() * 0.24f;
            land[i] = 0.94f + 0.09f * piece[i] + random.nextFloat() * 0.1f;
            curl[i] = (random.nextFloat() - 0.5f) * 1.3f;
            sizeOf[i] = random.nextInt(SIZES);
        }
        for (int i = 0; i < LINK_LEVELS; i++) {
            links[i] = new float[POINTS * 12 * 4];
        }
    }

    /** A point at k (0..1) of the way round a four-cornered outline. */
    private static void along(float[] corners, float k, float[] out) {
        float total = 0f;
        for (int i = 0; i < 4; i++) {
            total += side(corners, i);
        }
        float s = total * k;
        for (int i = 0; i < 4; i++) {
            float length = side(corners, i);
            if (s <= length || i == 3) {
                float q = Math.min(1f, s / length);
                int a = i * 2;
                int b = ((i + 1) % 4) * 2;
                out[0] = corners[a] + (corners[b] - corners[a]) * q;
                out[1] = corners[a + 1] + (corners[b + 1] - corners[a + 1]) * q;
                return;
            }
            s -= length;
        }
    }

    private static float side(float[] corners, int i) {
        int a = i * 2;
        int b = ((i + 1) % 4) * 2;
        return (float) Math.hypot(corners[b] - corners[a], corners[b + 1] - corners[a + 1]);
    }

    /** Where the mark stands (its centre and height, in pixels). */
    void place(float centreX, float centreY, float height) {
        cx = centreX;
        cy = centreY;
        size = height;
        unit = height / MARK_UNITS;
        build();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        build();
    }

    private float mx(float x) {
        return cx + (x - 32f) * unit;
    }

    private float my(float y) {
        return cy + (y - 32f) * unit;
    }

    private void build() {
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0 || unit <= 0f) {
            return;
        }
        float rr = M_R * unit;
        left.reset();
        box.set(mx(M_X0), my(M_Y0), mx(M_X0 + M_W), my(M_Y1));
        left.addRoundRect(box, rr, rr, Path.Direction.CW);
        right.reset();
        box.set(mx(M_X1 - M_W), my(M_Y0), mx(M_X1), my(M_Y1));
        right.addRoundRect(box, rr, rr, Path.Direction.CW);
        float bx0 = mx(M_X0 + M_W + M_GAP);
        float bx1 = mx(M_X1 - M_W - M_GAP);
        beam.reset();
        beam.moveTo(bx0, my(M_Y0));
        beam.lineTo(bx1, my(M_Y1 - M_BEAM));
        beam.lineTo(bx1, my(M_Y1));
        beam.lineTo(bx0, my(M_Y0 + M_BEAM));
        beam.close();
        all.reset();
        all.addPath(left);
        all.addPath(right);
        all.addPath(beam);

        poolR = Math.max(1f, w * 0.52f);
        poolA.setShader(pool(colorA));
        poolB.setShader(pool(colorB));
        LinearGradient wide = new LinearGradient(w * 0.12f, 0, w * 0.88f, 0, colorA, colorB, Shader.TileMode.CLAMP);
        link.setShader(wide);
        halo.setShader(wide);
        LinearGradient bright = new LinearGradient(w * 0.12f, 0, w * 0.88f, 0, Skin.mix(colorA, 0xFFFFFFFF, 0.5f),
                Skin.mix(colorB, 0xFFFFFFFF, 0.5f), Shader.TileMode.CLAMP);
        tail.setShader(bright);
        core.setShader(new LinearGradient(w * 0.12f, 0, w * 0.88f, 0, Skin.mix(colorA, 0xFFFFFFFF, 0.72f),
                Skin.mix(colorB, 0xFFFFFFFF, 0.72f), Shader.TileMode.CLAMP));

        float top = my(M_Y0);
        float bottom = my(M_Y1);
        int white = 0xFFFFFFFF;
        leftFace.setShader(new LinearGradient(0, top, 0, bottom, new int[]{white, Skin.mix(white, colorA, 0.1f),
                Skin.mix(white, colorA, 0.45f)}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        rightFace.setShader(new LinearGradient(0, top, 0, bottom, new int[]{Skin.mix(white, colorB, 0.45f),
                Skin.mix(white, colorB, 0.1f), white}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        beamFace.setShader(new LinearGradient(mx(22), top, mx(42), bottom, colorA, colorB, Shader.TileMode.CLAMP));
        beamEdge.setShader(new LinearGradient(mx(22), top, mx(30), my(M_Y0 + 8), 0x8CFFFFFF, 0x00FFFFFF,
                Shader.TileMode.CLAMP));
        mirror.setShader(new LinearGradient(0, bottom, 0, bottom - 34 * d, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        wholeFace.setShader(new LinearGradient(mx(12), top, mx(52), bottom, new int[]{white, Skin.mix(colorA, white, 0.3f),
                Skin.mix(colorB, white, 0.4f)}, null, Shader.TileMode.CLAMP));
        rim.setShader(new LinearGradient(mx(12), top, mx(52), bottom, Skin.mix(colorA, white, 0.35f),
                Skin.mix(colorB, white, 0.35f), Shader.TileMode.CLAMP));
    }

    private RadialGradient pool(int color) {
        return new RadialGradient(0, 0, poolR, new int[]{color, Skin.withAlpha(color, 0x6B), Skin.withAlpha(color, 0)},
                new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP);
    }

    /** The picture at this moment (seconds; below 0: still dark); leaving: 0, then up to 1 as it opens. */
    void show(float seconds, float leaving) {
        time = seconds;
        exit = leaving;
        invalidate();
    }

    static float seg(float t, float a, float b) {
        return t <= a ? 0f : (t >= b ? 1f : (t - a) / (b - a));
    }

    static float ease(float x) {
        float u = 1 - x;
        return 1 - u * u * u;
    }

    static float inOut(float x) {
        return x < 0.5f ? 4 * x * x * x : 1 - (float) Math.pow(-2 * x + 2, 3) / 2;
    }

    private static int alpha(float a) {
        return Math.max(0, Math.min(255, Math.round(255 * a)));
    }

    /** How far the window has opened (1: the mark at its own size). */
    static float opening(float leaving) {
        return (float) Math.exp(Math.log(FLY) * leaving * leaving * (0.35f + 0.65f * leaving));
    }

    private void at(int i, float t, int w, int h) {
        float x = w * ((cell[i] % COLUMNS) + 0.5f + jitterX[i]) / COLUMNS + driftX[i] * t;
        float y = h * ((cell[i] / COLUMNS) + 0.5f + jitterY[i]) / rows + driftY[i] * t;
        float p = inOut(seg(t, start[i], land[i]));
        float vx = mx(landX[i]) - x;
        float vy = my(landY[i]) - y;
        float bend = (float) Math.sin(Math.PI * p) * curl[i] * 0.32f;
        at[0] = x + vx * p - vy * bend;
        at[1] = y + vy * p + vx * bend;
        at[2] = p;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (time < 0f && exit <= 0f || w == 0 || h == 0 || unit <= 0f) {
            canvas.drawColor(ground);
            return;
        }
        // While it leaves, the scene is a sheet of its own, so a window can be cut in it
        boolean leaving = exit > 0f;
        int sheet = leaving ? canvas.saveLayer(0, 0, w, h, null) : 0;
        canvas.drawColor(ground);
        float t = Math.max(0f, time);
        drawPools(canvas, t, w, h);
        float stay = 1f - seg(exit, 0f, 0.25f);
        if (t < CHORD + 0.25f && stay > 0f) {
            drawPoints(canvas, t, w, h, stay);
        }
        drawChord(canvas, t, w);
        if (leaving) {
            drawWindow(canvas, t, h);
            canvas.restoreToCount(sheet);
        }
        else {
            drawMark(canvas, t, w);
        }
    }

    /** Two pools of light, one in each colour, that swell with the sound and move apart. */
    private void drawPools(Canvas canvas, float t, int w, int h) {
        float gather = ease(seg(t, 0f, 0.9f));
        float swell = 0.30f * ease(seg(t, 0.1f, CHORD));
        float peak = t >= CHORD ? 0.70f * (float) Math.exp(-(t - CHORD) * 2.2f) : 0f;
        float rest = 0.40f * ease(seg(t, CHORD, CHORD + 0.9f));
        int a = alpha(0.42f * Math.min(1f, swell + peak + rest) * gather);
        float spread = 0.16f + 0.16f * ease(seg(t, CHORD, CHORD + 1.4f));
        poolA.setAlpha(a);
        poolB.setAlpha(a);
        canvas.save();
        canvas.translate(cx - w * spread, cy - h * 0.10f);
        canvas.drawCircle(0, 0, poolR, poolA);
        canvas.restore();
        canvas.save();
        canvas.translate(cx + w * spread, cy + h * 0.16f);
        canvas.drawCircle(0, 0, poolR, poolB);
        canvas.restore();
    }

    private void drawPoints(Canvas canvas, float t, int w, int h, float stay) {
        float gone = 1f - seg(t, CHORD, CHORD + 0.22f);
        for (int i = 0; i < POINTS; i++) {
            at(i, t, w, h);
            nowX[i] = at[0];
            nowY[i] = at[1];
            fade[i] = seg(t, born[i], born[i] + 0.2f) * gone * stay;
        }
        // Neighbours are linked while they travel; the closer, the brighter
        float linked = (1f - seg(t, 0.78f, 1.02f)) * seg(t, 0.04f, 0.34f) * stay;
        if (linked > 0f) {
            float far = w * 0.125f;
            for (int k = 0; k < LINK_LEVELS; k++) {
                linkCount[k] = 0;
            }
            for (int i = 0; i < POINTS; i++) {
                for (int j = i + 1; j < POINTS; j++) {
                    float dx = nowX[i] - nowX[j];
                    float dy = nowY[i] - nowY[j];
                    float away = dx * dx + dy * dy;
                    if (away >= far * far || away < 16f) {
                        continue;
                    }
                    int k = Math.min(LINK_LEVELS - 1, (int) ((1f - (float) Math.sqrt(away) / far) * LINK_LEVELS));
                    int n = linkCount[k];
                    if (n + 4 > links[k].length) {
                        continue;
                    }
                    links[k][n] = nowX[i];
                    links[k][n + 1] = nowY[i];
                    links[k][n + 2] = nowX[j];
                    links[k][n + 3] = nowY[j];
                    linkCount[k] = n + 4;
                }
            }
            for (int k = 0; k < LINK_LEVELS; k++) {
                if (linkCount[k] > 0) {
                    link.setAlpha(alpha(0.55f * linked * (k + 0.5f) / LINK_LEVELS));
                    canvas.drawLines(links[k], 0, linkCount[k], link);
                }
            }
        }
        // Tails: where each one was a moment ago, fainter further back
        float shown = Math.min(1f, seg(t, 0.05f, 0.3f)) * gone * stay;
        if (shown > 0f) {
            for (int step = TAIL_STEPS; step >= 1; step--) {
                for (int i = 0; i < POINTS; i++) {
                    at(i, Math.max(0f, t - 0.02f * (step - 1)), w, h);
                    lines[i * 4] = at[0];
                    lines[i * 4 + 1] = at[1];
                    at(i, Math.max(0f, t - 0.02f * step), w, h);
                    lines[i * 4 + 2] = at[0];
                    lines[i * 4 + 3] = at[1];
                }
                tail.setStrokeWidth((1.7f - 0.35f * step) * d);
                tail.setAlpha(alpha(shown * (step == 1 ? 0.7f : step == 2 ? 0.38f : 0.16f)));
                canvas.drawLines(lines, tail);
            }
        }
        // The points themselves, in three sizes, each with a soft light around it
        for (int s = 0; s < SIZES; s++) {
            int n = 0;
            float light = 0f;
            for (int i = 0; i < POINTS; i++) {
                if (sizeOf[i] == s && fade[i] > 0f) {
                    dots[n++] = nowX[i];
                    dots[n++] = nowY[i];
                    light = Math.max(light, fade[i]);
                }
            }
            if (n == 0) {
                continue;
            }
            float r = (0.8f + 0.55f * s) * d;
            // (three rounds, fainter the wider: one looked like a flat disc)
            for (int round = 0; round < 3; round++) {
                halo.setStrokeWidth(r * (round == 0 ? 9.5f : round == 1 ? 6.2f : 3.6f));
                halo.setAlpha(alpha((round == 0 ? 0.045f : round == 1 ? 0.07f : 0.11f) * light));
                canvas.drawPoints(dots, 0, n, halo);
            }
            core.setStrokeWidth(r * 1.9f);
            core.setAlpha(alpha(light));
            canvas.drawPoints(dots, 0, n, core);
        }
    }

    /** On the chord: a flare through the mark and two rings running outwards. */
    private void drawChord(Canvas canvas, float t, int w) {
        float f = seg(t, CHORD, CHORD + 0.8f);
        if (f <= 0f || f >= 1f) {
            return;
        }
        float k = (1f - f) * (1f - f);
        float half = w * (0.18f + 0.36f * ease(f));
        flare.setShader(new LinearGradient(cx - half, 0, cx + half, 0, new int[]{Skin.withAlpha(colorA, 0),
                Skin.withAlpha(colorA, alpha(0.5f * k)), Skin.withAlpha(colorB, alpha(0.5f * k)), Skin.withAlpha(colorB, 0)},
                new float[]{0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(cx - half, cy - 6 * d, cx + half, cy + 6 * d, flare);
        flare.setShader(new LinearGradient(cx - half, 0, cx + half, 0,
                new int[]{0x00FFFFFF, Skin.withAlpha(0xFFFFFFFF, alpha(0.95f * k)), 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(cx - half, cy - 0.8f * d, cx + half, cy + 0.8f * d, flare);
        for (int n = 0; n < 2; n++) {
            ring.setColor(n == 0 ? colorA : colorB);
            ring.setAlpha(alpha(0.55f * k));
            ring.setStrokeWidth((2.6f - 2f * f) * d);
            canvas.drawCircle(cx, cy, size * (0.62f + (0.9f + 0.5f * n) * ease(f)), ring);
        }
    }

    /** How solid the mark is: it forms as the points land. */
    private static float solid(float t) {
        return ease(seg(t, CHORD - 0.16f, CHORD + 0.14f));
    }

    private void drawMark(Canvas canvas, float t, int w) {
        float solid = solid(t);
        if (solid <= 0f) {
            return;
        }
        float punch = (float) Math.sin(Math.PI * seg(t, CHORD, CHORD + 0.42f)) * 0.045f;
        float s = 0.94f + 0.06f * ease(seg(t, CHORD - 0.1f, CHORD + 0.3f)) + punch;
        float bottom = my(M_Y1);

        // Its reflection on the floor, once it stands
        float shine = seg(t, CHORD + 0.1f, CHORD + 0.9f);
        if (shine > 0f) {
            canvas.save();
            canvas.clipRect(0, bottom + 5 * d, w, bottom + 65 * d);
            canvas.translate(cx, 2 * (bottom + 4 * d) - cy);
            canvas.scale(s, -s);
            canvas.translate(-cx, -cy);
            mirror.setAlpha(alpha(0.16f * solid * shine));
            canvas.drawPath(all, mirror);
            canvas.restore();
        }

        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(s, s);
        canvas.translate(-cx, -cy);
        int a = alpha(solid);
        leftFace.setAlpha(a);
        rightFace.setAlpha(a);
        beamFace.setAlpha(a);
        beamEdge.setAlpha(a);
        canvas.drawPath(left, leftFace);
        canvas.drawPath(right, rightFace);
        canvas.drawPath(beam, beamFace);
        canvas.drawPath(beam, beamEdge);
        float white = t >= CHORD ? (float) Math.exp(-(t - CHORD) * 6.5f) : 0f;
        if (white > 0.01f) {
            flash.setAlpha(alpha(white));
            canvas.drawPath(all, flash);
        }
        // A reflection glides across it
        float g = seg(t, GLINT, GLINT + 0.6f);
        if (g > 0f && g < 1f) {
            float span = (M_X1 - M_X0) * unit;
            float band = span * 0.42f;
            float x = mx(M_X0) - band + (span + 2 * band) * inOut(g);
            glint.setShader(new LinearGradient(x - band, my(M_Y0), x + band, bottom,
                    new int[]{0x00FFFFFF, 0xE6FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            canvas.drawPath(all, glint);
        }
        canvas.restore();
    }

    /** The mark opens: a window onto whatever is under the boot, flying towards you. */
    private void drawWindow(Canvas canvas, float t, int h) {
        float e = Math.min(1f, exit);
        float zoom = opening(e);
        canvas.save();
        canvas.translate(cx, cy + (h / 2f - cy) * ease(e));
        canvas.scale(zoom, zoom);
        canvas.translate(-cx, -cy);
        canvas.drawPath(all, hole);
        // Its face clears as it opens, its edge stays lit
        float face = Math.max(solid(t), seg(e, 0f, 0.12f)) * (1f - ease(seg(e, 0f, 0.35f)));
        if (face > 0f) {
            wholeFace.setAlpha(alpha(face));
            canvas.drawPath(all, wholeFace);
        }
        float lit = 1f - seg(e, 0.55f, 1f);
        if (lit > 0f) {
            float line = 2f * d / zoom * (1f + 2f * e);
            rim.setStrokeWidth(line * 4.5f);
            rim.setAlpha(alpha(0.28f * lit));
            canvas.drawPath(all, rim);
            rim.setStrokeWidth(line);
            rim.setAlpha(alpha(lit));
            canvas.drawPath(all, rim);
        }
        canvas.restore();
    }
}
