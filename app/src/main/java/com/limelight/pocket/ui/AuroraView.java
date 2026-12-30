package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * The living backdrop of the console screens: black with three soft pools of light (tinted by
 * the accent) that drift very slowly, like light moving behind frosted glass, plus a bottom
 * vignette; or ribbons of light flowing over them ("Waves of light"), or a field of twinkling
 * stars ("Starfield"). The shaders are built once per size and only moved with a matrix, and it redraws
 * at a calm 30 fps, so it costs next to nothing. Still when animations are off.
 */
public class AuroraView extends View {
    private final Paint glowA = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowB = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowC = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint vignette = new Paint();
    private final Matrix matrix = new Matrix();

    /** "Waves of light": ribbons of light flowing across the lower half. */
    private boolean waves;
    private final Paint[] ribbons = new Paint[5];
    private final Paint ribbonGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ribbonPath = new Path();
    /** "Starfield": stars that twinkle and drift, and now and then one that falls. */
    private boolean stars;
    private float[] starX;
    private float[] starY;
    private float[] starR;
    private float[] starPhase;
    private float[] starRate;
    private float[] starDrift;
    private float[] starLight;
    private boolean[] starTinted;
    private final Paint star = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint streak = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int colorA = 0x26FFFFFF;
    private int colorB = 0x17FFFFFF;
    private int colorC = 0x14FFFFFF;
    private boolean pureBlack;
    private boolean drifting;
    private int baseA;
    private int baseB;
    private android.animation.ValueAnimator tintAnimator;
    private long startMs;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            invalidate();
        }
    };

    public AuroraView(Context context) {
        super(context);
        init();
    }

    public AuroraView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        String backdrop = com.limelight.pocket.PocketPrefs.backdrop(getContext());
        pureBlack = com.limelight.pocket.PocketPrefs.BACKDROP_BLACK.equals(backdrop);
        waves = com.limelight.pocket.PocketPrefs.BACKDROP_WAVES.equals(backdrop);
        stars = com.limelight.pocket.PocketPrefs.BACKDROP_STARS.equals(backdrop);
        for (int i = 0; i < ribbons.length; i++) {
            ribbons[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
            ribbons[i].setStyle(Paint.Style.STROKE);
            ribbons[i].setStrokeCap(Paint.Cap.ROUND);
            ribbons[i].setStrokeJoin(Paint.Join.ROUND);
        }
        ribbonGlow.setStyle(Paint.Style.STROKE);
        ribbonGlow.setStrokeCap(Paint.Cap.ROUND);
        streak.setStyle(Paint.Style.STROKE);
        streak.setStrokeCap(Paint.Cap.ROUND);
        if (stars) {
            seedStars();
        }
        int accent = com.limelight.pocket.PocketPrefs.accentColor(getContext());
        colorA = PocketTheme.withAlpha(accent, 0x2A);
        colorB = PocketTheme.withAlpha(accent, 0x18);
        colorC = PocketTheme.withAlpha(0xFFFFFFFF, 0x12);
        baseA = colorA;
        baseB = colorB;
        drifting = !pureBlack && com.limelight.pocket.PocketPrefs.animationsEnabled(getContext());
        startMs = SystemClock.uptimeMillis() - (long) (Math.random() * 60000);
        setWillNotDraw(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Tint the glows (kept for callers; the mono theme leaves them white). */
    public void setColors(int a, int b) {
        colorA = a;
        colorB = b;
        buildShaders(getWidth(), getHeight());
        invalidate();
    }

    /**
     * Ambient light: the glows take on a game's colour (0 = back to the theme's own light),
     * blending over 0.7 s.
     */
    public void tint(int color) {
        if (pureBlack) {
            return;
        }
        final int toA;
        final int toB;
        if (color == 0) {
            toA = baseA;
            toB = baseB;
        }
        else {
            float[] hsv = new float[3];
            Color.colorToHSV(color, hsv);
            toA = PocketTheme.withAlpha(color, 0x78);
            // The second pool: a neighbouring, deeper hue, so the light has some depth
            hsv[0] = (hsv[0] + 330f) % 360f;
            hsv[2] = hsv[2] * 0.8f;
            toB = PocketTheme.withAlpha(Color.HSVToColor(hsv), 0x50);
        }
        if (tintAnimator != null) {
            tintAnimator.cancel();
        }
        final int fromA = colorA;
        final int fromB = colorB;
        if (fromA == toA && fromB == toB) {
            return;
        }
        if (!com.limelight.pocket.PocketPrefs.animationsEnabled(getContext()) || getWidth() == 0) {
            setColors(toA, toB);
            return;
        }
        final android.animation.ArgbEvaluator mix = new android.animation.ArgbEvaluator();
        tintAnimator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        tintAnimator.setDuration(700);
        tintAnimator.setInterpolator(PocketMotion.DECELERATE);
        tintAnimator.addUpdateListener(a -> {
            float f = a.getAnimatedFraction();
            colorA = (Integer) mix.evaluate(f, fromA, toA);
            colorB = (Integer) mix.evaluate(f, fromB, toB);
            buildShaders(getWidth(), getHeight());
            invalidate();
        });
        tintAnimator.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        buildShaders(w, h);
    }

    private void buildShaders(int w, int h) {
        if (w <= 0 || h <= 0) {
            return;
        }
        float r = Math.max(w, h) * 0.7f;
        // Centred at the origin; onDraw moves them
        glowA.setShader(new RadialGradient(0, 0, r, new int[]{colorA, PocketTheme.withAlpha(colorA, Color.alpha(colorA) / 3), 0},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        glowB.setShader(new RadialGradient(0, 0, r * 0.9f, new int[]{colorB, PocketTheme.withAlpha(colorB, Color.alpha(colorB) / 3), 0},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        glowC.setShader(new RadialGradient(0, 0, r * 0.55f, colorC, 0x00000000, Shader.TileMode.CLAMP));
        vignette.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0x00000000, 0x00000000, 0xE6000000},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        buildRibbons(w);
    }

    /** The ribbons' light: the glow's colours, fading out at both ends of the screen. */
    private void buildRibbons(int w) {
        if (!waves) {
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        int[] alphas = {0x8C, 0x6A, 0x52, 0x40, 0x30};
        float[] widths = {1.7f, 1.3f, 1.1f, 0.9f, 0.8f};
        for (int i = 0; i < ribbons.length; i++) {
            int rgb = (i % 2 == 0 ? colorA : colorB) | 0xFF000000;
            int a = PocketTheme.withAlpha(rgb, alphas[i]);
            ribbons[i].setStrokeWidth(widths[i] * d);
            ribbons[i].setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{PocketTheme.withAlpha(rgb, 0), a, a, PocketTheme.withAlpha(rgb, 0)},
                    new float[]{0f, 0.28f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        }
        int rgb = colorA | 0xFF000000;
        int soft = PocketTheme.withAlpha(rgb, 0x1C);
        ribbonGlow.setStrokeWidth(14 * d);
        ribbonGlow.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{PocketTheme.withAlpha(rgb, 0), soft, soft, PocketTheme.withAlpha(rgb, 0)},
                new float[]{0f, 0.3f, 0.7f, 1f}, Shader.TileMode.CLAMP));
    }

    /** Where the stars are, how bright and how they twinkle: the same sky every time. */
    private void seedStars() {
        int n = 120;
        float d = getResources().getDisplayMetrics().density;
        java.util.Random r = new java.util.Random(0x5EED);
        starX = new float[n];
        starY = new float[n];
        starR = new float[n];
        starPhase = new float[n];
        starRate = new float[n];
        starDrift = new float[n];
        starLight = new float[n];
        starTinted = new boolean[n];
        for (int i = 0; i < n; i++) {
            float size = r.nextFloat();
            // Mostly small, faint stars, a few big bright ones
            size = size * size * size;
            starX[i] = r.nextFloat();
            starY[i] = r.nextFloat();
            starR[i] = (0.45f + 1.35f * size) * d;
            starPhase[i] = r.nextFloat() * 6.283f;
            starRate[i] = 0.5f + r.nextFloat() * 1.6f;
            // The near (bigger) stars drift faster: some depth
            starDrift[i] = 0.0015f + 0.006f * size;
            starLight[i] = 0.35f + 0.65f * size;
            starTinted[i] = r.nextInt(4) == 0;
        }
    }

    private void drawWaves(Canvas canvas, int w, int h, double t) {
        int steps = 56;
        for (int i = ribbons.length - 1; i >= 0; i--) {
            float cy = h * (0.58f + 0.05f * i);
            float amp = h * (0.055f - 0.007f * i);
            double k = Math.PI * 2 * (0.9 + 0.22 * i) / w;
            double speed = 0.32 + 0.06 * i;
            ribbonPath.rewind();
            for (int s = 0; s <= steps; s++) {
                float x = w * s / (float) steps;
                // Two waves over each other, moving apart, so a ribbon never looks like a sine
                double y = cy + amp * Math.sin(x * k + t * speed + i * 1.7)
                        + amp * 0.42 * Math.sin(x * k * 2.3 - t * speed * 1.35 + i * 0.6);
                if (s == 0) {
                    ribbonPath.moveTo(x, (float) y);
                }
                else {
                    ribbonPath.lineTo(x, (float) y);
                }
            }
            if (i == 0) {
                canvas.drawPath(ribbonPath, ribbonGlow);
            }
            canvas.drawPath(ribbonPath, ribbons[i]);
        }
    }

    private void drawStars(Canvas canvas, int w, int h, double t) {
        float d = getResources().getDisplayMetrics().density;
        int tint = colorA | 0xFF000000;
        for (int i = 0; i < starX.length; i++) {
            double x = (starX[i] + t * starDrift[i]) % 1.0;
            float px = (float) (x * w);
            float py = starY[i] * h * 0.92f;
            double twinkle = 0.6 + 0.4 * Math.sin(t * starRate[i] + starPhase[i]);
            int a = (int) (255 * starLight[i] * twinkle);
            int base = starTinted[i] ? tint : 0xFFFFFFFF;
            if (starR[i] > 1.2f * d) {
                star.setColor(PocketTheme.withAlpha(base, a / 7));
                canvas.drawCircle(px, py, starR[i] * 3.2f, star);
            }
            star.setColor(PocketTheme.withAlpha(base, a));
            canvas.drawCircle(px, py, starR[i], star);
        }
        // Now and then a falling star across the upper half
        double period = 9.0;
        double phase = t % period;
        if (drifting && phase < 1.1) {
            java.util.Random r = new java.util.Random((long) (t / period) * 7919L);
            float sx = w * (0.15f + 0.6f * r.nextFloat());
            float sy = h * (0.05f + 0.25f * r.nextFloat());
            float len = w * 0.22f;
            float p = (float) (phase / 1.1);
            float hx = sx + len * p;
            float hy = sy + len * 0.38f * p;
            float tail = len * 0.35f;
            int a = (int) (220 * Math.sin(Math.PI * p));
            if (a > 4) {
                streak.setStrokeWidth(1.4f * d);
                streak.setShader(new LinearGradient(hx - tail, hy - tail * 0.38f, hx, hy, 0x00FFFFFF,
                        PocketTheme.withAlpha(0xFFFFFFFF, a), Shader.TileMode.CLAMP));
                canvas.drawLine(hx - tail, hy - tail * 0.38f, hx, hy, streak);
            }
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startMs = SystemClock.uptimeMillis() - (long) (Math.random() * 60000);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        if (tintAnimator != null) {
            tintAnimator.cancel();
        }
        super.onDetachedFromWindow();
    }

    private void place(Paint paint, float x, float y) {
        matrix.setTranslate(x, y);
        paint.getShader().setLocalMatrix(matrix);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        canvas.drawColor(Color.BLACK);
        if (pureBlack || glowA.getShader() == null) {
            return;
        }
        double t = drifting ? (SystemClock.uptimeMillis() - startMs) / 1000.0 : 0;
        // Slow, unrelated periods so the light never visibly loops
        // The main light blooms top right (behind where a game's key art sits, away from the
        // hero text on the left); a second, deeper one rises from the lower right
        place(glowA, (float) (w * (0.74 + 0.08 * Math.sin(t / 23.0))), (float) (h * (0.02 + 0.07 * Math.sin(t / 17.0 + 1))));
        place(glowB, (float) (w * (0.96 + 0.05 * Math.sin(t / 29.0 + 2))), (float) (h * (0.78 + 0.06 * Math.cos(t / 19.0))));
        place(glowC, (float) (w * (0.55 + 0.22 * Math.sin(t / 37.0 + 4))), (float) (h * (0.45 + 0.15 * Math.cos(t / 31.0 + 3))));
        canvas.drawRect(0, 0, w, h, glowA);
        canvas.drawRect(0, 0, w, h, glowB);
        canvas.drawRect(0, 0, w, h, glowC);
        if (waves) {
            drawWaves(canvas, w, h, t);
        }
        if (stars) {
            drawStars(canvas, w, h, t);
        }
        canvas.drawRect(0, 0, w, h, vignette);
        if (drifting && isShown()) {
            removeCallbacks(tick);
            postDelayed(tick, 33);
        }
    }
}
