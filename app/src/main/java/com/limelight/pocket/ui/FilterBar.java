package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.CharacterStyle;
import android.text.style.RelativeSizeSpan;
import android.text.style.UpdateAppearance;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ConsoleActivity;

import java.util.Arrays;

/**
 * What a list of games shows, in one row of glass over it: the filters (L2 and R2 go through them;
 * each says how many games it has, and a light slides from one to the next), the order (R1) and
 * the search (X). Everything on it can be touched too; the focus never stops here, so nothing is
 * further than one button away.
 */
public final class FilterBar extends LinearLayout {

    /** What the bar asks for when it is touched. */
    public interface Host {
        void onFilter(int filter);

        void onOrder();

        void onSearch();

        void onClearSearch();
    }

    private final float d;
    private final Skin skin;
    private final Host host;
    private final HorizontalScrollView scroller;
    private final Strip strip;
    private final TextView back;
    private final TextView forward;
    private final TextView order;
    private final ImageView lens;
    private final TextView search;
    private final TextView clear;
    private int[] filters = new int[0];

    public FilterBar(Context c, Host host) {
        super(c);
        this.host = host;
        d = c.getResources().getDisplayMetrics().density;
        skin = Skin.of(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(18), dp(8), dp(18), dp(2));
        setClipToPadding(false);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);

        // The filters: a pill as wide as they need; with less room than that they scroll in it
        FrameLayout room = new FrameLayout(c);
        LinearLayout pill = pill(c);
        back = cap(c, pill, "L2", 7, 4);
        scroller = new HorizontalScrollView(c);
        scroller.setFocusable(false);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOverScrollMode(OVER_SCROLL_NEVER);
        scroller.setHorizontalFadingEdgeEnabled(true);
        scroller.setFadingEdgeLength(dp(16));
        strip = new Strip(c);
        scroller.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        pill.addView(scroller, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        forward = cap(c, pill, "R2", 4, 7);
        room.addView(pill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30),
                Gravity.CENTER_VERTICAL | Gravity.START));
        addView(room, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout sorted = pill(c);
        cap(c, sorted, "R1", 7, 7);
        icon(c, sorted, "LIST");
        order = word(c);
        sorted.addView(order);
        pad(sorted);
        sorted.setOnClickListener(v -> host.onOrder());
        addView(sorted, side());

        LinearLayout find = pill(c);
        cap(c, find, "X", 7, 7);
        lens = icon(c, find, "SEARCH");
        search = word(c);
        search.setMaxWidth(dp(120));
        find.addView(search);
        clear = word(c);
        clear.setText("\u2715");
        clear.setPadding(dp(9), dp(5), dp(2), dp(5));
        clear.setContentDescription(c.getString(R.string.pocket_pclib_search_clear));
        clear.setOnClickListener(v -> host.onClearSearch());
        find.addView(clear);
        pad(find);
        find.setOnClickListener(v -> host.onSearch());
        addView(find, side());
        setQuery("");
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private static LinearLayout pill(Context c) {
        LinearLayout p = new LinearLayout(c);
        p.setOrientation(HORIZONTAL);
        p.setGravity(Gravity.CENTER_VERTICAL);
        p.setTag("glass");
        return p;
    }

    private void pad(LinearLayout pill) {
        pill.setPadding(0, 0, dp(12), 0);
    }

    private LayoutParams side() {
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        lp.setMarginStart(dp(8));
        return lp;
    }

    private TextView cap(Context c, LinearLayout in, String label, float before, float after) {
        TextView key = ConsoleActivity.keyCap(c, skin, label);
        LayoutParams lp = (LayoutParams) key.getLayoutParams();
        lp.setMarginStart(dp(before));
        lp.setMarginEnd(dp(after));
        in.addView(key, lp);
        return key;
    }

    private ImageView icon(Context c, LinearLayout in, String name) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(PocketIcons.drawable(name, dp(13), skin.soft));
        v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams lp = new LayoutParams(dp(13), dp(13));
        lp.setMarginEnd(dp(5));
        in.addView(v, lp);
        return v;
    }

    private TextView word(Context c) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        t.setTypeface(PocketFonts.semibold());
        t.setTextColor(skin.text);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /**
     * The filters on the bar, with how many games each shows (a count of 0 isn't said), and the one
     * that is on.
     */
    public void setFilters(int[] filters, String[] labels, int[] counts, int chosen) {
        if (!Arrays.equals(filters, this.filters)) {
            this.filters = filters.clone();
            strip.removeAllViews();
            for (final int f : filters) {
                TextView chip = word(getContext());
                chip.setGravity(Gravity.CENTER);
                chip.setPadding(dp(9), 0, dp(9), 0);
                chip.setOnClickListener(v -> host.onFilter(f));
                LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(24));
                strip.addView(chip, lp);
            }
        }
        int at = 0;
        for (int i = 0; i < filters.length; i++) {
            TextView chip = (TextView) strip.getChildAt(i);
            SpannableStringBuilder s = new SpannableStringBuilder(labels[i]);
            if (counts[i] > 0) {
                int from = s.append("  ").length();
                s.append(String.valueOf(counts[i]));
                s.setSpan(new RelativeSizeSpan(0.88f), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                s.setSpan(new Faint(), from, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (!s.toString().contentEquals(chip.getText())) {
                chip.setText(s);
            }
            chip.setSelected(filters[i] == chosen);
            if (filters[i] == chosen) {
                at = i;
            }
        }
        strip.choose(at);
    }

    /** What the games are ordered by. moved: it was just changed. */
    public void setOrder(String label, boolean moved) {
        if (moved) {
            PocketMotion.swapText(order, label, 1);
        }
        else {
            order.setText(label);
        }
    }

    /** What was searched for ("": nothing). */
    public void setQuery(String query) {
        boolean on = !query.isEmpty();
        search.setText(on ? "\u201c" + query + "\u201d" : getContext().getString(R.string.pocket_pclib_hint_search));
        int color = on ? skin.accent : skin.text;
        search.setTextColor(color);
        clear.setTextColor(color);
        lens.setImageDrawable(PocketIcons.drawable("SEARCH", dp(13), on ? skin.accent : skin.soft));
        clear.setVisibility(on ? VISIBLE : GONE);
    }

    /** L2 (-1) or R2 (1) was pressed: its key gives way a little. */
    public void pressed(int direction) {
        PocketMotion.pop(direction < 0 ? back : forward, 0.84f);
    }

    /** The count is said more quietly than the name, in whatever colour the chip has now. */
    private static final class Faint extends CharacterStyle implements UpdateAppearance {
        @Override
        public void updateDrawState(TextPaint p) {
            p.setAlpha(Math.round(p.getAlpha() * 0.62f));
        }
    }

    /** The chips, and the light under the one that is on. It slides and stretches a little on its way. */
    private final class Strip extends LinearLayout {
        private final Spring middle = new Spring(520f, 0.86f, 0f);
        private final Spring wide = new Spring(520f, 0.9f, 0f);
        private final FrameClock clock = new FrameClock(this::invalidate);
        private final GradientDrawable face;
        private int chosen;
        private boolean placed;
        private long last;

        Strip(Context c) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setWillNotDraw(false);
            face = skin.primaryFace(c, 100);
        }

        void choose(int at) {
            chosen = at;
            aim();
        }

        private void aim() {
            View chip = getChildAt(chosen);
            if (chip == null || chip.getWidth() == 0 || isLayoutRequested()) {
                return; // (it is aimed again once the chips have their places)
            }
            float at = (chip.getLeft() + chip.getRight()) / 2f;
            if (!placed || !PocketMotion.on(this)) {
                middle.snap(at);
                wide.snap(chip.getWidth());
            }
            else {
                middle.target = at;
                wide.target = chip.getWidth();
            }
            int show = Math.round(at - scroller.getWidth() / 2f);
            if (placed && PocketMotion.on(this)) {
                scroller.smoothScrollTo(show, 0);
            }
            else {
                scroller.scrollTo(show, 0);
            }
            placed = true;
            words();
            invalidate();
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            aim();
            // (the scroller learns its new width only after this)
            post(this::aim);
        }

        /** Each word takes the light's own ink as far as the light is under it. */
        private void words() {
            float from = middle.value - wide.value / 2f;
            float to = middle.value + wide.value / 2f;
            for (int i = 0; i < getChildCount(); i++) {
                TextView chip = (TextView) getChildAt(i);
                float under = Math.min(to, chip.getRight()) - Math.max(from, chip.getLeft());
                float k = chip.getWidth() > 0 ? Math.max(0f, Math.min(1f, under / chip.getWidth())) : 0f;
                int color = blend(0xCCFFFFFF, skin.onPrimary, k);
                if (chip.getCurrentTextColor() != color) {
                    chip.setTextColor(color);
                }
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            clock.cancel();
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!placed) {
                return;
            }
            long now = clock.now();
            float dt = last == 0 ? 1f / 120f : Math.max(0f, Math.min(0.05f, (now - last) / 1e9f));
            last = now;
            boolean moving = middle.step(dt);
            moving |= wide.step(dt);
            float stretch = Math.min(12 * d, Math.abs(middle.velocity) * 0.012f);
            float half = wide.value / 2f + stretch;
            int tall = dp(24);
            int top = (getHeight() - tall) / 2;
            face.setBounds(Math.round(middle.value - half), top, Math.round(middle.value + half), top + tall);
            face.draw(canvas);
            if (moving) {
                clock.request();
                words();
            }
            else {
                last = 0;
            }
        }
    }

    private static int blend(int a, int b, float k) {
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int x = (a >>> shift) & 0xFF;
            int y = (b >>> shift) & 0xFF;
            out |= Math.round(x + (y - x) * k) << shift;
        }
        return out;
    }
}
