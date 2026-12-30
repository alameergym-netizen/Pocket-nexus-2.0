package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.limelight.pocket.PocketPrefs;

import java.util.ArrayList;
import java.util.List;

/**
 * The pane beside Settings' rows: what the row you are on is for and everything it can be set to
 * (a touch picks one straight away), or what A opens. On a category it sums up what is in it.
 * Nothing here takes the focus: the buttons stay with the rows.
 */
public final class SettingDetails extends FrameLayout {

    public interface Pick {
        void pick(int index);
    }

    /** What the pane shows. Two pages with the same key are the same row: only its value moves. */
    public static final class Page {
        final String key;
        final String icon;
        final CharSequence title;
        final CharSequence help;
        /** Everything it can be set to, its colours when it is one, and which one is on (-1: none of them). */
        public String[] choices;
        public int[] colors;
        public int current = -1;
        /** What it says when it is on none of them. */
        public String other;
        public Pick pick;
        /** What an action says now (without choices). */
        public CharSequence value;
        /** What A does, and doing it by touch. */
        public CharSequence press;
        public Runnable open;
        /** {what, how it is set}: a category's main settings. */
        public String[][] facts;
        /** With a picture of the look (for the settings that change it). */
        public boolean look;

        public Page(String key, String icon, CharSequence title, CharSequence help) {
            this.key = key;
            this.icon = icon;
            this.title = title;
            this.help = help;
        }

        int count() {
            return choices != null ? choices.length : 0;
        }

        CharSequence says() {
            if (choices == null) {
                return value != null ? value : "";
            }
            return current >= 0 && current < choices.length ? choices[current] : other != null ? other : "\u2014";
        }

        boolean sameShape(Page o) {
            return key.equals(o.key) && count() == o.count() && look == o.look
                    && TextUtils.equals(title, o.title) && TextUtils.equals(help, o.help) && TextUtils.equals(press, o.press)
                    && (value == null) == (o.value == null)
                    && (facts == null ? 0 : facts.length) == (o.facts == null ? 0 : o.facts.length);
        }
    }

    /** More choices than this are a line with steps, not a wall of chips. */
    private static final int MOST_CHIPS = 9;

    private final float d;
    private final ScrollView scroll;
    private final LinearLayout column;
    private final List<View> chips = new ArrayList<>();
    private final List<TextView> factValues = new ArrayList<>();
    private Skin skin;
    private Page page;
    /** The choice the chips show now; NONE_YET until they have been drawn once. */
    private static final int NONE_YET = -2;
    private int shownChoice = NONE_YET;
    private StepScale scale;
    private TextView big;
    private LookPreview look;

    public SettingDetails(Context context, AttributeSet attrs) {
        super(context, attrs);
        d = getResources().getDisplayMetrics().density;
        skin = Skin.of(context);
        scroll = new ScrollView(context);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(14), dp(14), dp(14), dp(14));
        scroll.addView(column, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    /** Another look: what is on the pane is drawn again in it. */
    public void wear(Skin skin) {
        this.skin = skin;
        if (page != null) {
            build();
            refresh(false);
        }
    }

    public void show(Page next) {
        if (next == null) {
            return;
        }
        Page was = page;
        page = next;
        if (was != null && was.sameShape(next)) {
            refresh(true);
            return;
        }
        build();
        refresh(false);
        if (PocketMotion.on(this)) {
            column.setAlpha(0.2f);
            column.setTranslationY(dp(7));
            column.animate().alpha(1f).translationY(0f).setStartDelay(0).setDuration(260)
                    .setInterpolator(PocketMotion.DECELERATE).start();
        }
    }

    // ---- What is on it ----------------------------------------------------------------------

    private void build() {
        Context c = getContext();
        column.removeAllViews();
        chips.clear();
        factValues.clear();
        scale = null;
        big = null;
        look = null;
        shownChoice = NONE_YET;

        scroll.scrollTo(0, 0);
        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(new IconTile(c, skin, page.icon, true), new LinearLayout.LayoutParams(dp(36), dp(36)));
        TextView title = words(15f, 0xFFFFFFFF, PocketFonts.display());
        title.setText(page.title);
        title.setLetterSpacing(-0.01f);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPaddingRelative(dp(11), 0, 0, 0);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        add(head, 0);
        if (!TextUtils.isEmpty(page.help)) {
            TextView help = words(11.5f, skin.soft, PocketFonts.regular());
            help.setText(page.help);
            help.setLineSpacing(0, 1.15f);
            help.setMaxLines(page.look ? 4 : 8);
            help.setEllipsize(TextUtils.TruncateAt.END);
            add(help, 10);
        }
        if (page.look) {
            look = new LookPreview(c);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(92));
            lp.topMargin = dp(11);
            column.addView(look, lp);
        }

        int n = page.count();
        if (n > 0 && page.colors != null) {
            FlowLayout dots = new FlowLayout(c, 4);
            for (int i = 0; i < n; i++) {
                final int index = i;
                View dot = new View(c);
                dot.setLayoutParams(new ViewGroup.LayoutParams(dp(27), dp(27)));
                dot.setContentDescription(page.choices[i]);
                touch(dot, () -> pick(index));
                dots.addView(dot);
                chips.add(dot);
            }
            add(dots, 11);
            big = words(12.5f, 0xFFFFFFFF, PocketFonts.semibold());
            add(big, 6);
        }
        else if (n > 0 && n <= MOST_CHIPS) {
            FlowLayout row = new FlowLayout(c, 6);
            for (int i = 0; i < n; i++) {
                final int index = i;
                TextView chip = words(11.5f, skin.text, PocketFonts.semibold());
                chip.setText(page.choices[i]);
                chip.setGravity(Gravity.CENTER);
                chip.setMaxLines(2);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setMinWidth(dp(42));
                chip.setMinHeight(dp(28));
                chip.setPadding(dp(11), dp(4), dp(11), dp(4));
                touch(chip, () -> pick(index));
                row.addView(chip);
                chips.add(chip);
            }
            add(row, 13);
        }
        else if (n > 0) {
            big = words(19f, 0xFFFFFFFF, PocketFonts.display());
            big.setMaxLines(2);
            big.setEllipsize(TextUtils.TruncateAt.END);
            add(big, 13);
            scale = new StepScale(c);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30));
            lp.topMargin = dp(4);
            column.addView(scale, lp);
            // The two ends of it
            LinearLayout ends = new LinearLayout(c);
            ends.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < 2; i++) {
                TextView end = words(10f, skin.faint, PocketFonts.medium());
                end.setText(page.choices[i == 0 ? 0 : n - 1]);
                end.setSingleLine(true);
                end.setEllipsize(TextUtils.TruncateAt.END);
                end.setGravity(i == 0 ? Gravity.START : Gravity.END);
                ends.addView(end, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            add(ends, 1);
        }
        else if (!TextUtils.isEmpty(page.value)) {
            big = words(14f, 0xFFFFFFFF, PocketFonts.semibold());
            big.setMaxLines(4);
            big.setEllipsize(TextUtils.TruncateAt.END);
            add(big, 13);
        }

        if (page.facts != null) {
            for (int i = 0; i < page.facts.length; i++) {
                fact(page.facts[i], i);
            }
        }
        if (page.press != null && page.open != null) {
            press();
        }
    }

    private void fact(String[] fact, int i) {
        Context c = getContext();
        if (i > 0) {
            View line = new View(c);
            line.setBackgroundColor(skin.line);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.max(1, dp(0.6f)));
            lp.topMargin = dp(6);
            column.addView(line, lp);
        }
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView what = words(11f, skin.soft, PocketFonts.regular());
        what.setText(fact[0]);
        what.setSingleLine(true);
        what.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(what, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView value = words(11.5f, 0xFFFFFFFF, PocketFonts.semibold());
        value.setSingleLine(true);
        value.setEllipsize(TextUtils.TruncateAt.END);
        value.setMaxWidth(dp(96));
        value.setPaddingRelative(dp(8), 0, 0, 0);
        row.addView(value);
        factValues.add(value);
        add(row, i == 0 ? 14 : 6);
    }

    /** "A  Open": what the button does, and a touch does it too. */
    private void press() {
        Context c = getContext();
        LinearLayout button = new LinearLayout(c);
        button.setOrientation(LinearLayout.HORIZONTAL);
        button.setGravity(Gravity.CENTER);
        button.setBackground(skin.tileFace(c, 12));
        TextView glyph = words(9f, skin.onPrimary, PocketFonts.bold());
        glyph.setText("A");
        glyph.setGravity(Gravity.CENTER);
        glyph.setIncludeFontPadding(false);
        GradientDrawable round = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{skin.primaryA, skin.primaryB});
        round.setShape(GradientDrawable.OVAL);
        glyph.setBackground(round);
        button.addView(glyph, new LinearLayout.LayoutParams(dp(17), dp(17)));
        TextView what = words(12f, 0xFFFFFFFF, PocketFonts.semibold());
        what.setText(page.press);
        what.setSingleLine(true);
        what.setEllipsize(TextUtils.TruncateAt.END);
        what.setPaddingRelative(dp(8), 0, 0, 0);
        button.addView(what);
        touch(button, () -> {
            if (page != null && page.open != null) {
                page.open.run();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
        lp.topMargin = dp(15);
        column.addView(button, lp);
    }

    /** Its value now: the lit chip, the knob, the words. */
    private void refresh(boolean animate) {
        Context c = getContext();
        boolean moved = shownChoice != page.current;
        for (int i = 0; i < chips.size(); i++) {
            View chip = chips.get(i);
            boolean on = i == page.current;
            if (page.colors != null) {
                if (moved) {
                    chip.setBackground(new Dot(page.colors[i], on));
                }
            }
            else if (moved && chip instanceof TextView) {
                chip.setBackground(on ? skin.primaryFace(c, 9) : skin.tileFace(c, 9));
                ((TextView) chip).setTextColor(on ? skin.onPrimary : skin.text);
            }
            if (on && moved && animate) {
                PocketMotion.pop(chip, 0.9f);
            }
        }
        shownChoice = page.current;
        if (moved && page.current >= 0 && page.current < chips.size()) {
            // A long list of chips: the one that is on stays in sight
            final View on = chips.get(page.current);
            on.post(() -> {
                View row = (View) on.getParent();
                if (row == null || scroll.getHeight() <= 0) {
                    return;
                }
                int bottom = row.getTop() + on.getBottom() + dp(12);
                int over = bottom - scroll.getScrollY() - scroll.getHeight();
                int under = row.getTop() + on.getTop() - dp(12) - scroll.getScrollY();
                if (over > 0) {
                    scroll.smoothScrollBy(0, over);
                }
                else if (under < 0) {
                    scroll.smoothScrollBy(0, under);
                }
            });
        }
        if (scale != null) {
            scale.set(page.count(), page.current, animate);
        }
        if (big != null) {
            if (animate) {
                PocketMotion.swapText(big, page.says(), 0);
            }
            else {
                big.setText(page.says());
            }
        }
        if (look != null) {
            look.setLook(Skin.of(c), PocketPrefs.backdrop(c));
        }
        for (int i = 0; i < factValues.size() && page.facts != null && i < page.facts.length; i++) {
            factValues.get(i).setText(page.facts[i][1]);
        }
    }

    private void pick(int index) {
        if (page != null && page.pick != null && index != page.current) {
            page.pick.pick(index);
        }
    }

    private void add(View v, float topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        column.addView(v, lp);
    }

    private TextView words(float sp, int color, android.graphics.Typeface face) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(face);
        return t;
    }

    /** Answers to a finger, and never takes the focus from the rows. */
    private static void touch(View v, Runnable action) {
        v.setOnClickListener(x -> action.run());
        v.setFocusable(false);
    }

    // ---- Its drawings -----------------------------------------------------------------------

    /** A colour to pick; 0 is "the one that goes with the accent": half of each. */
    private final class Dot extends Drawable {
        private final int color;
        private final boolean on;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Dot(int color, boolean on) {
            this.color = color;
            this.on = on;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            float cx = getBounds().exactCenterX();
            float cy = getBounds().exactCenterY();
            float r = Math.min(getBounds().width(), getBounds().height()) / 2f;
            p.setStyle(Paint.Style.FILL);
            float inner = on ? r - 4.5f * d : r - 3f * d;
            if (color == 0) {
                p.setShader(new LinearGradient(cx - inner, cy, cx + inner, cy,
                        new int[]{skin.accent, skin.accent, Skin.second(skin.accent), Skin.second(skin.accent)},
                        new float[]{0f, 0.49f, 0.51f, 1f}, Shader.TileMode.CLAMP));
            }
            else {
                p.setShader(null);
                p.setColor(0xFF000000 | color);
            }
            canvas.drawCircle(cx, cy, inner, p);
            p.setShader(null);
            if (on) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2f * d);
                p.setColor(0xFFFFFFFF);
                canvas.drawCircle(cx, cy, r - 1.2f * d, p);
            }
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** Many steps on one line: where the value is between its two ends. A finger moves it. */
    private final class StepScale extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Spring at = new Spring(420f, 0.88f, 0f);
        private int count = 1;
        private int index = -1;
        private long last;

        StepScale(Context context) {
            super(context);
            setFocusable(false);
            p.setStrokeCap(Paint.Cap.ROUND);
        }

        void set(int count, int index, boolean animate) {
            this.count = Math.max(1, count);
            this.index = index;
            float to = index < 0 || this.count < 2 ? 0f : index / (float) (this.count - 1);
            if (animate && PocketMotion.on(this)) {
                at.target = to;
                last = 0;
            }
            else {
                at.snap(to);
            }
            invalidate();
        }

        private boolean rtl() {
            return getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            long now = SystemClock.uptimeMillis();
            float dt = last == 0 ? 0.016f : Math.min(0.05f, (now - last) / 1000f);
            last = now;
            boolean moving = at.step(dt);
            float in = 8 * d;
            float x0 = in;
            float x1 = getWidth() - in;
            float y = getHeight() / 2f;
            float k = Math.max(0f, Math.min(1f, at.value));
            float x = rtl() ? x1 - (x1 - x0) * k : x0 + (x1 - x0) * k;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(4.5f * d);
            p.setShader(null);
            p.setColor(0x29FFFFFF);
            canvas.drawLine(x0, y, x1, y, p);
            if (index >= 0) {
                p.setShader(skin.across(rtl() ? x1 : x0, rtl() ? x0 : x1, 0xFF));
                canvas.drawLine(rtl() ? x1 : x0, y, x, y, p);
                p.setShader(null);
            }
            p.setStyle(Paint.Style.FILL);
            if (count <= 24) {
                for (int i = 0; i < count; i++) {
                    float tx = x0 + (x1 - x0) * i / (float) Math.max(1, count - 1);
                    boolean lit = index >= 0 && (rtl() ? tx >= x : tx <= x);
                    p.setColor(lit ? 0x66FFFFFF : 0x40FFFFFF);
                    canvas.drawCircle(tx, y, 1.2f * d, p);
                }
            }
            if (index >= 0) {
                p.setColor(0x59000000);
                canvas.drawCircle(x, y + 1.2f * d, 7.6f * d, p);
                p.setColor(0xFFFFFFFF);
                canvas.drawCircle(x, y, 7f * d, p);
                p.setColor(skin.accent);
                canvas.drawCircle(x, y, 2.6f * d, p);
            }
            if (moving) {
                postInvalidateOnAnimation();
            }
            else {
                last = 0;
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    // falls through: the step under the finger
                case MotionEvent.ACTION_MOVE:
                    float in = 8 * d;
                    float k = (event.getX() - in) / Math.max(1f, getWidth() - 2 * in);
                    if (rtl()) {
                        k = 1f - k;
                    }
                    int to = Math.max(0, Math.min(count - 1, Math.round(k * (count - 1))));
                    if (to != index) {
                        SettingDetails.this.pick(to);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    performClick();
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        @Override
        public boolean performClick() {
            return super.performClick();
        }
    }
}
