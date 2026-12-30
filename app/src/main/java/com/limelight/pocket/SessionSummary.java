package com.limelight.pocket;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketUi;

import java.util.ArrayList;
import java.util.List;

/**
 * After a game: a card on the screen the stream went back to, with how long it was played, the
 * average frame rate and the battery it took (like a console's end-of-session note).
 */
public final class SessionSummary {

    /** Shorter sessions (a stream that failed, a quick look) get no card. */
    static final long MIN_SECONDS = 60;
    /** The card only shows on the screen the stream went straight back to. */
    static final long FRESH_MS = 60000;
    static final long SHOW_MS = 5500;
    private static final String TAG = "pocket_session_summary";

    private static String game;
    private static long seconds;
    private static int avgFps;
    private static int batteryUsed;
    private static long endedAt;

    private SessionSummary() {
    }

    // Played before the stream started again by itself (a new quality): the same session
    private static long carriedSeconds;
    private static int carriedBattery;
    private static long carriedAt;

    /** The stream ended for good (not the screen going off mid-game). */
    public static void ended(String gameName, long secs, int fps, int battery) {
        long now = SystemClock.uptimeMillis();
        boolean same = carries(now, secs);
        game = gameName;
        seconds = secs + (same ? carriedSeconds : 0);
        avgFps = fps;
        batteryUsed = battery + (same ? carriedBattery : 0);
        endedAt = now;
        carriedAt = 0;
    }

    /** The stream is only starting again (a new quality): no card, its time is added to the next part's. */
    public static void continues(long secs, int battery) {
        long now = SystemClock.uptimeMillis();
        boolean same = carries(now, secs);
        carriedSeconds = secs + (same ? carriedSeconds : 0);
        carriedBattery = battery + (same ? carriedBattery : 0);
        carriedAt = now;
    }

    /** The part of secs that just ended began right after the carried one. */
    private static boolean carries(long now, long secs) {
        return carriedAt > 0 && now - secs * 1000 - carriedAt < FRESH_MS;
    }

    /** True when a card is waiting (and it was long enough to tell about). */
    static boolean waiting(long now) {
        return endedAt > 0 && now - endedAt < FRESH_MS && seconds >= MIN_SECONDS;
    }

    /** "1 h 12 min", "2 h", "25 min". */
    public static String duration(Context c, long secs) {
        long h = secs / 3600;
        long m = (secs % 3600) / 60;
        if (h > 0) {
            return m > 0 ? c.getString(R.string.pocket_playtime_hm, h, m) : c.getString(R.string.pocket_playtime_h, h);
        }
        return c.getString(R.string.pocket_playtime_m, Math.max(1, m));
    }

    /** The same, short (for charts and tiles): "1h 05m", "2h", "25m". */
    public static String shortDuration(Context c, long secs) {
        long h = secs / 3600;
        long m = (secs % 3600) / 60;
        if (h > 0) {
            return m > 0 ? c.getString(R.string.pocket_play_short_hm, h, m) : c.getString(R.string.pocket_play_short_h, h);
        }
        return c.getString(R.string.pocket_play_short_m, secs > 0 ? Math.max(1, m) : 0);
    }

    /** "1 h 12 min", "58 FPS on average", "Battery −23 %": what there is to say, in order. */
    static List<String> parts(Context c, long secs, int fps, int battery) {
        List<String> out = new ArrayList<>();
        out.add(duration(c, secs));
        if (fps > 0) {
            out.add(c.getString(R.string.pocket_session_fps, fps));
        }
        if (battery > 0) {
            out.add(c.getString(R.string.pocket_session_battery, battery));
        }
        return out;
    }

    /** Shows the last session's card once (on a console screen just come back to). */
    public static void showIfWaiting(Activity a) {
        if (!waiting(SystemClock.uptimeMillis())) {
            endedAt = 0;
            return;
        }
        endedAt = 0;
        ViewGroup root = a.findViewById(android.R.id.content);
        if (root == null) {
            return;
        }
        View old = root.findViewWithTag(TAG);
        if (old != null) {
            root.removeView(old);
        }
        float d = a.getResources().getDisplayMetrics().density;
        LinearLayout card = new LinearLayout(a);
        card.setTag(TAG);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Math.round(18 * d), Math.round(11 * d), Math.round(18 * d), Math.round(12 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(18 * d);
        bg.setColor(0xF2181820);
        bg.setStroke(Math.max(1, Math.round(0.75f * d)), 0x2EFFFFFF);
        card.setBackground(bg);
        card.setElevation(16 * d);

        TextView title = new TextView(a);
        title.setText(game != null && !game.isEmpty()
                ? a.getString(R.string.pocket_session_title_named, game) : a.getString(R.string.pocket_session_title));
        title.setAllCaps(true);
        title.setLetterSpacing(0.14f);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        title.setTextColor(0x99FFFFFF);
        title.setTypeface(PocketFonts.semibold());
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(title);

        TextView line = new TextView(a);
        line.setText(android.text.TextUtils.join("   \u00b7   ", parts(a, seconds, avgFps, batteryUsed)));
        line.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        line.setTextColor(0xFFFFFFFF);
        line.setTypeface(PocketFonts.medium());
        line.setPadding(0, Math.round(3 * d), 0, 0);
        card.addView(line);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Math.round(58 * d);
        root.addView(card, lp);
        boolean moving = PocketPrefs.animationsEnabled(a);
        if (moving) {
            card.setAlpha(0f);
            card.setTranslationY(16 * d);
            card.setScaleX(0.96f);
            card.setScaleY(0.96f);
            card.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f).setDuration(360)
                    .setInterpolator(PocketUi.EASE).start();
        }
        card.postDelayed(() -> {
            if (card.getParent() == null) {
                return;
            }
            if (moving) {
                card.animate().alpha(0f).translationY(10 * d).setDuration(260).setInterpolator(PocketUi.EASE)
                        .withEndAction(() -> root.removeView(card)).start();
            }
            else {
                root.removeView(card);
            }
        }, SHOW_MS);
    }
}
