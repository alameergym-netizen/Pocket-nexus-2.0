package com.limelight.pocket.ui;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ConsoleActivity;

/**
 * The game you are on, beside a grid or a list of them: its picture melting into a pane of glass,
 * its logo (or name) over it, where it comes from, how long and when it was played, and Play.
 *
 * It is made of the hero's own parts (the logo, the name, the line under them and Play), so a
 * screen fills it in exactly as it fills the hero over a shelf; only the picture and the numbers
 * are the pane's.
 */
public final class GamePane extends FrameLayout {

    /** The screen has to be this wide for games and a pane side by side (dp). */
    private static final float ROOM_DP = 560f;
    /** Between the pane and the screen's edge, and between it and the games (dp). */
    static final float END_DP = 18f;
    static final float GAP_DP = 8f;

    private static final float PICTURE = 9f / 16f;
    /** What the pane needs under its picture (dp), and how far the name reaches up into it. */
    private static final float BELOW_DP = 166f;
    private static final float NAME_DP = 58f;
    private static final float OVER_DP = 44f;

    private final float d;
    private final Skin skin;
    private final Picture picture;
    private final LinearLayout words;
    private final View name;
    private final LinearLayout facts;
    private final TextView played;
    private final TextView last;
    private final LevelBar level;
    private final float widthDp;
    /** The game's cover, for as long as it has no picture of its own. */
    private Bitmap cover;
    private String game;
    private boolean own;
    private final Runnable standIn = this::showCover;
    /** How long its own picture may take before the cover stands in (ms). */
    private static final long PATIENCE_MS = 240;

    /** This screen's pane, or null when its games are on a shelf (or there is no room for one). */
    public static GamePane of(Activity a) {
        View v = a.findViewById(R.id.pocketGamePane);
        return v instanceof GamePane ? (GamePane) v : null;
    }

    /** Puts the pane at the end of the games' space; null when the screen can't take one. */
    static GamePane install(Activity a) {
        GamePane there = of(a);
        if (there != null) {
            return there;
        }
        View holder = a.findViewById(R.id.appFragmentContainer);
        View name = a.findViewById(R.id.pocketHeroName);
        TextView title = a.findViewById(R.id.pocketHeroTitle);
        TextView line = a.findViewById(R.id.pocketHeroSubtitle);
        TextView play = a.findViewById(R.id.pocketHeroPlay);
        float d = a.getResources().getDisplayMetrics().density;
        float wide = a.getResources().getDisplayMetrics().widthPixels / d;
        if (!(holder instanceof FrameLayout) || name == null || title == null || line == null || play == null
                || wide < ROOM_DP) {
            return null;
        }
        GamePane pane = new GamePane(a, name, title, line, play, Math.max(196f, Math.min(250f, wide * 0.305f)));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(pane.widthDp * d),
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
        lp.setMarginEnd(Math.round(END_DP * d));
        lp.topMargin = Math.round(8 * d);
        lp.bottomMargin = Math.round(6 * d);
        ((FrameLayout) holder).addView(pane, lp);
        if (a instanceof ConsoleActivity) {
            ((ConsoleActivity) a).wearGlass(pane);
        }
        return pane;
    }

    private GamePane(Context c, View name, TextView title, TextView line, TextView play, float widthDp) {
        super(c);
        this.name = name;
        this.widthDp = widthDp;
        d = c.getResources().getDisplayMetrics().density;
        skin = Skin.of(c);
        setId(R.id.pocketGamePane);
        setTag("glass_panel");

        picture = new Picture(c, skin);
        addView(picture, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(120)));

        words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(14), 0, dp(14), dp(14));
        words.setClipChildren(false);
        words.setClipToPadding(false);
        addView(words, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // The hero's name and logo, a size down
        take(name);
        View logo = name.findViewById(R.id.pocketHeroLogo);
        if (logo != null) {
            ViewGroup.LayoutParams lp = logo.getLayoutParams();
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
            logo.setLayoutParams(lp);
            if (logo instanceof LogoView) {
                ((LogoView) logo).setGrow(1f);
            }
        }
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f);
        title.setLetterSpacing(-0.018f);
        title.setTypeface(PocketFonts.bold());
        title.setMaxLines(2);
        title.setMaxWidth(dp(widthDp - 28));
        words.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(NAME_DP)));

        take(line);
        line.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        line.setMaxLines(2);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lineLp.topMargin = dp(6);
        words.addView(line, lineLp);

        facts = new LinearLayout(c);
        facts.setOrientation(LinearLayout.HORIZONTAL);
        played = fact(c, "TIMER", R.string.pocket_pane_played, 0);
        last = fact(c, "PLAY", R.string.pocket_pane_last, 7);
        LinearLayout.LayoutParams factsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        factsLp.topMargin = dp(10);
        words.addView(facts, factsLp);

        words.addView(new Space(c), new LinearLayout.LayoutParams(1, 0, 1f));

        facts.setVisibility(INVISIBLE);
        level = new LevelBar(c, skin);
        level.setVisibility(GONE);
        LinearLayout.LayoutParams levelLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(5));
        levelLp.bottomMargin = dp(9);
        words.addView(level, levelLp);

        take(play);
        PocketUi.stylePlayPill(play);
        play.setMinHeight(0);
        play.setMinWidth(0);
        play.setPadding(dp(10), 0, dp(14), 0);
        words.addView(play, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
    }

    float widthDp() {
        return widthDp;
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private static void take(View v) {
        if (v.getParent() instanceof ViewGroup) {
            ((ViewGroup) v.getParent()).removeView(v);
        }
    }

    /** A number in a sunk box: what it is small under it. */
    private TextView fact(Context c, String icon, int label, float before) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(10), dp(7), dp(8), dp(7));
        box.setBackground(skin.wellFace(c, 10));
        TextView value = new TextView(c);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        value.setTypeface(PocketFonts.semibold());
        value.setTextColor(0xFFFFFFFF);
        value.setIncludeFontPadding(false);
        value.setSingleLine(true);
        value.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(value);
        TextView what = new TextView(c);
        what.setText(label);
        what.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        what.setTypeface(PocketFonts.medium());
        what.setTextColor(skin.soft);
        what.setIncludeFontPadding(false);
        what.setSingleLine(true);
        what.setEllipsize(TextUtils.TruncateAt.END);
        what.setCompoundDrawablePadding(dp(4));
        what.setCompoundDrawablesRelativeWithIntrinsicBounds(
                PocketIcons.drawable(icon, dp(10), skin.accent), null, null, null);
        LinearLayout.LayoutParams whatLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        whatLp.topMargin = dp(4);
        box.addView(what, whatLp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(dp(before));
        facts.addView(box, lp);
        return value;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // The picture is as tall as the rest leaves it: every word stays whole on a small screen
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        int tall = Math.round(Math.min(w * PICTURE, Math.max(66 * d, h - BELOW_DP * d)));
        picture.getLayoutParams().height = tall;
        ((LinearLayout.LayoutParams) name.getLayoutParams()).topMargin = tall - dp(OVER_DP);
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    /**
     * Another game is told about from now on: its cover (null: none yet) stands in if its own
     * picture doesn't come at once.
     */
    public void expect(Bitmap cover, String game) {
        this.cover = cover;
        this.game = game;
        own = false;
        removeCallbacks(standIn);
        postDelayed(standIn, PATIENCE_MS);
    }

    /** The game's cover came only now. */
    public void cover(Bitmap cover) {
        this.cover = cover;
        if (!own) {
            removeCallbacks(standIn);
            postDelayed(standIn, PATIENCE_MS);
        }
    }

    /** Its own picture (null: it has none, its cover stands in). It dissolves into the last one. */
    public void picture(Bitmap art) {
        removeCallbacks(standIn);
        own = art != null && !art.isRecycled();
        if (own) {
            picture.show(art);
        }
        else {
            showCover();
        }
    }

    private void showCover() {
        int w = picture.getWidth();
        int h = picture.getHeight();
        if (game != null && PlaceholderArt.isMade(cover) && w > 0 && h > 0) {
            // One made up from its name: made for this place, its sign clear of the name below
            float free = Math.max(0.22f, Math.min(0.42f, (h - 40 * d) / 2f / h));
            picture.show(PlaceholderArt.scene(game, w, h, free));
            return;
        }
        // (no cover either: a wash of the look's two colours)
        picture.show(cover);
    }

    /** How long and when it was played (null: not known). */
    public void facts(String howLong, String when) {
        // (never played: nothing to tell)
        boolean known = howLong != null && !howLong.isEmpty() || when != null && !when.isEmpty();
        facts.setVisibility(known ? VISIBLE : INVISIBLE);
        set(played, howLong);
        set(last, when);
    }

    private static void set(TextView v, String s) {
        String shown = s == null || s.isEmpty() ? "\u2014" : s;
        if (!shown.contentEquals(v.getText())) {
            v.setText(shown);
            v.setAlpha("\u2014".equals(shown) ? 0.5f : 1f);
            PocketMotion.bump(v);
        }
    }

    /** How far its install is (below 0: nothing is being installed). */
    public void progress(int percent) {
        level.setVisibility(percent >= 0 ? VISIBLE : GONE);
        if (percent >= 0) {
            level.set(percent);
        }
    }

    /** No game to tell about. */
    public void clear() {
        removeCallbacks(standIn);
        cover = null;
        game = null;
        own = false;
        facts.setVisibility(INVISIBLE);
        level.setVisibility(GONE);
        picture.show(null);
    }

    /** The picture: it fills its box, melts into the glass below, and one dissolves into the next. */
    private static final class Picture extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Paint melt = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint wash = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Rect from = new Rect();
        private final RectF box = new RectF();
        private final Skin skin;
        private Bitmap now;
        private Bitmap before;
        private float mix = 1f;
        private ValueAnimator turn;

        Picture(Context c, Skin skin) {
            super(c);
            this.skin = skin;
            // A layer of its own: the melting takes away from the picture, not from the glass
            setLayerType(LAYER_TYPE_HARDWARE, null);
            melt.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void show(Bitmap b) {
            if (b != null && b.isRecycled()) {
                b = null;
            }
            if (b == now) {
                return;
            }
            before = now;
            now = b;
            if (turn != null) {
                turn.cancel();
            }
            if (!isShown() || !PocketMotion.on(this)) {
                before = null;
                mix = 1f;
                invalidate();
                return;
            }
            mix = 0f;
            turn = ValueAnimator.ofFloat(0f, 1f);
            turn.setDuration(340);
            turn.setInterpolator(PocketMotion.DECELERATE);
            turn.addUpdateListener(a -> {
                mix = (Float) a.getAnimatedValue();
                if (mix >= 1f) {
                    before = null;
                }
                invalidate();
            });
            turn.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (turn != null) {
                turn.cancel();
                mix = 1f;
                before = null;
            }
            super.onDetachedFromWindow();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            box.set(0, 0, w, h);
            if (h > 0) {
                melt.setShader(new LinearGradient(0, 0, 0, h, new int[]{
                        0xFF000000, 0xFF000000, 0xD9000000, 0x8C000000, 0x38000000, 0x00000000},
                        new float[]{0f, 0.36f, 0.56f, 0.74f, 0.9f, 1f}, Shader.TileMode.CLAMP));
                wash.setShader(new LinearGradient(0, 0, w, h, Skin.withAlpha(skin.accent, 0x5C),
                        Skin.withAlpha(skin.accent2, 0x2E), Shader.TileMode.CLAMP));
            }
        }

        private void draw(Canvas c, Bitmap b, float alpha) {
            if (alpha <= 0f) {
                return;
            }
            int a = Math.round(255 * Math.min(1f, alpha));
            if (b == null || b.isRecycled() || b.getWidth() <= 0 || b.getHeight() <= 0) {
                wash.setAlpha(a);
                c.drawRect(box, wash);
                return;
            }
            // It covers the box: a wide picture loses its sides, a tall one (a cover) mostly its foot
            float want = box.width() / box.height();
            int bw = b.getWidth();
            int bh = b.getHeight();
            if (bw > bh * want) {
                int w = Math.max(1, Math.round(bh * want));
                int x = Math.round((bw - w) * 0.5f);
                from.set(x, 0, x + w, bh);
            }
            else {
                int h = Math.max(1, Math.round(bw / want));
                int y = Math.round((bh - h) * 0.24f);
                from.set(0, y, bw, y + h);
            }
            paint.setAlpha(a);
            c.drawBitmap(b, from, box, paint);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (box.isEmpty()) {
                return;
            }
            if (mix < 1f) {
                draw(c, before, before == null ? 1f - mix : 1f);
            }
            draw(c, now, mix);
            c.drawRect(box, melt);
        }
    }
}
