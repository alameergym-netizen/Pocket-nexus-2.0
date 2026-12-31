package com.limelight.pocket.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.limelight.pocket.ConsoleActivity;

import java.util.WeakHashMap;

/**
 * Every dialog in the look the menus share: the screen behind it goes out of focus, its panel is
 * the same glass, its buttons light up like the menus' rows. Android's own dialogs keep their
 * structure, so nothing about how they work changes.
 */
public final class GlassDialog {
    private static final int MARGIN_DP = 20;

    private GlassDialog() {}

    /** How many dialogs are over each screen now (it comes back into focus with the last one). */
    private static final WeakHashMap<View, Integer> OVER = new WeakHashMap<>();

    /** Dresses a dialog that is showing. Whatever goes wrong, it stays the dialog it was. */
    public static <T extends Dialog> T dress(T dialog) {
        try {
            dressNow(dialog);
        } catch (RuntimeException ignored) {
        }
        return dialog;
    }

    private static void dressNow(Dialog dialog) {
        Window w = dialog.getWindow();
        if (w == null || !dialog.isShowing()) {
            return;
        }
        Context c = dialog.getContext();
        Skin skin = Skin.of(c);
        float d = c.getResources().getDisplayMetrics().density;
        boolean blurred = blurBehind(dialog);
        Skin.Face face = skin.panelFace(c, 22, blurred, true);
        w.setBackgroundDrawable(new InsetDrawable(face, Math.round(MARGIN_DP * d)));
        PocketFonts.dress(w.getDecorView());

        TextView title = titleOf(dialog, c);
        if (title != null) {
            title.setTextColor(0xFFFFFFFF);
            title.setTypeface(PocketFonts.display());
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
        }
        TextView message = dialog.findViewById(android.R.id.message);
        if (message != null) {
            message.setTextColor(0xD9FFFFFF);
            message.setLineSpacing(0, 1.12f);
        }
        if (dialog instanceof android.app.AlertDialog) {
            android.app.AlertDialog a = (android.app.AlertDialog) dialog;
            row(a.getButton(Dialog.BUTTON_POSITIVE), d);
            button(a.getButton(Dialog.BUTTON_POSITIVE), skin, d);
            button(a.getButton(Dialog.BUTTON_NEGATIVE), skin, d);
            button(a.getButton(Dialog.BUTTON_NEUTRAL), skin, d);
            list(a.getListView(), skin, d);
        }
        else if (dialog instanceof androidx.appcompat.app.AlertDialog) {
            androidx.appcompat.app.AlertDialog a = (androidx.appcompat.app.AlertDialog) dialog;
            row(a.getButton(Dialog.BUTTON_POSITIVE), d);
            button(a.getButton(Dialog.BUTTON_POSITIVE), skin, d);
            button(a.getButton(Dialog.BUTTON_NEGATIVE), skin, d);
            button(a.getButton(Dialog.BUTTON_NEUTRAL), skin, d);
            list(a.getListView(), skin, d);
        }
        fields(w.getDecorView(), skin, d);
        PocketMotion.sheen(w.getDecorView(), face, 120);
    }

    private static TextView titleOf(Dialog dialog, Context c) {
        int id = c.getResources().getIdentifier("alertTitle", "id", "android");
        View v = id != 0 ? dialog.findViewById(id) : null;
        if (!(v instanceof TextView)) {
            id = c.getResources().getIdentifier("alertTitle", "id", c.getPackageName());
            v = id != 0 ? dialog.findViewById(id) : null;
        }
        return v instanceof TextView ? (TextView) v : null;
    }

    private static void button(Button b, Skin skin, float d) {
        if (b == null || b.getVisibility() != View.VISIBLE) {
            return;
        }
        b.setAllCaps(false);
        b.setTypeface(PocketFonts.semibold());
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        b.setLetterSpacing(0f);
        b.setBackground(skin.buttonFace(b.getContext(), 13));
        // (A Material button would paint its own tint over it)
        androidx.core.view.ViewCompat.setBackgroundTintList(b, null);
        b.setTextColor(skin.buttonText());
        b.setMinHeight(Math.round(38 * d));
        b.setMinimumHeight(Math.round(38 * d));
        b.setMinWidth(Math.round(88 * d));
        b.setMinimumWidth(Math.round(88 * d));
        b.setPadding(Math.round(16 * d), 0, Math.round(16 * d), 0);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b.setDefaultFocusHighlightEnabled(false);
        }
    }

    /**
     * The row the buttons are in: a gap between them (beside each other or, when they are long, one
     * under the other) and room around them. Margins of their own would push them out of it: the
     * row lines their words up, and counts what is under them twice.
     */
    private static void row(Button b, float d) {
        if (b == null || !(b.getParent() instanceof LinearLayout)) {
            return;
        }
        LinearLayout row = (LinearLayout) b.getParent();
        GradientDrawable gap = new GradientDrawable();
        gap.setColor(0x00000000);
        gap.setSize(Math.round(8 * d), Math.round(8 * d));
        row.setDividerDrawable(gap);
        row.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        row.setPadding(row.getPaddingLeft(), Math.round(6 * d), row.getPaddingRight(), Math.round(10 * d));
        row.setClipToPadding(false);
        row.setClipChildren(false);
    }

    private static void list(ListView list, Skin skin, float d) {
        if (list == null) {
            return;
        }
        list.setSelector(skin.listSelector(list.getContext(), 12));
        list.setDrawSelectorOnTop(false);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setPadding(Math.round(8 * d), list.getPaddingTop(), Math.round(8 * d), list.getPaddingBottom());
        list.setClipToPadding(false);
        // Its rows are made as they come into view
        list.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override
            public void onChildViewAdded(View parent, View child) {
                PocketFonts.dress(child);
            }

            @Override
            public void onChildViewRemoved(View parent, View child) {
            }
        });
    }

    /** Text fields inside it: sunk into the glass, like everywhere else. */
    private static void fields(View v, Skin skin, float d) {
        if (v instanceof EditText) {
            EditText e = (EditText) v;
            e.setBackground(skin.wellFace(v.getContext(), 12));
            androidx.core.view.ViewCompat.setBackgroundTintList(e, null);
            e.setTextColor(0xFFFFFFFF);
            e.setHintTextColor(skin.faint);
            e.setPadding(Math.round(14 * d), Math.round(10 * d), Math.round(14 * d), Math.round(10 * d));
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                fields(g.getChildAt(i), skin, d);
            }
        }
    }

    private static Activity ownerOf(Dialog dialog) {
        if (dialog.getOwnerActivity() != null) {
            return dialog.getOwnerActivity();
        }
        Context c = dialog.getContext();
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) {
                return (Activity) c;
            }
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /**
     * Whether the screen under a dialog can go out of focus: Android 12 and up, one of our own
     * screens (a stream's picture isn't something a view can blur), and the look has glass.
     */
    public static boolean canBlur(Activity owner) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && owner instanceof ConsoleActivity
                && Skin.glass(owner) != Skin.GLASS_SOLID && !owner.isFinishing();
    }

    /** The screen behind a showing dialog goes out of focus until it closes. False when it can't. */
    public static boolean blurBehind(final Dialog dialog) {
        Activity owner = ownerOf(dialog);
        Window w = dialog.getWindow();
        if (w == null || !canBlur(owner)) {
            return false;
        }
        final View content = owner.findViewById(android.R.id.content);
        final View decor = w.getDecorView();
        if (content == null || !decor.isAttachedToWindow()) {
            return false;
        }
        Integer over = OVER.get(content);
        OVER.put(content, over == null ? 1 : over + 1);
        if (over == null || over == 0) {
            PocketUi.setBackdropBlur(content, true);
        }
        decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(@NonNull View v) {
            }

            @Override
            public void onViewDetachedFromWindow(@NonNull View v) {
                decor.removeOnAttachStateChangeListener(this);
                Integer now = OVER.get(content);
                int left = now == null ? 0 : Math.max(0, now - 1);
                OVER.put(content, left);
                if (left == 0) {
                    PocketUi.setBackdropBlur(content, false);
                }
            }
        });
        // The blur sets it apart: it needn't be as dark behind it
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.dimAmount = 0.34f;
        w.setAttributes(lp);
        return true;
    }
}
