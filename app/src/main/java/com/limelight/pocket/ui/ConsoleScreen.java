package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;

/**
 * What the screens built in code stand on (your play, the button test, recording a macro, the
 * radial menu's editor, a game's art): the theme's lights, the content over them, panels of the
 * shared glass and the button hints in a glass pill. ConsoleActivity turns the tagged pieces into
 * live glass when the screen is set.
 */
public final class ConsoleScreen {
    public final Skin skin;
    public final FrameLayout root;
    /** Behind the glass: the lights, and any picture a screen puts over them. */
    public final FrameLayout behind;
    /** The content (it arrives piece by piece when the screen opens). */
    public final ViewGroup main;
    private final Context context;
    private final float d;

    private ConsoleScreen(Context context, ViewGroup main) {
        this.context = context;
        this.main = main;
        d = context.getResources().getDisplayMetrics().density;
        skin = Skin.of(context);
        root = new FrameLayout(context);
        root.setId(R.id.pocketRoot);
        root.setBackgroundColor(skin.bg);
        behind = new FrameLayout(context);
        behind.setId(R.id.pocketBackdrop);
        AuroraView lights = new AuroraView(context);
        lights.setId(R.id.pocketAurora);
        behind.addView(lights, fill());
        root.addView(behind, fill());
        main.setId(R.id.pocketMain);
        root.addView(main, fill());
    }

    /** The content one under the other, this far from the screen's edges (dp). */
    public static ConsoleScreen column(Context c, float side, float top, float bottom) {
        LinearLayout column = new LinearLayout(c);
        column.setOrientation(LinearLayout.VERTICAL);
        float d = c.getResources().getDisplayMetrics().density;
        column.setPadding(Math.round(side * d), Math.round(top * d), Math.round(side * d), Math.round(bottom * d));
        return new ConsoleScreen(c, column);
    }

    /** The content wherever each piece is put. */
    public static ConsoleScreen stage(Context c) {
        return new ConsoleScreen(c, new FrameLayout(c));
    }

    public static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    public TextView text(float sp, int color, Typeface face) {
        TextView t = new TextView(context);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (face != null) {
            t.setTypeface(face);
        }
        return t;
    }

    /** The screen's name, and a line under it on what it is for. */
    public LinearLayout header(String title, String help) {
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(21, 0xFFFFFFFF, PocketFonts.bold());
        t.setLetterSpacing(-0.015f);
        t.setText(title);
        words.addView(t);
        if (help != null) {
            TextView h = text(12, skin.soft, null);
            h.setText(help);
            h.setPadding(0, dp(1), 0, 0);
            words.addView(h);
        }
        words.setPadding(dp(2), 0, 0, dp(12));
        return words;
    }

    /** What a panel or a number is, small above it. */
    public TextView caption(String s) {
        TextView t = text(10.5f, skin.soft, PocketFonts.semibold());
        t.setText(s);
        return t;
    }

    /** A panel of the shared glass, its content one under the other. */
    public LinearLayout panel(float side, float ends) {
        LinearLayout p = new LinearLayout(context);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(dp(side), dp(ends), dp(side), dp(ends));
        p.setTag("glass_panel");
        return p;
    }

    /** The button hints in their pill, not on the screen yet. */
    public static LinearLayout hintBar(Context c) {
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout bar = new LinearLayout(c);
        bar.setId(R.id.pocketHintBar);
        bar.setTag("glass");
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, Math.round(6 * d), Math.round(13 * d), Math.round(6 * d));
        return bar;
    }

    /** The button hints at the end of a column. */
    public LinearLayout addHints() {
        LinearLayout bar = hintBar(context);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.END;
        lp.topMargin = dp(9);
        main.addView(bar, lp);
        return bar;
    }
}
