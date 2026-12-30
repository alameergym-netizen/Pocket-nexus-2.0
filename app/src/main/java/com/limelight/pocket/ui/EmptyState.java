package com.limelight.pocket.ui;

import android.content.Context;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A list with nothing in it: what that means, in a pane of glass where the list would be, and the
 * one or two things there are to do about it (the first has the focus: A does it).
 */
public final class EmptyState extends LinearLayout {

    private final float d;
    private final Skin skin;
    private final IconTile tile;
    private final TextView title;
    private final TextView body;
    private final FlowLayout buttons;

    public EmptyState(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        skin = Skin.of(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setPadding(dp(24), dp(18), dp(24), dp(18));
        setTag("glass_panel");

        tile = new IconTile(c, skin, "GAMEPAD", true);
        addView(tile, new LayoutParams(dp(40), dp(40)));

        title = text(c, 16f, 0xFFFFFFFF);
        title.setTypeface(PocketFonts.semibold());
        title.setLetterSpacing(-0.01f);
        LayoutParams titleLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.topMargin = dp(11);
        addView(title, titleLp);

        body = text(c, 12f, skin.soft);
        body.setLineSpacing(0, 1.12f);
        LayoutParams bodyLp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = dp(5);
        addView(body, bodyLp);

        buttons = new FlowLayout(c, 8);
        LayoutParams buttonsLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonsLp.topMargin = dp(14);
        addView(buttons, buttonsLp);
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private static TextView text(Context c, float sp, int color) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    /** What it says; its buttons are added after this ({@link #button}). body: null for none. */
    public void say(String icon, String what, String why) {
        tile.setIcon(icon);
        title.setText(what);
        body.setText(why);
        body.setVisibility(why == null || why.isEmpty() ? GONE : VISIBLE);
        buttons.removeAllViews();
    }

    public void button(String label, Runnable does) {
        TextView b = text(getContext(), 12.5f, 0xFFFFFFFF);
        b.setText(label);
        b.setTypeface(PocketFonts.semibold());
        b.setSingleLine(true);
        b.setMinHeight(dp(32));
        b.setPadding(dp(16), dp(6), dp(16), dp(6));
        b.setFocusable(true);
        b.setClickable(true);
        b.setBackground(skin.buttonFace(getContext(), 100));
        b.setTextColor(skin.buttonText());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b.setDefaultFocusHighlightEnabled(false);
        }
        b.setOnClickListener(v -> does.run());
        buttons.addView(b);
    }

    /** Puts the focus on the first thing to do. */
    public boolean focus() {
        return buttons.getChildCount() > 0 && buttons.getChildAt(0).requestFocus();
    }
}
