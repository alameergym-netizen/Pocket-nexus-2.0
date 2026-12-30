package com.limelight.pocket.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.TextUtils;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.PocketPrefs;

/** Shared look-and-feel helpers for the console screens. */
public final class PocketUi {
    private PocketUi() {}

    /** Calm decelerating curve used for all motion (no overshoot). */
    public static final PathInterpolator EASE = new PathInterpolator(0.2f, 0f, 0f, 1f);

    /**
     * Applies the user's interface size by scaling the screen density for this context.
     * Every dp/sp in the console screens grows or shrinks with it.
     */
    /**
     * The hero's Play / Resume button: frosted glass (when the screen has live glass) tinted with
     * the accent, a light rim, and a soft glow of the accent under it.
     */
    public static void stylePlayPill(android.widget.TextView play) {
        if (play == null || Boolean.TRUE.equals(play.getTag(com.limelight.R.id.pocketHeroPlay))) {
            return;
        }
        play.setTag(com.limelight.R.id.pocketHeroPlay, Boolean.TRUE);
        Context c = play.getContext();
        float d = c.getResources().getDisplayMetrics().density;
        // Like the new consoles' and streaming apps' Play: solid white, black label, a capsule,
        // the one bright thing on the screen
        play.setBackground(playFace(d));
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            play.setForeground(null);
        }
        play.setTypeface(PocketFonts.semibold());
        play.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13.5f);
        play.setLetterSpacing(-0.01f);
        play.setIncludeFontPadding(false);
        play.setGravity(android.view.Gravity.CENTER);
        // Sized like a console's Play (it was a size too big next to the logo)
        play.setMinHeight(Math.round(34 * d));
        play.setMinWidth(Math.round(100 * d));
        play.setPadding(Math.round(16 * d), Math.round(8 * d), Math.round(21 * d), Math.round(8 * d));
        play.setShadowLayer(0f, 0f, 0f, 0);
        // Touch presses it; with buttons, the hero takes "focus" without stealing it from the row
        play.setFocusable(false);
        play.setClickable(true);
        play.setTextColor(0xFF0B0B0F);
        play.setElevation(6 * d);
        play.setClipToOutline(false);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            play.setOutlineSpotShadowColor(0xFF000000);
            play.setOutlineAmbientShadowColor(0xFF000000);
        }
    }

    /**
     * Play's face: a white capsule with a soft top-to-bottom sheen and a hairline edge, so it
     * reads as a solid, pressable thing (not a flat white shape) on bright art too.
     */
    public static android.graphics.drawable.Drawable playFace(float d) {
        android.graphics.drawable.GradientDrawable body = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFFFFF, 0xFFF4F4F7, 0xFFE4E4EA});
        body.setCornerRadius(PLAY_RADIUS_DP * d);
        body.setStroke(Math.max(1, Math.round(0.75f * d)), 0x1F000000);
        android.graphics.drawable.GradientDrawable shine = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x99FFFFFF, 0x00FFFFFF});
        shine.setCornerRadius(PLAY_RADIUS_DP * d);
        android.graphics.drawable.LayerDrawable face = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{body, shine});
        int in = Math.max(1, Math.round(1.5f * d));
        face.setLayerInset(1, in, in, in, Math.round(14 * d));
        return face;
    }

    /** The corner of Play and the hero's buttons (dp): a capsule. */
    public static final float PLAY_RADIUS_DP = 100f;

    public static Context wrapWithUiScale(Context base) {
        int percent;
        try {
            percent = PocketPrefs.uiScalePercent(base);
        } catch (RuntimeException e) {
            return base;
        }
        if (percent == 100 || percent < 50 || percent > 150) {
            return base;
        }
        Configuration config = new Configuration(base.getResources().getConfiguration());
        int baseDpi = config.densityDpi;
        if (baseDpi <= 0) {
            return base;
        }
        config.densityDpi = Math.max(120, Math.round(baseDpi * percent / 100f));
        return base.createConfigurationContext(config);
    }

    /** Haptics talk to a system service: done off the main thread so a move never waits on it. */
    private static final java.util.concurrent.ExecutorService HAPTICS =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    private static long quietUntil;

    /** No move sound for a moment (a screen placing its first focus isn't a move). */
    public static void quietFor(long ms) {
        quietUntil = android.os.SystemClock.uptimeMillis() + ms;
    }

    /** A very light tick when moving between items, like a console menu. */
    public static void tick(Context context) {
        if (android.os.SystemClock.uptimeMillis() < quietUntil) {
            return;
        }
        // (The sound brings its own tick: PocketSounds plays the haptic for every sound)
        com.limelight.pocket.PocketSounds.play(context, com.limelight.pocket.PocketSounds.NAV);
    }

    public static final int HAPTIC_TICK = 0;
    public static final int HAPTIC_CLICK = 1;
    public static final int HAPTIC_HEAVY = 2;
    public static final int HAPTIC_DOUBLE = 3;
    /** Two light taps: a page turned. */
    public static final int HAPTIC_PAGE = 4;
    /** A firm press and a lighter release: a choice made. */
    public static final int HAPTIC_CONFIRM = 5;
    /** Two strong knocks: careful, this one asks first. */
    public static final int HAPTIC_WARN = 6;
    /** A short swell: something opening under the thumb. */
    public static final int HAPTIC_OPEN = 7;
    private static long lastHaptic;

    /**
     * A short, crisp buzz in the hand, the kind that goes with what just happened: a tick for a
     * move, a click for a choice, a heavier one for opening something, two for "can't".
     */
    public static void haptic(Context context, final int kind) {
        if (context == null || !PocketPrefs.hapticsEnabled(context) || com.limelight.pocket.DockMode.docked()) {
            return; // (docked: the handheld is on a desk, not in hands)
        }
        final int strength = PocketPrefs.prefs(context).getInt("pocket_haptic_strength", 2);
        long now = android.os.SystemClock.uptimeMillis();
        if (kind == HAPTIC_TICK && now - lastHaptic < 35) {
            return; // holding the D-pad: not a rattle
        }
        lastHaptic = now;
        final Context app = context.getApplicationContext();
        HAPTICS.execute(() -> {
            try {
                Vibrator vibrator = (Vibrator) app.getSystemService(Context.VIBRATOR_SERVICE);
                if (vibrator == null || !vibrator.hasVibrator()) {
                    return;
                }
                if (kind >= HAPTIC_PAGE) {
                    pattern(vibrator, kind, strength);
                    return;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && strength != 2 && vibrator.hasAmplitudeControl()) {
                    // Light (1) or strong (3): a short pulse of that strength instead of the system's own
                    int ms = kind == HAPTIC_TICK ? 7 : kind == HAPTIC_HEAVY ? 22 : 14;
                    int amp = kind == HAPTIC_TICK ? 50 : kind == HAPTIC_HEAVY ? 170 : 110;
                    amp = Math.min(255, strength == 1 ? amp / 2 : Math.round(amp * 1.5f));
                    ms = strength == 1 ? Math.max(5, ms - 3) : ms + 6;
                    if (kind == HAPTIC_DOUBLE) {
                        vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, ms, 70, ms},
                                new int[]{0, amp, 0, amp}, -1));
                    }
                    else {
                        vibrator.vibrate(VibrationEffect.createOneShot(ms, amp));
                    }
                }
                else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    int effect = kind == HAPTIC_CLICK ? VibrationEffect.EFFECT_CLICK
                            : kind == HAPTIC_HEAVY ? VibrationEffect.EFFECT_HEAVY_CLICK
                            : kind == HAPTIC_DOUBLE ? VibrationEffect.EFFECT_DOUBLE_CLICK : VibrationEffect.EFFECT_TICK;
                    vibrator.vibrate(VibrationEffect.createPredefined(effect));
                }
                else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(kind == HAPTIC_TICK ? 8 : 18, kind == HAPTIC_TICK ? 60 : 140));
                }
            } catch (RuntimeException ignored) {
            }
        });
    }

    /** The richer feels, as waveforms where the motor can vary its strength (else the nearest one). */
    private static void pattern(Vibrator vibrator, int kind, int strength) {
        long[] timings;
        int[] amps;
        switch (kind) {
            case HAPTIC_PAGE:
                timings = new long[]{0, 6, 38, 9};
                amps = new int[]{0, 70, 0, 120};
                break;
            case HAPTIC_CONFIRM:
                timings = new long[]{0, 14, 46, 7};
                amps = new int[]{0, 170, 0, 60};
                break;
            case HAPTIC_WARN:
                timings = new long[]{0, 18, 60, 18};
                amps = new int[]{0, 190, 0, 190};
                break;
            default:
                timings = new long[]{0, 10, 10, 14};
                amps = new int[]{0, 60, 120, 180};
                break;
        }
        float scale = strength == 1 ? 0.55f : strength == 3 ? 1.35f : 1f;
        for (int i = 0; i < amps.length; i++) {
            if (amps[i] > 0) {
                amps[i] = Math.max(1, Math.min(255, Math.round(amps[i] * scale)));
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && vibrator.hasAmplitudeControl()) {
            vibrator.vibrate(VibrationEffect.createWaveform(timings, amps, -1));
        }
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            int effect = kind == HAPTIC_PAGE ? VibrationEffect.EFFECT_TICK
                    : kind == HAPTIC_WARN ? VibrationEffect.EFFECT_DOUBLE_CLICK
                    : kind == HAPTIC_OPEN ? VibrationEffect.EFFECT_HEAVY_CLICK : VibrationEffect.EFFECT_CLICK;
            vibrator.vibrate(VibrationEffect.createPredefined(effect));
        }
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(kind == HAPTIC_PAGE ? 8 : 18, kind == HAPTIC_PAGE ? 60 : 140));
        }
    }

    /** Sets text without flicker (kept as a helper so callers stay simple). */
    public static void swapText(final TextView view, final CharSequence text) {
        if (view != null && !TextUtils.equals(view.getText(), text)) {
            view.setText(text);
        }
    }

    /**
     * Frosted-glass effect: blurs everything inside the given view (Android 12+), used behind
     * overlays and panels. Falls back to dimming on older Android versions.
     */
    public static void setBackdropBlur(final View view, boolean on) {
        if (view == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Object tag = view.getTag(R.id.pocket_blur_animator);
            if (tag instanceof ValueAnimator) {
                ((ValueAnimator) tag).cancel();
            }
            // As deep as the look's glass (none with solid panels)
            Skin skin = Skin.of(view.getContext());
            final float full = skin.blurDp() * 0.72f * view.getResources().getDisplayMetrics().density;
            float target = on && skin.glass != Skin.GLASS_SOLID ? full : 0f;
            Object currentTag = view.getTag(R.id.pocket_blur_radius);
            float current = currentTag instanceof Float ? (Float) currentTag : 0f;
            if (!PocketPrefs.animationsEnabled(view.getContext())) {
                applyBlur(view, target, full);
                return;
            }
            ValueAnimator anim = ValueAnimator.ofFloat(current, target);
            anim.setDuration(on ? 320 : 220);
            anim.setInterpolator(EASE);
            anim.addUpdateListener(a -> applyBlur(view, (Float) a.getAnimatedValue(), full));
            view.setTag(R.id.pocket_blur_animator, anim);
            anim.start();
        }
        else {
            view.animate().alpha(on ? 0.35f : 1f).setDuration(220).start();
        }
    }

    /** Blurs it, its colours richer and a little darker the deeper it goes (so the glass over it glows). */
    private static void applyBlur(View view, float radius, float full) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            view.setTag(R.id.pocket_blur_radius, radius);
            if (radius < 0.5f) {
                view.setRenderEffect(null);
            }
            else {
                float k = Math.max(0f, Math.min(1f, radius / Math.max(1f, full)));
                android.graphics.ColorMatrix rich = new android.graphics.ColorMatrix();
                rich.setSaturation(1f + 0.35f * k);
                android.graphics.ColorMatrix dim = new android.graphics.ColorMatrix();
                float bright = 1f - 0.14f * k;
                dim.setScale(bright, bright, bright, 1f);
                rich.postConcat(dim);
                view.setRenderEffect(RenderEffect.createChainEffect(
                        RenderEffect.createColorFilterEffect(new android.graphics.ColorMatrixColorFilter(rich)),
                        RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)));
            }
        }
    }
}
