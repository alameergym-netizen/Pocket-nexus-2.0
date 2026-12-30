package com.limelight.pocket;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ui.AuroraView;
import com.limelight.pocket.ui.PlayChart;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketMotion;
import com.limelight.pocket.ui.PocketTheme;
import com.limelight.pocket.ui.PocketUi;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * "Your play": the time played each day (the last week or month), the totals, the longest
 * session, the days in a row with some play and the games played most. X (or L1 / R1) switches
 * between a week and a month.
 */
public class PlayStatsActivity extends ConsoleActivity {

    private List<PlayLog.Session> sessions;
    private boolean month;
    private PlayChart chart;
    private TextView chartTitle;
    private LinearLayout hints;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessions = PlayLog.all(this);
        long now = System.currentTimeMillis();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.addView(new AuroraView(this), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(28), dp(16), dp(28), dp(12));
        root.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        column.addView(text(getString(R.string.pocket_play_title), 19, 0xFFFFFFFF, true));
        TextView help = text(getString(R.string.pocket_play_help), 11.5f, 0xA3FFFFFF, false);
        help.setPadding(0, dp(2), 0, dp(12));
        column.addView(help);

        if (sessions.isEmpty()) {
            LinearLayout none = panel();
            none.setGravity(Gravity.CENTER);
            TextView big = text(getString(R.string.pocket_play_empty_title), 17, 0xFFFFFFFF, true);
            big.setGravity(Gravity.CENTER);
            none.addView(big);
            TextView small = text(getString(R.string.pocket_play_empty), 12, 0xA3FFFFFF, false);
            small.setGravity(Gravity.CENTER);
            small.setPadding(0, dp(6), 0, 0);
            none.addView(small);
            column.addView(none, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            addHints(column);
            setContentView(root);
            ConsoleActivity.reveal(none, 60);
            return;
        }

        // The four numbers
        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        long week = PlayLog.sum(PlayLog.perDay(sessions, now, 7));
        View[] tile = {
                tile(SessionSummary.shortDuration(this, week), R.string.pocket_play_week, true),
                tile(SessionSummary.shortDuration(this, PlayLog.total(sessions)), R.string.pocket_play_all, false),
                tile(SessionSummary.shortDuration(this, PlayLog.longest(sessions)), R.string.pocket_play_longest, false),
                tile(String.valueOf(PlayLog.streak(sessions, now)), R.string.pocket_play_streak, false)};
        for (int i = 0; i < tile.length; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) {
                lp.setMarginStart(dp(10));
            }
            tiles.addView(tile[i], lp);
        }
        column.addView(tiles, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        contentLp.topMargin = dp(10);
        column.addView(content, contentLp);

        // The days
        LinearLayout days = panel();
        chartTitle = caption(getString(R.string.pocket_play_last7));
        days.addView(chartTitle);
        chart = new PlayChart(this);
        LinearLayout.LayoutParams chartLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        chartLp.topMargin = dp(6);
        days.addView(chart, chartLp);
        content.addView(days, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.45f));

        // The games
        LinearLayout games = panel();
        games.addView(caption(getString(R.string.pocket_play_top)));
        List<Map.Entry<String, Long>> top = PlayLog.top(sessions, 5);
        long most = top.isEmpty() ? 1 : Math.max(1, top.get(0).getValue());
        for (int i = 0; i < top.size(); i++) {
            games.addView(gameRow(i, top.get(i).getKey(), top.get(i).getValue(), most));
        }
        LinearLayout.LayoutParams gamesLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        gamesLp.setMarginStart(dp(10));
        content.addView(games, gamesLp);

        addHints(column);
        setContentView(root);
        fill();
        for (int i = 0; i < tile.length; i++) {
            ConsoleActivity.reveal(tile[i], 40 + i * 45);
        }
        ConsoleActivity.reveal(days, 220);
        ConsoleActivity.reveal(games, 280);
    }

    /** The chart for the range shown: a week by weekday, or a month by date. */
    private void fill() {
        int count = month ? 30 : 7;
        long now = System.currentTimeMillis();
        long[] values = PlayLog.perDay(sessions, now, count);
        String[] labels = new String[count];
        SimpleDateFormat format = new SimpleDateFormat(month ? "d" : "EEE", Locale.getDefault());
        for (int i = 0; i < count; i++) {
            int back = count - 1 - i;
            labels[i] = back == 0 ? getString(R.string.pocket_play_today)
                    : !month || back % 5 == 0 ? format.format(new Date(PlayLog.dayStart(now, back))) : "";
        }
        chart.setData(values, labels);
    }

    private void addHints(LinearLayout column) {
        hints = new LinearLayout(this);
        hints.setOrientation(LinearLayout.HORIZONTAL);
        hints.setBackgroundResource(R.drawable.pocket_glass_pill);
        hints.setPadding(dp(2), dp(6), dp(14), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.END;
        lp.topMargin = dp(10);
        column.addView(hints, lp);
        fillHints();
    }

    private void fillHints() {
        if (chart == null) {
            fillHintBar(this, hints, hintB(this, R.string.pocket_play_back));
        }
        else {
            fillHintBar(this, hints, hintX(this, month ? R.string.pocket_play_hint_week : R.string.pocket_play_hint_month),
                    hintB(this, R.string.pocket_play_back));
        }
    }

    @Override
    protected boolean onButtonX() {
        if (chart == null) {
            return false;
        }
        month = !month;
        PocketSounds.play(this, month ? PocketSounds.TOGGLE_ON : PocketSounds.TOGGLE_OFF);
        PocketMotion.swapText(chartTitle, getString(month ? R.string.pocket_play_last30 : R.string.pocket_play_last7),
                month ? 1 : -1);
        fill();
        fillHints();
        return true;
    }

    @Override
    protected boolean onShoulder(int direction) {
        // L1: the week, R1: the month
        if (chart != null && (direction > 0) != month) {
            return onButtonX();
        }
        return chart != null;
    }

    private View tile(String value, int label, boolean lead) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setBackgroundResource(R.drawable.pocket_panel_bg);
        tile.setPadding(dp(14), dp(10), dp(14), dp(10));
        TextView v = text(value, 20, lead ? PocketPrefs.accentColor(this) : 0xFFFFFFFF, true);
        v.setMaxLines(1);
        tile.addView(v);
        TextView l = caption(getString(label));
        l.setPadding(0, dp(2), 0, 0);
        tile.addView(l);
        return tile;
    }

    /** A game: its name, its time, and a line as long as its share of the most played. */
    private View gameRow(int index, String name, long secs, long most) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(index == 0 ? 9 : 8), 0, 0);
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView n = text(name, 12.5f, 0xFFFFFFFF, index == 0);
        n.setMaxLines(1);
        n.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = text(SessionSummary.shortDuration(this, secs), 11.5f, 0xA3FFFFFF, false);
        v.setPadding(dp(8), 0, 0, 0);
        line.addView(v);
        row.addView(line);

        FrameLayout track = new FrameLayout(this);
        track.setBackground(round(0x1AFFFFFF));
        View share = new View(this);
        int accent = PocketPrefs.accentColor(this);
        share.setBackground(round(index == 0 ? accent : PocketTheme.withAlpha(accent, 0x99)));
        track.addView(share, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3));
        trackLp.topMargin = dp(5);
        row.addView(track, trackLp);
        float f = Math.max(0.04f, secs / (float) most);
        share.setPivotX(0f);
        if (PocketPrefs.animationsEnabled(this)) {
            share.setScaleX(0f);
            share.animate().scaleX(f).setStartDelay(380 + index * 70L).setDuration(620)
                    .setInterpolator(PocketUi.EASE).start();
        }
        else {
            share.setScaleX(f);
        }
        return row;
    }

    private LinearLayout panel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackgroundResource(R.drawable.pocket_panel_bg);
        p.setPadding(dp(16), dp(12), dp(16), dp(12));
        return p;
    }

    private TextView caption(String s) {
        TextView t = text(s, 9.5f, 0x99FFFFFF, false);
        t.setAllCaps(true);
        t.setLetterSpacing(0.12f);
        t.setTypeface(PocketFonts.semibold());
        return t;
    }

    private TextView text(String s, float sp, int color, boolean medium) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (medium) {
            t.setTypeface(PocketFonts.medium());
        }
        return t;
    }

    private GradientDrawable round(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(2));
        return g;
    }
}
