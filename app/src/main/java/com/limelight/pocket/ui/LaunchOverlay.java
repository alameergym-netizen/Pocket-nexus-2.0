package com.limelight.pocket.ui;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.pocket.ConsoleActivity;
import com.limelight.pocket.PocketPrefs;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The console-style "Starting <game>" screen shown while the stream connects: the game's art,
 * softly blurred and slowly drifting like a camera that never quite stops, soft lights in the
 * game's own colour rising behind the words, the name (or logo) coming into focus with a light
 * passing over it now and then, and a line that fills a step at a time as the stream connects.
 * When the game is there, the line completes, the words lift away and the screen opens onto it.
 */
public class LaunchOverlay extends FrameLayout {

    // The library hands over the selected game's art so this screen can show it
    private static String artTitle;
    private static Bitmap art;

    public static void rememberArt(String title, Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled() || title == null) {
            return;
        }
        // Just a reference: this runs on every move through the library, and copying the art
        // (it lives on the GPU) stalled a frame each time
        art = bitmap;
        artTitle = title;
    }

    private static Bitmap artFor(String title) {
        return title != null && title.equals(artTitle) && art != null && !art.isRecycled() ? art : null;
    }

    /** The art for the very next launch (from a game's page: its own key art or cover). */
    private static Bitmap nextArt;
    private static boolean nextWide;
    private static long nextAt;

    public static void rememberNext(Bitmap bitmap, boolean wide) {
        nextArt = bitmap;
        nextWide = wide;
        nextAt = SystemClock.uptimeMillis();
    }

    private static boolean nextFresh() {
        return nextArt != null && !nextArt.isRecycled() && SystemClock.uptimeMillis() - nextAt < 20000;
    }

    /** The name of the game whose art was remembered last (for a launch that knows no name). */
    public static String lastTitle() {
        return artTitle;
    }

    /**
     * When the screen that starts the game already showed this screen (a cover over the library,
     * or a game's page fading into it), the stream's own copy carries on without arriving again.
     */
    private static long coverAt;
    private boolean cover;

    /** This one stands in for the stream's (it arrives; the stream's then just carries on). */
    public LaunchOverlay asCover() {
        cover = true;
        coverAt = SystemClock.uptimeMillis();
        return this;
    }

    // ... and its logo and wide key art, when it has them (SteamGridDB)
    private static String logoTitle;
    private static Bitmap logo;
    private static String keyArtTitle;
    private static Bitmap keyArt;

    public static void rememberLogo(String title, Bitmap bitmap) {
        logoTitle = title;
        logo = bitmap;
    }

    public static void rememberKeyArt(String title, Bitmap bitmap) {
        keyArtTitle = title;
        keyArt = bitmap;
    }

    /** Where the line goes after one more step: a good stride, but never all the way before the end. */
    static float stepped(float target) {
        return target + (0.92f - target) * 0.38f;
    }

    /** The art never comes all the way back to its size, so its slow drift never shows an edge. */
    private static final float REST_SCALE = 1.045f;

    private final float d;
    private final boolean animate;
    private final LinearLayout column;
    private final TextView caption;
    private final TextView status;
    private final TextView detailView;
    private final ImageView image;
    private final Lights lights;
    private final Progress progress;
    private View name;
    private LinearGradient titleSheen;
    private final Matrix sheenMatrix = new Matrix();
    private boolean sheenResting;
    private float imageAlpha = 1f;
    private ObjectAnimator kenBurns;
    private final List<ValueAnimator> running = new ArrayList<>();
    /** A tip at the foot, a new one every few seconds (like a console's loading screen). */
    private final TextView tip;
    private final String[] tips;
    private int tipAt;
    private final Runnable nextTip = new Runnable() {
        @Override
        public void run() {
            if (tips.length < 2 || !isAttachedToWindow()) {
                return;
            }
            tipAt = (tipAt + 1) % tips.length;
            lastTip = tipAt;
            PocketMotion.swapText(tip, tipText(tipAt), 1);
            postDelayed(this, TIP_MS);
        }
    };
    static final long TIP_MS = 6500;
    /** Still not there after this long: a word on what to check (B still cancels). */
    static final long SLOW_MS = 15000;
    private TextView slowNote;
    private final Runnable slow = new Runnable() {
        @Override
        public void run() {
            if (slowNote == null || !isAttachedToWindow()) {
                return;
            }
            slowNote.setVisibility(VISIBLE);
            if (animate) {
                focusIn(slowNote, 0, 520, 6);
            }
        }
    };
    /** The tip shown last (the stream's own copy of a cover carries on with the same one). */
    private static int lastTip = -1;

    public LaunchOverlay(Context context, String title, String detail, ConsoleActivity.Hint... hintItems) {
        super(context);
        d = getResources().getDisplayMetrics().density;
        animate = PocketPrefs.animationsEnabled(context);
        setClickable(true);
        setBackgroundColor(0xFF000000);

        image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        Bitmap wide = title != null && title.equals(keyArtTitle) ? keyArt : null;
        Bitmap bitmap = wide != null ? wide : artFor(title);
        if (wide == null && nextFresh() && (bitmap == null || nextWide)) {
            // Handed over by the game's page just now
            if (nextWide) {
                wide = nextArt;
                bitmap = nextArt;
            }
            else {
                bitmap = nextArt;
            }
        }
        // The lights and the line take the game's own colour (else the accent)
        Skin skin = Skin.of(context);
        int tint = skin.accent;
        int tint2 = skin.accent2;
        if (bitmap != null && !bitmap.isRecycled() && PocketPrefs.colorBackgroundArt(context)
                && !HeroArt.isPlaceholder(bitmap)) {
            int vibrant = HeroArt.vibrantColor(bitmap);
            if (vibrant != 0) {
                tint = vibrant | 0xFF000000;
                tint2 = Skin.second(tint);
            }
        }
        if (wide == null && bitmap != null
                && !PocketPrefs.BACKDROP_ART.equals(PocketPrefs.backdrop(context))) {
            // Ambient style: no blown-up cover, just the game's colour glowing behind the title
            int glow = PocketPrefs.colorBackgroundArt(context) && !HeroArt.isPlaceholder(bitmap)
                    ? HeroArt.vibrantColor(bitmap) : 0;
            if (glow != 0) {
                GradientDrawable light = new GradientDrawable();
                light.setGradientType(GradientDrawable.RADIAL_GRADIENT);
                light.setGradientCenter(0.78f, 0.1f);
                light.setGradientRadius(Math.max(context.getResources().getDisplayMetrics().widthPixels,
                        context.getResources().getDisplayMetrics().heightPixels) * 0.75f);
                light.setColors(new int[]{PocketTheme.withAlpha(glow, 0x80), PocketTheme.withAlpha(glow, 0x22), 0x00000000});
                image.setImageDrawable(light);
                image.setScaleType(ImageView.ScaleType.FIT_XY);
            }
            bitmap = null;
        }
        if (bitmap != null) {
            image.setImageBitmap(bitmap);
            // Key art is made to be seen: only a light blur; a cover is blown up, so more
            imageAlpha = wide != null ? 0.62f : 0.5f;
            image.setAlpha(imageAlpha);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                float blur = wide != null ? 6f : 36f;
                image.setRenderEffect(RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP));
            }
            if (!PocketPrefs.colorBackgroundArt(context)) {
                ColorMatrix mono = new ColorMatrix();
                mono.setSaturation(0f);
                image.setColorFilter(new ColorMatrixColorFilter(mono));
            }
        }
        if (animate) {
            image.setScaleX(REST_SCALE);
            image.setScaleY(REST_SCALE);
        }
        addView(image, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View scrim = new View(context);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xE6000000, 0x99000000, 0x33000000}));
        addView(scrim, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // ... and a little darker at the foot, where the buttons are
        View foot = new View(context);
        foot.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0x00000000, 0xA6000000}));
        addView(foot, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        lights = new Lights(context, tint, tint2, animate);
        addView(lights, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        LayoutParams colLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.START | Gravity.CENTER_VERTICAL);
        colLp.setMarginStart(dp(48));
        addView(column, colLp);

        caption = text(10.5f, 0x99FFFFFF, true);
        caption.setAllCaps(true);
        caption.setLetterSpacing(0.24f);
        caption.setText(context.getString(com.limelight.R.string.pocket_launch_caption));
        column.addView(caption);

        Bitmap mark = title != null && title.equals(logoTitle) ? logo : null;
        if (mark != null && !mark.isRecycled()) {
            // The game's logo in place of its name
            SheenLogo logoView = new SheenLogo(context);
            logoView.setImageBitmap(mark);
            logoView.setAdjustViewBounds(true);
            logoView.setMaxWidth(dp(420));
            logoView.setMaxHeight(dp(84));
            logoView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logoView.setContentDescription(title);
            LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            logoLp.topMargin = dp(10);
            logoLp.bottomMargin = dp(8);
            column.addView(logoView, logoLp);
            name = logoView;
        }
        else {
            TextView titleView = text(30, 0xFFFFFFFF, true);
            titleView.setText(title);
            titleView.setMaxWidth(dp(560));
            titleView.setMaxLines(2);
            titleView.setPadding(0, dp(6), 0, dp(4));
            titleView.setShadowLayer(dp(18), 0, 0, 0x66000000);
            if (animate) {
                // Brushed metal: a light can pass over it (see sheen())
                titleSheen = new LinearGradient(0, 0, 1, 0, new int[]{0xFFE4E4EA, 0xFFFFFFFF, 0xFFE4E4EA},
                        new float[]{0.3f, 0.5f, 0.7f}, Shader.TileMode.CLAMP);
                sheenMatrix.setTranslate(-100000f, 0f);
                titleSheen.setLocalMatrix(sheenMatrix);
                titleView.getPaint().setShader(titleSheen);
            }
            column.addView(titleView);
            name = titleView;
        }

        detailView = text(12.5f, 0xA3FFFFFF, false);
        detailView.setText(detail);
        detailView.setVisibility(detail == null || detail.isEmpty() ? GONE : VISIBLE);
        column.addView(detailView);

        progress = new Progress(context, tint, tint2, animate);
        LinearLayout.LayoutParams progressLp = new LinearLayout.LayoutParams(dp(260), dp(14));
        progressLp.topMargin = dp(20);
        column.addView(progress, progressLp);

        status = text(11.5f, 0x8CFFFFFF, false);
        status.setPadding(0, dp(6), 0, 0);
        column.addView(status);

        if (hintItems != null && hintItems.length > 0) {
            // (Only the stream's own screen: a cover gives way by itself)
            slowNote = text(11.5f, 0xFFFFC46B, false);
            slowNote.setText(context.getString(com.limelight.R.string.pocket_launch_slow));
            slowNote.setMaxWidth(dp(460));
            slowNote.setPadding(0, dp(8), 0, 0);
            slowNote.setVisibility(GONE);
            column.addView(slowNote);
        }

        tips = context.getResources().getStringArray(com.limelight.R.array.pocket_launch_tips);
        boolean afterCover = SystemClock.uptimeMillis() - coverAt < 8000 && lastTip >= 0 && lastTip < tips.length;
        tipAt = afterCover ? lastTip : tips.length > 0 ? new Random().nextInt(tips.length) : 0;
        lastTip = tipAt;
        tip = text(11.5f, 0x8CFFFFFF, false);
        tip.setMaxWidth(dp(520));
        tip.setMaxLines(2);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            // Two lines of the same length, never one word alone on the second
            tip.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
        }
        tip.setText(tipText(tipAt));
        LayoutParams tipLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.START);
        tipLp.setMarginStart(dp(48));
        tipLp.bottomMargin = dp(22);
        addView(tip, tipLp);

        LinearLayout hints = new LinearLayout(context);
        hints.setOrientation(LinearLayout.HORIZONTAL);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams hintsLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        hintsLp.bottomMargin = dp(20);
        hintsLp.setMarginEnd(dp(28));
        addView(hints, hintsLp);
        ConsoleActivity.fillHintBar(context, hints, hintItems);
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    /** "TIP  Hold Back..." : the word small and lit, the tip after it. */
    private CharSequence tipText(int i) {
        if (tips.length == 0) {
            return "";
        }
        String label = getContext().getString(com.limelight.R.string.pocket_launch_tip);
        android.text.SpannableString out = new android.text.SpannableString(label + "   " + tips[i]);
        out.setSpan(new android.text.style.ForegroundColorSpan(0xCCFFFFFF), 0, label.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new android.text.style.RelativeSizeSpan(0.82f), 0, label.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, label.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return out;
    }

    private TextView text(float sp, int color, boolean medium) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (medium) {
            t.setTypeface(com.limelight.pocket.ui.PocketFonts.medium());
        }
        return t;
    }

    /** The step the stream is on ("Connecting", "Starting the game"...): the line moves on with it. */
    public void setStatus(String text) {
        if (TextUtils.isEmpty(text) || TextUtils.equals(text, status.getText())) {
            return;
        }
        boolean first = TextUtils.isEmpty(status.getText());
        if (animate && !first && isAttachedToWindow()) {
            PocketMotion.swapText(status, text, 1);
        }
        else {
            status.setText(text);
        }
        progress.step();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!animate) {
            postDelayed(slow, SLOW_MS);
            return;
        }
        boolean carriesOn = !cover && SystemClock.uptimeMillis() - coverAt < 8000;
        if (carriesOn) {
            // The same screen was already up (the library's cover): no second arrival
            zoom(1.07f, 7000);
        }
        else {
            arrive();
        }
        drift();
        sheen(carriesOn ? 500 : 1300);
        if (!carriesOn) {
            focusIn(tip, 900, 700, 0);
        }
        postDelayed(nextTip, TIP_MS);
        postDelayed(slow, SLOW_MS);
    }

    /** The art settles slowly from `from` to its resting size. */
    private void zoom(float from, long duration) {
        kenBurns = ObjectAnimator.ofFloat(image, View.SCALE_X, from, REST_SCALE);
        kenBurns.setDuration(duration);
        kenBurns.setInterpolator(PocketUi.EASE);
        kenBurns.addUpdateListener(a -> image.setScaleY(image.getScaleX()));
        kenBurns.start();
    }

    /** Like a film's opening: the art out of black, the caption opening out, the words coming into focus. */
    private void arrive() {
        image.setAlpha(0f);
        image.animate().alpha(imageAlpha).setStartDelay(0).setDuration(900).setInterpolator(PocketUi.EASE).start();
        zoom(1.14f, 9000);
        lights.setAlpha(0f);
        lights.animate().alpha(1f).setStartDelay(200).setDuration(1400).setInterpolator(PocketUi.EASE).start();

        caption.setAlpha(0f);
        ValueAnimator open = ValueAnimator.ofFloat(0f, 1f);
        open.setDuration(1200);
        open.setInterpolator(new DecelerateInterpolator(2.2f));
        open.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            caption.setAlpha(Math.min(1f, f * 1.6f));
            caption.setLetterSpacing(0.62f - 0.38f * f);
        });
        open.start();
        running.add(open);

        focusIn(name, 160, 860, 18);
        focusIn(detailView, 320, 640, 8);
        focusIn(progress, 420, 640, 0);
        focusIn(status, 480, 640, 6);
    }

    /** Comes in from a little below, out of focus into focus. */
    private void focusIn(final View v, long delay, long duration, final float blurDp) {
        if (v == null || v.getVisibility() != VISIBLE) {
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(dp(10));
        final boolean blur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0;
        ValueAnimator in = ValueAnimator.ofFloat(0f, 1f);
        in.setStartDelay(delay);
        in.setDuration(duration);
        in.setInterpolator(new DecelerateInterpolator(2f));
        in.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            v.setAlpha(f);
            v.setTranslationY(dp(10) * (1f - f));
            if (blur) {
                float r = blurDp * d * (1f - f);
                v.setRenderEffect(r > 0.5f ? RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL) : null);
            }
        });
        in.start();
        running.add(in);
    }

    /** The art drifts slowly sideways and back. */
    private void drift() {
        final float span = dp(12);
        ValueAnimator drift = ValueAnimator.ofFloat(-1f, 1f);
        drift.setDuration(16000);
        drift.setRepeatMode(ValueAnimator.REVERSE);
        drift.setRepeatCount(ValueAnimator.INFINITE);
        drift.setInterpolator(new AccelerateDecelerateInterpolator());
        drift.addUpdateListener(a -> image.setTranslationX(span * (float) a.getAnimatedValue()));
        drift.start();
        running.add(drift);
    }

    /** Now and then a light passes over the name, left to right, like over polished metal. */
    private void sheen(long delay) {
        if (name == null || (titleSheen == null && !(name instanceof SheenLogo))) {
            return;
        }
        ValueAnimator pass = ValueAnimator.ofFloat(0f, 1f);
        pass.setStartDelay(delay);
        pass.setDuration(5200);
        pass.setRepeatCount(ValueAnimator.INFINITE);
        pass.setInterpolator(new LinearInterpolator());
        pass.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            // The pass takes the first 40% of each loop; then it rests
            float p = f < 0.4f ? PocketUi.EASE.getInterpolation(f / 0.4f) : -1f;
            if (p < 0f && sheenResting) {
                return;
            }
            sheenResting = p < 0f;
            if (name instanceof SheenLogo) {
                ((SheenLogo) name).setSheen(p);
                return;
            }
            float w = Math.max(1f, name.getWidth());
            float band = Math.max(dp(90), w * 0.45f);
            sheenMatrix.setScale(band, 1f);
            sheenMatrix.postSkew(-0.35f, 0f);
            sheenMatrix.postTranslate(p < 0f ? -100000f : -band + p * (w + band * 1.6f), 0f);
            titleSheen.setLocalMatrix(sheenMatrix);
            name.invalidate();
        });
        pass.start();
        running.add(pass);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(nextTip);
        removeCallbacks(slow);
        for (ValueAnimator a : running) {
            a.cancel();
        }
        running.clear();
        if (kenBurns != null) {
            kenBurns.cancel();
        }
        super.onDetachedFromWindow();
    }

    /** The line completes, the words lift away out of focus, and the screen opens onto the game. */
    public void dismiss() {
        final ViewGroup parent = (ViewGroup) getParent();
        if (parent == null) {
            return;
        }
        progress.finish();
        lights.release();
        if (!animate) {
            parent.removeView(this);
            return;
        }
        if (kenBurns != null) {
            kenBurns.cancel();
        }
        column.animate().alpha(0f).translationY(-dp(14)).setStartDelay(60).setDuration(240)
                .setInterpolator(PocketUi.EASE).start();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ValueAnimator away = ValueAnimator.ofFloat(0f, 1f);
            away.setStartDelay(60);
            away.setDuration(240);
            away.addUpdateListener(a -> {
                float r = 14 * d * (float) a.getAnimatedValue();
                column.setRenderEffect(r > 0.5f ? RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL) : null);
            });
            away.start();
            running.add(away);
        }
        image.animate().scaleX(image.getScaleX() + 0.07f).scaleY(image.getScaleY() + 0.07f)
                .setStartDelay(0).setDuration(520).setInterpolator(PocketUi.EASE).start();
        animate().alpha(0f).setStartDelay(140).setDuration(320).setInterpolator(PocketUi.EASE)
                .withEndAction(() -> parent.removeView(this)).start();
    }

    /**
     * The way into the game: a line that fills a step at a time as the stream connects (creeping
     * on between steps, so it never looks stuck), a light running along what is done, and a
     * glowing head that breathes.
     */
    private static final class Progress extends View {
        private final boolean moving;
        private final float d;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint head = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final LinearGradient fillShader;
        private final LinearGradient shineShader;
        private final RadialGradient headShader;
        private final Matrix m = new Matrix();
        private final RectF r = new RectF();
        private float value;
        private float target = 0.04f;
        private boolean done;
        private long last;
        private long born;

        Progress(Context c, int tint, int tint2, boolean moving) {
            super(c);
            this.moving = moving;
            d = c.getResources().getDisplayMetrics().density;
            track.setColor(0x24FFFFFF);
            fillShader = new LinearGradient(0, 0, 1, 0, tint, tint2, Shader.TileMode.CLAMP);
            fill.setShader(fillShader);
            shineShader = new LinearGradient(0, 0, 1, 0, new int[]{0x00FFFFFF, 0xB3FFFFFF, 0x00FFFFFF},
                    null, Shader.TileMode.CLAMP);
            shine.setShader(shineShader);
            headShader = new RadialGradient(0, 0, 1, new int[]{PocketTheme.withAlpha(tint2, 0xB3),
                    PocketTheme.withAlpha(tint2, 0x33), 0x00000000}, new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP);
            head.setShader(headShader);
            dot.setColor(0xFFFFFFFF);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (!moving) {
                value = target;
            }
        }

        void step() {
            if (!done) {
                target = stepped(target);
            }
            if (!moving) {
                value = target;
            }
            invalidate();
        }

        void finish() {
            done = true;
            target = 1f;
            if (!moving) {
                value = 1f;
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            long now = SystemClock.uptimeMillis();
            if (born == 0) {
                born = now;
            }
            float dt = last == 0 ? 0.016f : Math.min(0.05f, (now - last) / 1000f);
            last = now;
            if (moving) {
                if (!done) {
                    target += (0.9f - target) * dt * 0.05f;
                }
                value += (target - value) * Math.min(1f, dt * (done ? 12f : 3.5f));
            }
            float w = getWidth();
            float h = getHeight();
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            if (rtl) {
                c.save();
                c.scale(-1f, 1f, w / 2f, 0f);
            }
            float cy = h / 2f;
            float th = 3f * d;
            r.set(0, cy - th / 2f, w, cy + th / 2f);
            c.drawRoundRect(r, th / 2f, th / 2f, track);
            float fx = Math.max(th, w * Math.min(1f, value));
            m.setScale(fx, 1f);
            fillShader.setLocalMatrix(m);
            r.set(0, cy - th / 2f, fx, cy + th / 2f);
            c.drawRoundRect(r, th / 2f, th / 2f, fill);
            if (moving) {
                // A light runs along what is done
                float t = ((now - born) % 1700L) / 1700f;
                float band = 54f * d;
                m.setScale(band, 1f);
                m.postTranslate(-band + t * (fx + band), 0f);
                shineShader.setLocalMatrix(m);
                c.drawRoundRect(r, th / 2f, th / 2f, shine);
            }
            // The glowing head
            float hr = 7f * d * (moving ? 1f + 0.14f * (float) Math.sin((now - born) / 260.0) : 1f);
            m.setScale(hr, hr);
            m.postTranslate(fx, cy);
            headShader.setLocalMatrix(m);
            c.drawCircle(fx, cy, hr, head);
            c.drawCircle(fx, cy, 1.9f * d, dot);
            if (rtl) {
                c.restore();
            }
            if (moving && isAttachedToWindow()) {
                postInvalidateOnAnimation();
            }
        }
    }

    /** Soft lights in the game's colour rising slowly behind the words, and a glow that breathes. */
    private static final class Lights extends View {
        private static final int COUNT = 18;
        private final boolean moving;
        private final int tint;
        private final int tint2;
        private final float d;
        private final float[] x = new float[COUNT];
        private final float[] y = new float[COUNT];
        private final float[] size = new float[COUNT];
        private final float[] speed = new float[COUNT];
        private final float[] phase = new float[COUNT];
        private final float[] depth = new float[COUNT];
        private final Paint glow = new Paint();
        private final Paint glow2 = new Paint();
        private PorterDuffColorFilter first;
        private PorterDuffColorFilter second;
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF();
        private Bitmap dot;
        private long born;
        private long last;
        private float rise = 1f;
        private float fade = 1f;
        private boolean released;

        Lights(Context c, int tint, int tint2, boolean moving) {
            super(c);
            this.tint = tint;
            this.tint2 = tint2;
            this.moving = moving;
            d = c.getResources().getDisplayMetrics().density;
            Random rnd = new Random(11);
            for (int i = 0; i < COUNT; i++) {
                // More of them behind the words, on the left
                x[i] = (float) Math.pow(rnd.nextFloat(), 1.35) * 0.95f;
                y[i] = rnd.nextFloat();
                size[i] = 10f + rnd.nextFloat() * 46f;
                speed[i] = 0.010f + rnd.nextFloat() * 0.022f;
                phase[i] = rnd.nextFloat() * 6.283f;
                depth[i] = 0.3f + rnd.nextFloat() * 0.7f;
            }
            first = new PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN);
            second = new PorterDuffColorFilter(tint2, PorterDuff.Mode.SRC_IN);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        /** The screen opens onto the game: the lights rise away and fade. */
        void release() {
            released = true;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w > 0 && h > 0) {
                glow.setShader(new RadialGradient(w * 0.2f, h * 0.56f, Math.max(w, h) * 0.6f,
                        new int[]{PocketTheme.withAlpha(tint, 0x40), PocketTheme.withAlpha(tint, 0x14), 0x00000000},
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                // ... and the second colour, across from it
                glow2.setShader(new RadialGradient(w * 0.92f, h * 0.06f, Math.max(w, h) * 0.5f,
                        new int[]{PocketTheme.withAlpha(tint2, 0x33), PocketTheme.withAlpha(tint2, 0x0F), 0x00000000},
                        new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            }
        }

        private Bitmap dot() {
            if (dot == null) {
                int s = 64;
                dot = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
                Canvas dc = new Canvas(dot);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setShader(new RadialGradient(s / 2f, s / 2f, s / 2f, new int[]{0xFFFFFFFF, 0x66FFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
                dc.drawCircle(s / 2f, s / 2f, s / 2f, p);
            }
            return dot;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            long now = SystemClock.uptimeMillis();
            if (born == 0) {
                born = now;
            }
            float dt = last == 0 ? 0.016f : Math.min(0.05f, (now - last) / 1000f);
            last = now;
            float t = (now - born) / 1000f;
            if (released) {
                rise += dt * 9f;
                fade = Math.max(0f, fade - dt * 2.4f);
            }
            float breathe = moving ? 0.78f + 0.22f * (float) Math.sin(t * 1.75f) : 1f;
            glow.setAlpha(Math.round(255 * breathe * fade));
            c.drawRect(0, 0, w, h, glow);
            glow2.setAlpha(Math.round(255 * (moving ? 0.78f - 0.22f * (float) Math.sin(t * 1.75f) : 1f) * fade));
            c.drawRect(0, 0, w, h, glow2);
            Bitmap light = dot();
            for (int i = 0; i < COUNT; i++) {
                if (moving) {
                    y[i] -= speed[i] * dt * rise;
                    if (y[i] < -0.1f) {
                        y[i] += 1.2f;
                    }
                }
                float yy = y[i];
                float xx = x[i] + 0.014f * (float) Math.sin(t * 0.5f + phase[i]);
                float s = size[i] * d * (0.6f + 0.4f * depth[i]);
                float edge = Math.max(0f, Math.min(1f, Math.min(yy + 0.1f, 1.1f - yy) * 3f));
                float twinkle = moving ? 0.55f + 0.45f * (float) Math.sin(t * (0.7f + depth[i]) + phase[i]) : 0.8f;
                float a = 0.42f * depth[i] * twinkle * edge * fade;
                if (a < 0.01f) {
                    continue;
                }
                dotPaint.setColorFilter(i % 3 == 0 ? second : first);
                dotPaint.setAlpha(Math.round(255 * a));
                float cx = xx * w;
                float cy = yy * h;
                r.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f);
                c.drawBitmap(light, null, r, dotPaint);
            }
            if (moving && isAttachedToWindow() && fade > 0f) {
                postInvalidateOnAnimation();
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (dot != null) {
                dot.recycle();
                dot = null;
            }
        }
    }

    /** The game's logo, with a light that can pass over it (only where the logo is). */
    private static final class SheenLogo extends ImageView {
        private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final LinearGradient shader;
        private final Matrix m = new Matrix();
        private float pos = -1f;

        SheenLogo(Context c) {
            super(c);
            shader = new LinearGradient(0, 0, 1, 0, new int[]{0x00FFFFFF, 0x99FFFFFF, 0x00FFFFFF},
                    null, Shader.TileMode.CLAMP);
            band.setShader(shader);
            band.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        }

        /** Where the light is, 0..1 across; below 0: none. */
        void setSheen(float p) {
            pos = p;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            if (pos < 0f || getWidth() <= 0) {
                super.onDraw(c);
                return;
            }
            int save = c.saveLayer(0, 0, getWidth(), getHeight(), null);
            super.onDraw(c);
            float w = getWidth();
            float bw = Math.max(w * 0.4f, 60f);
            m.setScale(bw, 1f);
            m.postSkew(-0.35f, 0f);
            m.postTranslate(-bw + pos * (w + bw * 1.6f), 0f);
            shader.setLocalMatrix(m);
            c.drawRect(0, 0, w, getHeight(), band);
            c.restoreToCount(save);
        }
    }
}
