package com.limelight.pocket.mouse;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.ui.FlowLayout;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.Skin;

/**
 * What lies over the screen while the mouse is on: the pointer, and for a while at the foot what
 * the buttons do. It lets every touch through; the sticks are told to it while it has the focus.
 */
public final class MouseLayer extends FrameLayout {

    /** Who hears what the window is told. */
    public interface Ears {
        boolean stick(MotionEvent e);

        boolean button(KeyEvent e);

        void focus(boolean here);
    }

    public final PointerView pointer;
    private final Ears ears;
    private final float d;
    private final boolean animated;
    private View note;
    private final Runnable dropNote = this::dropNote;

    public MouseLayer(Context context, Ears ears) {
        super(context);
        this.ears = ears;
        d = context.getResources().getDisplayMetrics().density;
        animated = PocketPrefs.animationsEnabled(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setClipChildren(false);
        pointer = new PointerView(context);
        addView(pointer, new LayoutParams(pointer.side(), pointer.side()));
        if (animated) {
            pointer.setAlpha(0f);
            pointer.setScaleX(0.5f);
            pointer.setScaleY(0.5f);
            pointer.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200)
                    .setInterpolator(new DecelerateInterpolator(1.8f));
        }
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    /** It shrinks away; then gone runs. */
    void leave(Runnable gone) {
        dropNote();
        if (!animated) {
            gone.run();
            return;
        }
        pointer.animate().alpha(0f).scaleX(0.5f).scaleY(0.5f).setDuration(130);
        postDelayed(gone, 150);
    }

    /** Fainter while nothing moves, so it is never in the way of what's under it. */
    void fade(float alpha) {
        if (animated) {
            pointer.animate().alpha(alpha).setDuration(alpha == 1f ? 80 : 400);
        }
        else {
            pointer.setAlpha(alpha);
        }
    }

    // ---- The note at the foot -------------------------------------------------------------

    /** Buttons and what they do: "A", "Tap", "B", "Back"... */
    public void hint(int ms, String... pairs) {
        FlowLayout line = new FlowLayout(getContext(), 9);
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            LinearLayout item = new LinearLayout(getContext());
            item.setGravity(Gravity.CENTER_VERTICAL);
            TextView badge = words(pairs[i], 11.5f, PocketFonts.bold(), 0xFFFFFFFF);
            badge.setGravity(Gravity.CENTER);
            badge.setMinWidth(dp(22));
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            GradientDrawable face = new GradientDrawable();
            face.setCornerRadius(11 * d);
            face.setColor(0x1FFFFFFF);
            face.setStroke(Math.max(1, dp(1)), 0x59FFFFFF);
            badge.setBackground(face);
            item.addView(badge);
            TextView what = words(pairs[i + 1], 13f, PocketFonts.medium(), 0xEBFFFFFF);
            what.setPaddingRelative(dp(6), 0, dp(6), 0);
            item.addView(what);
            line.addView(item, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        note(line, ms);
    }

    /** One line in words. */
    void say(String text, int ms) {
        note(words(text, 13.5f, PocketFonts.medium(), 0xF5FFFFFF), ms);
    }

    private TextView words(String text, float sp, android.graphics.Typeface face, int color) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(face);
        t.setTextColor(color);
        t.setText(text);
        return t;
    }

    private void note(View inside, int ms) {
        removeCallbacks(dropNote);
        if (note != null) {
            removeView(note);
        }
        FrameLayout pill = new FrameLayout(getContext());
        pill.setBackground(Skin.of(getContext()).panelFace(getContext(), 19, false, false));
        pill.setPadding(dp(15), dp(9), dp(15), dp(9));
        pill.addView(inside, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        LayoutParams at = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        at.setMargins(dp(20), 0, dp(20), dp(24));
        addView(pill, 0, at); // (under the pointer)
        note = pill;
        if (animated) {
            pill.setAlpha(0f);
            pill.setTranslationY(dp(14));
            pill.animate().alpha(1f).translationY(0f).setDuration(240)
                    .setInterpolator(new DecelerateInterpolator(1.8f));
        }
        postDelayed(dropNote, ms);
    }

    private void dropNote() {
        removeCallbacks(dropNote);
        final View old = note;
        note = null;
        if (old == null) {
            return;
        }
        if (!animated) {
            removeView(old);
            return;
        }
        old.animate().alpha(0f).translationY(dp(10)).setDuration(200).withEndAction(() -> removeView(old));
    }

    // ---- What the window is told -----------------------------------------------------------

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Told of the sticks at once, not with the next picture
            requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_JOYSTICK);
        }
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        return ears != null && ears.stick(e) || super.dispatchGenericMotionEvent(e);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        return ears != null && ears.button(e) || super.dispatchKeyEvent(e);
    }

    @Override
    public void onWindowFocusChanged(boolean here) {
        super.onWindowFocusChanged(here);
        if (ears != null) {
            ears.focus(here);
        }
    }
}
