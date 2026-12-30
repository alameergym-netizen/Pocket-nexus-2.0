package com.limelight.pocket.ui;

import android.app.Activity;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ConsoleActivity;

/**
 * A button beside a screen's name at its top (a PC's own games, from its apps): an icon, its name
 * and the controller button that opens it.
 */
public final class SectionBar {
    /** (what LiveGlass dresses as a button of the bar's glass, and again when the look changes) */
    static final String TAG = "glass_button";

    private SectionBar() {}

    /** Puts it after the screen's "< Title". button: what opens it (null: only a tap does). */
    public static void attachAction(final Activity activity, String icon, int label, String button,
                                    final Runnable onClick) {
        View title = activity.findViewById(R.id.appListText);
        if (title == null || !(title.getParent() instanceof View)
                || !(((View) title.getParent()).getParent() instanceof ViewGroup)) {
            return;
        }
        View pill = (View) title.getParent();
        ViewGroup row = (ViewGroup) pill.getParent();
        if (row.findViewWithTag(TAG) != null) {
            return;
        }
        float d = activity.getResources().getDisplayMetrics().density;
        Skin skin = Skin.of(activity);
        LinearLayout action = new LinearLayout(activity);
        action.setTag(TAG);
        action.setOrientation(LinearLayout.HORIZONTAL);
        action.setGravity(Gravity.CENTER_VERTICAL);
        action.setPaddingRelative(Math.round(11 * d), 0, Math.round(9 * d), 0);
        ImageView picture = new ImageView(activity);
        picture.setImageDrawable(PocketIcons.drawable(icon, Math.round(16 * d), skin.accent));
        action.addView(picture, new LinearLayout.LayoutParams(Math.round(16 * d), Math.round(16 * d)));
        TextView name = new TextView(activity);
        name.setText(label);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        name.setTypeface(PocketFonts.semibold());
        name.setTextColor(0xFFFFFFFF);
        name.setIncludeFontPadding(false);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLp.setMarginStart(Math.round(7 * d));
        nameLp.setMarginEnd(Math.round(8 * d));
        action.addView(name, nameLp);
        if (button != null) {
            action.addView(ConsoleActivity.keyCap(activity, skin, button));
        }
        // Tapped, or opened with its button: never a stop for the d-pad
        action.setFocusable(false);
        action.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                Math.round(28 * d));
        lp.gravity = Gravity.CENTER_VERTICAL;
        lp.setMarginStart(Math.round(10 * d));
        row.addView(action, row.indexOfChild(pill) + 1, lp);
        if (activity instanceof ConsoleActivity) {
            ((ConsoleActivity) activity).wearGlass(action);
        }
        else {
            LiveGlass.attachTagged(action, null);
        }
    }
}
