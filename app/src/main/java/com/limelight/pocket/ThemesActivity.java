package com.limelight.pocket;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ui.AuroraView;
import com.limelight.pocket.ui.ConsoleScreen;
import com.limelight.pocket.ui.FlowLayout;
import com.limelight.pocket.ui.LookPreview;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketMotion;
import com.limelight.pocket.ui.PocketTheme;
import com.limelight.pocket.ui.PocketUi;
import com.limelight.pocket.ui.Skin;
import com.limelight.pocket.ui.Spring;

import java.util.Arrays;

/**
 * The themes, the way a console shows them: the one you are on fills the screen (its lights flow
 * in behind, with a picture of its menus beside its name) while the others wait in a strip below.
 * Nothing changes until A; B goes back with whatever was on.
 */
public class ThemesActivity extends ConsoleActivity {
    private static final PocketTheme.Preset[] THEMES = PocketTheme.THEMES;
    /** How far L1 and R1 go. */
    private static final int JUMP = 5;

    private AuroraView aurora;
    private TextView state;
    private TextView name;
    private FlowLayout tags;
    private LinearLayout palette;
    private LookPreview stage;
    private TextView use;
    private HorizontalScrollView scroller;
    private LinearLayout strip;
    private int shown = -1;
    private int worn;

    @Override
    protected boolean allowsAutoResume() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        worn = PocketTheme.themeIndex(this);

        FrameLayout root = new FrameLayout(this);
        aurora = new AuroraView(this);
        aurora.setId(R.id.pocketAurora);
        root.addView(aurora, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout column = new LinearLayout(this);
        column.setId(R.id.pocketMain);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(0, dp(14), 0, dp(8));
        column.setClipChildren(false);
        root.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(30), 0, dp(26), 0);
        TextView title = words(20, 0xFFFFFFFF, PocketFonts.bold());
        title.setText(R.string.pocket_themes_title);
        title.setLetterSpacing(-0.015f);
        header.addView(title);
        TextView count = words(12, 0xA3FFFFFF, PocketFonts.medium());
        count.setText(getResources().getQuantityString(R.plurals.pocket_themes_count, THEMES.length, THEMES.length));
        count.setPaddingRelative(dp(10), dp(3), 0, 0);
        header.addView(count);
        column.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28)));

        // The one you are on: its name and what it is made of, and a picture of it
        LinearLayout middle = new LinearLayout(this);
        middle.setOrientation(LinearLayout.HORIZONTAL);
        middle.setGravity(Gravity.CENTER_VERTICAL);
        middle.setPadding(dp(30), 0, dp(30), 0);
        middle.setClipChildren(false);
        column.addView(middle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout about = new LinearLayout(this);
        about.setOrientation(LinearLayout.VERTICAL);
        middle.addView(about, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        state = words(10, 0xFFFFFFFF, PocketFonts.bold());
        state.setAllCaps(true);
        state.setLetterSpacing(0.12f);
        about.addView(state);
        name = words(31, 0xFFFFFFFF, PocketFonts.display());
        name.setLetterSpacing(-0.02f);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        about.addView(name, below(3));
        palette = new LinearLayout(this);
        palette.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 5; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(i < 2 ? 34 : 20), dp(20));
            lp.setMarginEnd(dp(6));
            palette.addView(new View(this), lp);
        }
        about.addView(palette, below(11));
        tags = new FlowLayout(this, 6);
        about.addView(tags, below(12));
        use = words(13, 0xFFFFFFFF, PocketFonts.semibold());
        use.setGravity(Gravity.CENTER);
        use.setPadding(dp(20), 0, dp(20), 0);
        use.setOnClickListener(v -> wear(shown));
        use.setFocusable(false);
        LinearLayout.LayoutParams useLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        useLp.topMargin = dp(16);
        about.addView(use, useLp);

        stage = new LookPreview(this);
        stage.setElevation(dp(14));
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int stageH = Math.max(dp(120), Math.min(dp(236), m.heightPixels - dp(14 + 28 + 112 + 30 + 34)));
        int stageW = Math.min(Math.round(stageH * 1.68f), Math.round(m.widthPixels * 0.52f));
        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(stageW, Math.round(stageW / 1.68f));
        stageLp.setMarginStart(dp(22));
        middle.addView(stage, stageLp);

        // Every one of them
        scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroller.setClipToPadding(false);
        scroller.setClipChildren(false);
        scroller.setFocusable(false);
        strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(dp(24), dp(8), dp(24), dp(2));
        strip.setClipChildren(false);
        strip.setClipToPadding(false);
        for (int i = 0; i < THEMES.length; i++) {
            strip.addView(card(i), new LinearLayout.LayoutParams(dp(130), dp(102)));
        }
        scroller.addView(strip, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        column.addView(scroller, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(112)));

        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setPadding(dp(18), 0, dp(18), 0);
        foot.addView(new Space(this), new LinearLayout.LayoutParams(0, 1, 1f));
        foot.addView(ConsoleScreen.hintBar(this));
        column.addView(foot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));
        setContentView(root);

        final int first = Math.max(0, worn);
        show(first, false);
        PocketUi.quietFor(400);
        View card = strip.getChildAt(first);
        card.requestFocus();
        scroller.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                scroller.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                scroller.scrollTo(centred(first), 0);
            }
        });
    }

    // ---- The strip --------------------------------------------------------------------------

    /** A theme in the strip: its own picture, ring and name, and a tick on the one that is worn. */
    private View card(final int index) {
        final PocketTheme.Preset t = THEMES[index];
        final Skin look = PocketTheme.lookOf(this, t);
        final FrameLayout card = new FrameLayout(this);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        LookPreview picture = new LookPreview(this);
        picture.setLook(look, t.backdrop);
        FrameLayout.LayoutParams pictureLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(70));
        pictureLp.setMargins(dp(6), dp(5), dp(6), 0);
        card.addView(picture, pictureLp);
        final View ring = new View(this);
        ring.setBackground(look.ring(this, 17));
        ring.setAlpha(0f);
        FrameLayout.LayoutParams ringLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(76));
        ringLp.setMargins(dp(3), dp(2), dp(3), 0);
        card.addView(ring, ringLp);
        final TextView label = words(10.5f, 0xB8FFFFFF, PocketFonts.medium());
        label.setText(t.name);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams labelLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = dp(81);
        labelLp.leftMargin = dp(4);
        labelLp.rightMargin = dp(4);
        card.addView(label, labelLp);
        TextView tick = words(10, look.onPrimary, PocketFonts.bold());
        tick.setText("\u2713");
        tick.setGravity(Gravity.CENTER);
        tick.setIncludeFontPadding(false);
        GradientDrawable round = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{look.primaryA, look.primaryB});
        round.setShape(GradientDrawable.OVAL);
        tick.setBackground(round);
        tick.setTag("tick");
        tick.setVisibility(index == worn ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams tickLp = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP | Gravity.END);
        tickLp.topMargin = dp(10);
        tickLp.setMarginEnd(dp(11));
        card.addView(tick, tickLp);

        card.setFocusable(true);
        card.setClickable(true);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            card.setDefaultFocusHighlightEnabled(false);
        }
        card.setContentDescription(getString(t.name));
        card.setOnFocusChangeListener((v, on) -> {
            boolean move = PocketPrefs.animationsEnabled(this);
            float scale = on ? 1.07f : 1f;
            label.setTextColor(on ? 0xFFFFFFFF : 0xB8FFFFFF);
            if (move) {
                v.animate().scaleX(scale).scaleY(scale).setStartDelay(0).setDuration(on ? 380 : 220)
                        .setInterpolator(on ? Spring.SOFT : PocketMotion.DECELERATE).start();
                ring.animate().alpha(on ? 1f : 0f).setDuration(160).start();
            }
            else {
                v.setScaleX(scale);
                v.setScaleY(scale);
                ring.setAlpha(on ? 1f : 0f);
            }
            if (on) {
                PocketUi.tick(this);
                show(index, true);
                scroller.smoothScrollTo(centred(index), 0);
            }
        });
        // A on the one you are on wears it; a touch on another looks at it first
        card.setOnClickListener(v -> {
            if (!v.isFocused() && index != shown) {
                PocketUi.tick(this);
                show(index, true);
                scroller.smoothScrollTo(centred(index), 0);
                return;
            }
            wear(index);
        });
        return card;
    }

    private int centred(int index) {
        View card = strip.getChildAt(index);
        return Math.max(0, card.getLeft() - (scroller.getWidth() - card.getWidth()) / 2);
    }

    // ---- The one you are on ------------------------------------------------------------------

    private void show(int index, boolean animate) {
        if (index == shown) {
            return;
        }
        int from = shown;
        shown = index;
        PocketTheme.Preset t = THEMES[index];
        Skin look = PocketTheme.lookOf(this, t);
        aurora.preview(t.backdrop, look);
        stage.setLook(look, t.backdrop);
        if (animate) {
            PocketMotion.swapText(name, getString(t.name), index > from ? 1 : -1);
            if (PocketPrefs.animationsEnabled(this)) {
                stage.setAlpha(0.35f);
                stage.setTranslationX(dp(index > from ? 16 : -16));
                stage.animate().alpha(1f).translationX(0f).setStartDelay(0).setDuration(320)
                        .setInterpolator(PocketMotion.DECELERATE).start();
            }
        }
        else {
            name.setText(t.name);
        }

        int[] colors = {look.accent, look.accent2, look.panelHi, look.tile, look.bg};
        for (int i = 0; i < palette.getChildCount(); i++) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(colors[i]);
            g.setCornerRadius(look.corner(7) * getResources().getDisplayMetrics().density);
            g.setStroke(Math.max(1, dp(1)), 0x33FFFFFF);
            palette.getChildAt(i).setBackground(g);
        }
        tags.removeAllViews();
        int surface = Math.max(0, Arrays.asList(Skin.SURFACES).indexOf(look.surface));
        int select = Math.max(0, Arrays.asList(Skin.SELECTS).indexOf(look.select));
        tag(look, getString(R.string.pocket_look_made_of, getString(PocketTheme.SURFACE_NAMES[surface])));
        tag(look, getString(R.string.pocket_look_lit_by, getString(PocketTheme.SELECT_NAMES[select])));
        tag(look, getString(PocketTheme.backdropName(t.backdrop)));
        use.setTextColor(look.onPrimary);
        use.setBackground(look.primaryFace(this, 13));
        refreshState();
    }

    private void tag(Skin look, String text) {
        TextView t = words(11, 0xF2FFFFFF, PocketFonts.medium());
        t.setText(text);
        t.setBackground(look.tileFace(this, 9));
        t.setPadding(dp(10), dp(5), dp(10), dp(5));
        tags.addView(t);
    }

    private void refreshState() {
        boolean on = shown == worn;
        state.setText(on ? R.string.pocket_themes_on : R.string.pocket_themes_look);
        state.setTextColor(on ? THEMES[shown].accent : 0xA3FFFFFF);
        use.setText(on ? R.string.pocket_themes_done : R.string.pocket_themes_use);
        setHints(hintA(this, on ? R.string.pocket_themes_done : R.string.pocket_themes_use),
                hintB(this, R.string.pocket_hint_back), hintX(this, R.string.pocket_themes_surprise),
                hintShoulders(this, R.string.pocket_themes_skip));
    }

    private void wear(int index) {
        if (index < 0) {
            return;
        }
        if (index == worn) {
            PocketSounds.play(this, PocketSounds.BACK);
            finish();
            return;
        }
        PocketTheme.applyTheme(this, index);
        worn = index;
        // This screen shows each theme as it is already: nothing here has to be built again
        lookWorn();
        PocketSounds.reload(this);
        strip.postDelayed(() -> PocketSounds.preview(this, PocketSounds.CATEGORY_MENU), 260);
        PocketUi.haptic(this, PocketUi.HAPTIC_HEAVY);
        for (int i = 0; i < strip.getChildCount(); i++) {
            View tick = strip.getChildAt(i).findViewWithTag("tick");
            if (tick == null) {
                continue;
            }
            tick.setVisibility(i == worn ? View.VISIBLE : View.GONE);
            if (i == worn) {
                PocketMotion.pop(tick, 0.4f);
            }
        }
        PocketMotion.pop(stage, 0.96f);
        refreshState();
    }

    @Override
    protected boolean onShoulder(int direction) {
        focusCard(Math.max(0, Math.min(THEMES.length - 1, shown + direction * JUMP)));
        return true;
    }

    /** X: one you may not have looked at. */
    @Override
    protected boolean onButtonX() {
        int next = shown;
        while (next == shown) {
            next = (int) (Math.random() * THEMES.length);
        }
        PocketSounds.play(this, PocketSounds.OPEN);
        focusCard(next);
        return true;
    }

    private void focusCard(int index) {
        View card = strip.getChildAt(index);
        if (card != null && !card.requestFocus()) {
            show(index, true);
            scroller.smoothScrollTo(centred(index), 0);
        }
    }

    @Override
    protected void onMenuButton() {
        finish();
    }

    private LinearLayout.LayoutParams below(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(dp);
        return lp;
    }

    private TextView words(float sp, int color, android.graphics.Typeface face) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(face);
        return t;
    }
}
