package com.limelight.pocket;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ui.ConsoleScreen;
import com.limelight.pocket.ui.IconTile;
import com.limelight.pocket.ui.PlayChart;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketMotion;
import com.limelight.pocket.ui.PocketUi;
import com.limelight.pocket.ui.Skin;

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
    private ConsoleScreen screen;
    private PlayChart chart;
    private TextView chartTitle;
    private LinearLayout hints;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessions = PlayLog.all(this);
        long now = System.currentTimeMillis();

        screen = ConsoleScreen.column(this, 26, 14, 10);
        ViewGroup column = screen.main;
        column.addView(screen.header(getString(R.string.pocket_play_title), getString(R.string.pocket_play_help)));

        if (sessions.isEmpty()) {
            LinearLayout none = screen.panel(16, 12);
            none.setGravity(Gravity.CENTER);
            none.addView(new IconTile(this, screen.skin, "CHART", true), new LinearLayout.LayoutParams(dp(52), dp(52)));
            TextView big = screen.text(17, 0xFFFFFFFF, PocketFonts.semibold());
            big.setText(R.string.pocket_play_empty_title);
            big.setGravity(Gravity.CENTER);
            big.setPadding(0, dp(12), 0, 0);
            none.addView(big);
            TextView small = screen.text(12, screen.skin.soft, null);
            small.setText(R.string.pocket_play_empty);
            small.setGravity(Gravity.CENTER);
            small.setPadding(0, dp(5), 0, 0);
            none.addView(small);
            column.addView(none, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            hints = screen.addHints();
            fillHints();
            setContentView(screen.root);
            return;
        }

        // The four numbers
        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        long week = PlayLog.sum(PlayLog.perDay(sessions, now, 7));
        View[] tile = {
                tile("CHART", SessionSummary.shortDuration(this, week), R.string.pocket_play_week, true),
                tile("TIMER", SessionSummary.shortDuration(this, PlayLog.total(sessions)), R.string.pocket_play_all, false),
                tile("BOLT", SessionSummary.shortDuration(this, PlayLog.longest(sessions)), R.string.pocket_play_longest, false),
                tile("STAR", String.valueOf(PlayLog.streak(sessions, now)), R.string.pocket_play_streak, false)};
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
        LinearLayout days = screen.panel(16, 12);
        chartTitle = screen.caption(getString(R.string.pocket_play_last7));
        days.addView(chartTitle);
        chart = new PlayChart(this);
        LinearLayout.LayoutParams chartLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        chartLp.topMargin = dp(6);
        days.addView(chart, chartLp);
        content.addView(days, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.45f));

        // The games
        LinearLayout games = screen.panel(16, 12);
        games.addView(screen.caption(getString(R.string.pocket_play_top)));
        List<Map.Entry<String, Long>> top = PlayLog.top(sessions, 5);
        long most = top.isEmpty() ? 1 : Math.max(1, top.get(0).getValue());
        for (int i = 0; i < top.size(); i++) {
            games.addView(gameRow(i, top.get(i).getKey(), top.get(i).getValue(), most));
        }
        LinearLayout.LayoutParams gamesLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        gamesLp.setMarginStart(dp(10));
        content.addView(games, gamesLp);

        hints = screen.addHints();
        fillHints();
        setContentView(screen.root);
        fill();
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

    /** A number and what it is, with its icon where there is room for one. */
    private View tile(String icon, String value, int label, boolean lead) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setTag("glass_panel");
        tile.setPadding(dp(12), dp(9), dp(10), dp(9));
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        if (m.widthPixels / m.density >= 700) {
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(32), dp(32));
            iconLp.setMarginEnd(dp(10));
            tile.addView(new IconTile(this, screen.skin, icon, lead), iconLp);
        }
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView v = screen.text(19, 0xFFFFFFFF, PocketFonts.bold());
        v.setText(value);
        v.setMaxLines(1);
        v.setLetterSpacing(-0.015f);
        words.addView(v);
        TextView l = screen.caption(getString(label));
        l.setMaxLines(1);
        l.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(l);
        tile.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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
        TextView n = screen.text(12.5f, 0xFFFFFFFF, index == 0 ? PocketFonts.semibold() : PocketFonts.medium());
        n.setText(name);
        n.setMaxLines(1);
        n.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = screen.text(11.5f, screen.skin.soft, PocketFonts.medium());
        v.setText(SessionSummary.shortDuration(this, secs));
        v.setPadding(dp(8), 0, 0, 0);
        line.addView(v);
        row.addView(line);

        FrameLayout track = new FrameLayout(this);
        track.setBackground(round(0x1AFFFFFF, 0x1AFFFFFF));
        View share = new View(this);
        int alpha = index == 0 ? 0xFF : 0x99;
        share.setBackground(round(Skin.withAlpha(screen.skin.accent, alpha), Skin.withAlpha(screen.skin.accent2, alpha)));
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

    private GradientDrawable round(int from, int to) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{from, to});
        g.setCornerRadius(dp(2));
        return g;
    }
}
