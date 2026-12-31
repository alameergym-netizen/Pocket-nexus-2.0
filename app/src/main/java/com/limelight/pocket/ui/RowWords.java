package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * What a line of the games' list says beside its icon: the name, a few words about it under it,
 * and one thing at its end (the hours played, or that it is on its way). The words follow the
 * focus of the line they are in, as in any menu.
 */
final class RowWords extends LinearLayout {
    static final String TAG = "pocket_row_words";

    private final float d;
    private final Skin skin;
    private final TextView name;
    private final TextView about;
    private final TextView end;
    private String endLook;

    RowWords(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        skin = Skin.of(c);
        setTag(TAG);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setDuplicateParentStateEnabled(true);

        LinearLayout column = new LinearLayout(c);
        column.setOrientation(VERTICAL);
        column.setDuplicateParentStateEnabled(true);
        name = words(c, 14.5f, PocketFonts.semibold(), 0xFFFFFFFF);
        name.setLetterSpacing(-0.01f);
        column.addView(name);
        about = words(c, 11f, PocketFonts.medium(), skin.soft);
        LayoutParams aboutLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aboutLp.topMargin = dp(4);
        column.addView(about, aboutLp);
        addView(column, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        end = words(c, 12f, PocketFonts.medium(), skin.soft);
        end.setGravity(Gravity.CENTER_VERTICAL);
        end.setCompoundDrawablePadding(dp(6));
        LayoutParams endLp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        endLp.setMarginStart(dp(14));
        endLp.setMarginEnd(dp(9));
        addView(end, endLp);
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private TextView words(Context c, float sp, Typeface face, int color) {
        TextView t = new TextView(c);
        t.setDuplicateParentStateEnabled(true);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(face);
        t.setTextColor(skin.words(color));
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        // A name in Arabic starts where the line under it does, not at the row's other end
        t.setTextAlignment(TEXT_ALIGNMENT_VIEW_START);
        return t;
    }

    /** icon: in front of the word at the end; lit: that word in the look's own colour. */
    void say(CharSequence name, Object about, Object end, Object icon, boolean lit) {
        set(this.name, name);
        set(this.about, about);
        set(this.end, end);
        String look = icon + (lit ? "+" : "");
        if (!look.equals(endLook)) {
            endLook = look;
            android.content.res.ColorStateList colour = skin.words(lit ? skin.accent : skin.soft);
            this.end.setTextColor(colour);
            Drawable picture = null;
            if (icon instanceof String) {
                picture = PocketIcons.drawable((String) icon, dp(13), colour);
                picture.setBounds(0, 0, dp(13), dp(13));
            }
            this.end.setCompoundDrawablesRelative(picture, null, null, null);
        }
    }

    private static void set(TextView view, Object words) {
        CharSequence s = words instanceof CharSequence ? (CharSequence) words : "";
        if (!TextUtils.equals(s, view.getText())) {
            view.setText(s);
        }
        view.setVisibility(s.length() == 0 ? GONE : VISIBLE);
    }
}
