package com.limelight.pocket.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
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
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ConsoleActivity;
import com.limelight.pocket.PocketPrefs;

import java.util.ArrayList;
import java.util.List;

/**
 * The connecting screen: one screen from pressing A to the game. Three steps, each lit in turn:
 * wake the PC (when it was asleep), start the game on it, connect the stream; a bar that fills as
 * they go, the stream's settings as small chips, and the game's art softly behind. The start
 * screen shows it while it wakes a PC; the stream's own copy carries on from it.
 */
public class LaunchOverlay extends FrameLayout {

    public static final int STEP_WAKE = 0;
    public static final int STEP_START = 1;
    public static final int STEP_CONNECT = 2;
    /** The stream's own stages (platform, RTSP, control, video, audio, input...): about this many. */
    static final int NATIVE_STAGES = 11;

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
     * the start screen waking the PC), the stream's own copy carries on without arriving again.
     */
    private static long coverAt;
    private boolean cover;

    /** This one stands in for the stream's (it arrives; the stream's then just carries on). */
    public LaunchOverlay asCover() {
        cover = true;
        coverAt = SystemClock.uptimeMillis();
        return this;
    }

    /** The PC was just woken for this game: how long it took (the stream's copy says so). */
    private static long wokeAt;
    private static long wokeMs;

    public static void noteWoke(long tookMs) {
        wokeMs = tookMs;
        wokeAt = SystemClock.uptimeMillis();
    }

    private static boolean wokeFresh() {
        return wokeAt > 0 && SystemClock.uptimeMillis() - wokeAt < 90000;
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

    /** The stream's settings as the chips show them: 1080p, 120 FPS, HEVC, 80 Mbps, HDR. */
    public static List<String> chips(int height, float fps, int bitrateKbps, String codec, boolean hdr) {
        List<String> out = new ArrayList<>();
        if (height > 0) {
            out.add(height + "p");
        }
        if (fps > 0) {
            out.add(Math.round(fps) + " FPS");
        }
        if (codec != null && codec.startsWith("FORCE_")) {
            String c = codec.substring("FORCE_".length());
            out.add("H264".equals(c) ? "H.264" : c);
        }
        if (bitrateKbps > 0) {
            float mbps = bitrateKbps / 1000f;
            out.add((mbps >= 10 || mbps == Math.round(mbps) ? String.valueOf(Math.round(mbps))
                    : String.format(java.util.Locale.ROOT, "%.1f", mbps)) + " Mbps");
        }
        if (hdr) {
            out.add("HDR");
        }
        return out;
    }

    /** The tip under the steps: how to get back to Cocoon, when Cocoon is Home and Home's hold does that. */
    public static String cocoonTip(Context context) {
        try {
            if (com.limelight.pocket.CocoonLink.isHomeAppCached(context)
                    && com.limelight.pocket.ButtonActions.get(context, com.limelight.pocket.ButtonActions.BUTTON_HOME,
                    com.limelight.pocket.ButtonActions.GESTURE_HOLD) == com.limelight.pocket.PocketAction.ANDROID_HOME) {
                return context.getString(R.string.pocket_launch_cocoon_tip);
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    private final float d;
    private final int accent;
    private final boolean animate;
    private final LinearLayout column;
    private final TextView caption;
    private final TextView status;
    private final TextView tip;
    private final LinearLayout chipRow;
    private final ImageView image;
    private final Line progress;
    private final StepDot[] dots = new StepDot[3];
    private final TextView[] subs = new TextView[3];
    private final TextView[] labels = new TextView[3];
    private final Line[] links = new Line[2];
    private int step = STEP_START;
    private int nativeStages;
    private long wakeStartedAt;
    /** How the stream reaches the PC (USB-C, Wi-Fi): shown under Connect. */
    private String link;
    private final Runnable wakeTick = new Runnable() {
        @Override
        public void run() {
            if (step != STEP_WAKE) {
                return;
            }
            long s = (SystemClock.uptimeMillis() - wakeStartedAt) / 1000;
            subs[STEP_WAKE].setText(getContext().getString(R.string.pocket_launch_seconds, (int) s));
            progress.to(0.04f + 0.26f * Math.min(1f, s / 40f), animate);
            postDelayed(this, 1000);
        }
    };

    public LaunchOverlay(Context context, String title, String detail, ConsoleActivity.Hint... hintItems) {
        super(context);
        d = getResources().getDisplayMetrics().density;
        accent = PocketPrefs.accentColor(context);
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
        if (wide == null && bitmap != null
                && !PocketPrefs.BACKDROP_ART.equals(PocketPrefs.backdrop(context))) {
            // Ambient style: no blown-up cover, just the game's colour glowing behind the title
            int glow = PocketPrefs.colorBackgroundArt(context) && !HeroArt.isPlaceholder(bitmap)
                    ? HeroArt.vibrantColor(bitmap) : 0;
            if (glow != 0) {
                GradientDrawable light = new GradientDrawable();
                light.setGradientType(GradientDrawable.RADIAL_GRADIENT);
                light.setGradientCenter(0.5f, 0.3f);
                light.setGradientRadius(Math.max(context.getResources().getDisplayMetrics().widthPixels,
                        context.getResources().getDisplayMetrics().heightPixels) * 0.7f);
                light.setColors(new int[]{PocketTheme.withAlpha(glow, 0x70), PocketTheme.withAlpha(glow, 0x1C), 0x00000000});
                image.setImageDrawable(light);
                image.setScaleType(ImageView.ScaleType.FIT_XY);
            }
            bitmap = null;
        }
        if (bitmap != null) {
            image.setImageBitmap(bitmap);
            // Key art is made to be seen: only a light blur; a cover is blown up, so more
            image.setAlpha(wide != null ? 0.55f : 0.42f);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                float blur = wide != null ? 8f : 36f;
                image.setRenderEffect(RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP));
            }
            if (!PocketPrefs.colorBackgroundArt(context)) {
                ColorMatrix mono = new ColorMatrix();
                mono.setSaturation(0f);
                image.setColorFilter(new ColorMatrixColorFilter(mono));
            }
        }
        addView(image, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Darker towards the edges: the steps in the middle read on any art
        View scrim = new View(context);
        GradientDrawable shade = new GradientDrawable();
        shade.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        shade.setGradientCenter(0.5f, 0.45f);
        shade.setGradientRadius(Math.max(context.getResources().getDisplayMetrics().widthPixels,
                context.getResources().getDisplayMetrics().heightPixels) * 0.62f);
        shade.setColors(new int[]{0x8C000000, 0xE0000000, 0xFF000000});
        scrim.setBackground(shade);
        addView(scrim, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        LayoutParams colLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER);
        colLp.bottomMargin = dp(36);
        addView(column, colLp);

        caption = text(11, accent, PocketFonts.bold());
        caption.setAllCaps(true);
        caption.setLetterSpacing(0.2f);
        caption.setText(context.getString(R.string.pocket_launch_caption));
        caption.setGravity(Gravity.CENTER);
        column.addView(caption);

        Bitmap mark = title != null && title.equals(logoTitle) ? logo : null;
        if (mark != null) {
            // The game's logo in place of its name
            ImageView logoView = new ImageView(context);
            logoView.setImageBitmap(mark);
            logoView.setAdjustViewBounds(true);
            logoView.setMaxWidth(dp(380));
            logoView.setMaxHeight(dp(70));
            logoView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            logoView.setContentDescription(title);
            LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            logoLp.topMargin = dp(10);
            logoLp.bottomMargin = dp(6);
            column.addView(logoView, logoLp);
        }
        else {
            TextView titleView = text(30, 0xFFFFFFFF, PocketFonts.bold());
            titleView.setText(title);
            titleView.setGravity(Gravity.CENTER);
            titleView.setMaxWidth(dp(560));
            titleView.setMaxLines(2);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            titleView.setPadding(0, dp(6), 0, dp(4));
            column.addView(titleView);
        }

        TextView detailView = text(13, 0xFFB8C0CA, null);
        detailView.setText(detail);
        detailView.setGravity(Gravity.CENTER);
        detailView.setVisibility(detail == null || detail.isEmpty() ? GONE : VISIBLE);
        column.addView(detailView);

        // The three steps, joined by lines that fill as each is done
        LinearLayout steps = new LinearLayout(context);
        steps.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams stepsLp = new LinearLayout.LayoutParams(dp(480), ViewGroup.LayoutParams.WRAP_CONTENT);
        stepsLp.topMargin = dp(24);
        column.addView(steps, stepsLp);
        int[] names = {R.string.pocket_launch_step_wake, R.string.pocket_launch_step_start, R.string.pocket_launch_step_connect};
        for (int i = 0; i < 3; i++) {
            if (i > 0) {
                Line joint = new Line(context, 0xFF2A2F36, accent);
                LinearLayout.LayoutParams jointLp = new LinearLayout.LayoutParams(0, dp(2), 1f);
                jointLp.topMargin = dp(12);
                steps.addView(joint, jointLp);
                links[i - 1] = joint;
            }
            LinearLayout one = new LinearLayout(context);
            one.setOrientation(LinearLayout.VERTICAL);
            one.setGravity(Gravity.CENTER_HORIZONTAL);
            steps.addView(one, new LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.WRAP_CONTENT));
            dots[i] = new StepDot(context, accent);
            one.addView(dots[i], new LinearLayout.LayoutParams(dp(26), dp(26)));
            labels[i] = text(13, 0xFFFFFFFF, PocketFonts.semibold());
            labels[i].setText(context.getString(names[i]));
            labels[i].setGravity(Gravity.CENTER);
            labels[i].setPadding(0, dp(8), 0, 0);
            one.addView(labels[i]);
            subs[i] = text(11, 0xFFA3ACB8, null);
            subs[i].setGravity(Gravity.CENTER);
            subs[i].setSingleLine(true);
            subs[i].setEllipsize(TextUtils.TruncateAt.END);
            subs[i].setPadding(dp(4), dp(2), dp(4), 0);
            one.addView(subs[i], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        progress = new Line(context, 0xFF1C2026, accent);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(dp(480), dp(3));
        barLp.topMargin = dp(20);
        column.addView(progress, barLp);

        status = text(11, 0x99FFFFFF, null);
        status.setGravity(Gravity.CENTER);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setMaxWidth(dp(480));
        status.setPadding(0, dp(8), 0, 0);
        column.addView(status);

        chipRow = new LinearLayout(context);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setGravity(Gravity.CENTER);
        chipRow.setVisibility(GONE);
        LinearLayout.LayoutParams chipsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        chipsLp.topMargin = dp(14);
        column.addView(chipRow, chipsLp);

        tip = text(12, 0xFFA3ACB8, null);
        tip.setGravity(Gravity.CENTER);
        tip.setVisibility(GONE);
        LayoutParams tipLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        tipLp.bottomMargin = dp(56);
        addView(tip, tipLp);

        LinearLayout hints = new LinearLayout(context);
        hints.setOrientation(LinearLayout.HORIZONTAL);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams hintsLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hintsLp.bottomMargin = dp(18);
        addView(hints, hintsLp);
        ConsoleActivity.fillHintBar(context, hints, hintItems);

        // A stream started with the PC already awake: the first step is done
        subs[STEP_WAKE].setText(wokeFresh()
                ? context.getString(R.string.pocket_launch_awake_in, (int) Math.max(1, Math.round(wokeMs / 1000.0)))
                : context.getString(R.string.pocket_launch_awake));
        showStep(STEP_START, false);
    }

    /** It wakes the PC first (the start screen's copy): the first step is lit and counts the seconds. */
    public LaunchOverlay asWake() {
        caption.setText(getContext().getString(R.string.pocket_wake_caption));
        wakeStartedAt = SystemClock.uptimeMillis();
        step = STEP_WAKE;
        showStep(STEP_WAKE, false);
        removeCallbacks(wakeTick);
        post(wakeTick);
        return this;
    }

    /** The PC answered: on to starting the game, and the stream's copy carries on from here. */
    public void awake() {
        removeCallbacks(wakeTick);
        long took = wakeStartedAt > 0 ? SystemClock.uptimeMillis() - wakeStartedAt : 0;
        noteWoke(took);
        subs[STEP_WAKE].setText(getContext().getString(R.string.pocket_launch_awake_in,
                (int) Math.max(1, Math.round(took / 1000.0))));
        caption.setText(getContext().getString(R.string.pocket_launch_caption));
        coverAt = SystemClock.uptimeMillis();
        setStep(STEP_START);
    }

    /** A stage of the stream started: the game itself (the PC opens it) or the stream's own. */
    public void stage(boolean game) {
        if (game) {
            setStep(STEP_START);
            return;
        }
        nativeStages++;
        if (step < STEP_CONNECT) {
            setStep(STEP_CONNECT);
        }
        else {
            progress.to(0.55f + 0.4f * Math.min(1f, nativeStages / (float) NATIVE_STAGES), animate);
        }
    }

    public void setLink(String link) {
        this.link = link;
        if (step == STEP_CONNECT && link != null) {
            subs[STEP_CONNECT].setText(link);
        }
    }

    /** The step lit now (for tests). */
    int step() {
        return step;
    }

    /** The small line under a step (for tests). */
    CharSequence stepLine(int which) {
        return subs[which].getText();
    }

    /** On to this step (never back). */
    public void setStep(int next) {
        if (next < step) {
            return;
        }
        showStep(next, animate);
    }

    private void showStep(int next, boolean motion) {
        step = next;
        Context c = getContext();
        for (int i = 0; i < 3; i++) {
            int state = i < next ? StepDot.DONE : i == next ? StepDot.ACTIVE : StepDot.PENDING;
            dots[i].set(state, motion);
            labels[i].setTextColor(i <= next ? 0xFFFFFFFF : 0xFFC9D1DB);
        }
        for (int i = 0; i < 2; i++) {
            links[i].to(i < next ? 1f : 0f, motion);
        }
        if (next >= STEP_START) {
            subs[STEP_START].setText(c.getString(next == STEP_START ? R.string.pocket_launch_opening
                    : R.string.pocket_launch_open));
        }
        else {
            subs[STEP_START].setText(c.getString(R.string.pocket_launch_next));
        }
        subs[STEP_CONNECT].setText(next == STEP_CONNECT && link != null ? link : c.getString(R.string.pocket_launch_next));
        if (next == STEP_CONNECT) {
            progress.to(0.55f + 0.4f * Math.min(1f, nativeStages / (float) NATIVE_STAGES), motion);
        }
        else if (next == STEP_START) {
            progress.to(0.4f, motion);
        }
        else {
            progress.to(0.04f, false);
        }
    }

    public void setChips(List<String> chips) {
        chipRow.removeAllViews();
        if (chips == null || chips.isEmpty()) {
            chipRow.setVisibility(GONE);
            return;
        }
        for (String s : chips) {
            TextView chip = text(11, 0xFFD5DBE2, PocketFonts.semibold());
            chip.setText(s);
            chip.setPadding(dp(10), dp(4), dp(10), dp(4));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xCC121417);
            bg.setStroke(Math.max(1, dp(1)), 0xFF262B32);
            bg.setCornerRadius(dp(12));
            chip.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginStart(chipRow.getChildCount() > 0 ? dp(6) : 0);
            chipRow.addView(chip, lp);
        }
        chipRow.setVisibility(VISIBLE);
    }

    public void setTip(String text) {
        tip.setText(text);
        tip.setVisibility(text == null || text.isEmpty() ? GONE : VISIBLE);
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private TextView text(float sp, int color, android.graphics.Typeface face) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (face != null) {
            t.setTypeface(face);
        }
        return t;
    }

    public void setStatus(String text) {
        status.setText(text);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        boolean carriesOn = !cover && SystemClock.uptimeMillis() - coverAt < 8000;
        if (animate && carriesOn) {
            // The same screen was already up (the library's cover, the start screen waking the
            // PC): no second arrival
            image.setScaleX(1.07f);
            image.setScaleY(1.07f);
            image.animate().scaleX(1f).scaleY(1f).setDuration(7000).setInterpolator(PocketUi.EASE).start();
        }
        else if (animate) {
            image.setScaleX(1.1f);
            image.setScaleY(1.1f);
            image.animate().scaleX(1f).scaleY(1f).setDuration(9000).setInterpolator(PocketUi.EASE).start();
            // Caption, title, details, the steps and the bar arrive one after another
            PocketMotion.cascade(column, 80, 60, 0, 14, 8);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(wakeTick);
        super.onDetachedFromWindow();
    }

    /** Fades away, uncovering the stream. */
    public void dismiss() {
        removeCallbacks(wakeTick);
        final ViewGroup parent = (ViewGroup) getParent();
        if (parent == null) {
            return;
        }
        if (animate) {
            // The text lifts away first, then the screen opens onto the game
            column.animate().alpha(0f).translationY(-dp(12)).setStartDelay(0).setDuration(160)
                    .setInterpolator(PocketUi.EASE).start();
            animate().alpha(0f).scaleX(1.05f).scaleY(1.05f).setStartDelay(80).setDuration(340)
                    .setInterpolator(PocketUi.EASE).withEndAction(() -> parent.removeView(this)).start();
        }
        else {
            parent.removeView(this);
        }
    }

    /** Gone at once (what is behind it is already covered by the stream). */
    public void dismissNow() {
        removeCallbacks(wakeTick);
        ViewGroup parent = (ViewGroup) getParent();
        if (parent != null) {
            parent.removeView(this);
        }
    }

    /** A step's mark: a ring (to come), a lit ring with a dot (now), filled with a tick (done). */
    static final class StepDot extends View {
        static final int PENDING = 0;
        static final int ACTIVE = 1;
        static final int DONE = 2;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path tick = new Path();
        private final RectF box = new RectF();
        private final int accent;
        private final boolean pulse;
        private int state = -1;

        StepDot(Context context, int accent) {
            super(context);
            this.accent = accent;
            this.pulse = PocketPrefs.animationsEnabled(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(int next, boolean motion) {
            if (next == state) {
                return;
            }
            state = next;
            if (motion && next != PENDING) {
                // Done or now: it pops a little
                setScaleX(0.7f);
                setScaleY(0.7f);
                animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(new OvershootInterpolator(2.4f)).start();
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float r = Math.min(w, h) / 2f;
            float stroke = Math.max(2f, r * 0.13f);
            float cx = w / 2f;
            float cy = h / 2f;
            if (state == DONE) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(accent);
                c.drawCircle(cx, cy, r, paint);
                int luma = (((accent >> 16) & 0xFF) * 299 + ((accent >> 8) & 0xFF) * 587 + (accent & 0xFF) * 114) / 1000;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke * 1.15f);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setColor(luma > 150 ? 0xFF000000 : 0xFFFFFFFF);
                tick.reset();
                tick.moveTo(cx - r * 0.4f, cy + r * 0.02f);
                tick.lineTo(cx - r * 0.1f, cy + r * 0.32f);
                tick.lineTo(cx + r * 0.42f, cy - r * 0.3f);
                c.drawPath(tick, paint);
            }
            else if (state == ACTIVE) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke);
                paint.setColor(accent);
                c.drawCircle(cx, cy, r - stroke / 2f, paint);
                float a = 1f;
                if (pulse) {
                    // Breathes while it's the step being done
                    double t = (SystemClock.uptimeMillis() % 1400) / 1400.0;
                    a = 0.55f + 0.45f * (float) (0.5 + 0.5 * Math.cos(t * 2 * Math.PI));
                    postInvalidateOnAnimation();
                }
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(accent);
                paint.setAlpha(Math.round(255 * a));
                c.drawCircle(cx, cy, r * 0.34f, paint);
                paint.setAlpha(255);
            }
            else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(stroke);
                paint.setColor(0xFF3A414A);
                box.set(cx - r + stroke / 2f, cy - r + stroke / 2f, cx + r - stroke / 2f, cy + r - stroke / 2f);
                c.drawOval(box, paint);
            }
        }
    }

    /** A line that fills (from the start side) to a fraction, gliding there. */
    static final class Line extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final int track;
        private final int fill;
        private float fraction;
        private ValueAnimator anim;

        Line(Context context, int track, int fill) {
            super(context);
            this.track = track;
            this.fill = fill;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void to(float target, boolean motion) {
            final float goal = Math.max(0f, Math.min(1f, target));
            if (anim != null) {
                anim.cancel();
                anim = null;
            }
            if (!motion || !isAttachedToWindow()) {
                fraction = goal;
                invalidate();
                return;
            }
            anim = ValueAnimator.ofFloat(fraction, goal);
            anim.setDuration(420);
            anim.setInterpolator(new DecelerateInterpolator(1.6f));
            anim.addUpdateListener(a -> {
                fraction = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (anim != null) {
                anim.cancel();
            }
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float r = h / 2f;
            paint.setColor(track);
            box.set(0, 0, w, h);
            c.drawRoundRect(box, r, r, paint);
            if (fraction <= 0f) {
                return;
            }
            paint.setColor(fill);
            if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
                box.set(w - w * fraction, 0, w, h);
            }
            else {
                box.set(0, 0, w * fraction, h);
            }
            c.drawRoundRect(box, r, r, paint);
        }
    }
}
