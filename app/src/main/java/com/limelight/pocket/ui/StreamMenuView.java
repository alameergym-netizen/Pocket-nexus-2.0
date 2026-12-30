package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.pocket.ConsoleActivity;
import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.PocketSounds;

import java.util.ArrayList;
import java.util.List;

/**
 * The console menu panel (in-stream menu, card options, game settings, connection test):
 * a floating glass card over frosted game art, driven entirely by the controller
 * (D-pad / left stick to move, A to choose, B to go back, left/right to change values,
 * L1/R1 to jump between sections). A lit pill glides between rows with spring motion and pages
 * slide in and out. It never takes Android focus, so it works the same with any controller,
 * keyboard or touch.
 */
public class StreamMenuView extends FrameLayout {

    public interface ValueStepper {
        /** Change the value (direction -1 / +1) and return the new text to show. */
        String step(int direction);
    }

    public static final class Item {
        final String title;
        String value;
        String icon;
        final Runnable action;
        final ValueStepper stepper;
        final boolean header;
        final boolean submenu;
        final boolean confirm;
        final boolean keepOpen;
        boolean armed;
        boolean stepButtons;
        /** What A does on a value row when it isn't "step forward" (mouse mode: on / off). */
        ValueStepper press;
        /** Shown in red (quit the game). */
        boolean danger;

        private Item(String title, String value, Runnable action, ValueStepper stepper,
                     boolean header, boolean submenu, boolean confirm, boolean keepOpen) {
            this.title = title;
            this.value = value;
            this.action = action;
            this.stepper = stepper;
            this.header = header;
            this.submenu = submenu;
            this.confirm = confirm;
            this.keepOpen = keepOpen;
        }

        /** Runs and closes the menu. */
        public static Item action(String title, Runnable action) {
            return new Item(title, null, action, null, false, false, false, false);
        }

        /** Runs and keeps the menu open (e.g. volume). */
        public static Item repeatable(String title, Runnable action) {
            return new Item(title, null, action, null, false, false, false, true);
        }

        /** Asks for a second A press before running ("Press A again"). */
        public static Item confirm(String title, Runnable action) {
            return new Item(title, null, action, null, false, false, true, false);
        }

        /** Opens another page (the runnable calls push()). */
        public static Item submenu(String title, Runnable open) {
            return new Item(title, null, open, null, false, true, false, true);
        }

        /** A value changed with left / right (A also steps forward). */
        public static Item value(String title, String current, ValueStepper stepper) {
            return new Item(title, current, null, stepper, false, false, false, true);
        }

        /** A row that only shows a value (device info, test results). */
        public static Item info(String title, String value) {
            return new Item(title, value, null, null, false, false, false, true);
        }

        /** A dim note that wraps (tips, explanations). */
        public static Item note(String text) {
            return new Item(text, null, null, null, false, false, false, true);
        }

        public static Item header(String title) {
            return new Item(title, null, null, null, true, false, false, true);
        }

        /** Expose both step directions as separately labelled touch targets. */
        public Item withStepButtons() {
            stepButtons = stepper != null;
            return this;
        }

        /** A dim note shown at the end of the row (e.g. "game keeps running"). */
        public Item withValue(String value) {
            this.value = value;
            return this;
        }

        /** A line icon in front of the title (PocketIcons name). */
        public Item withIcon(String icon) {
            this.icon = icon;
            return this;
        }

        /** A does this (and shows the text it returns) while left / right still step the value. */
        public Item withPress(ValueStepper onPress) {
            this.press = onPress;
            return this;
        }

        /** Red words: an action that ends something (quit the game). */
        public Item withDanger() {
            this.danger = true;
            return this;
        }

        boolean isNote() {
            return action == null && stepper == null && value == null && !submenu && !header;
        }
    }

    public interface Listener {
        void onMenuClosed();
    }

    private static final class Page {
        final String title;
        final List<Item> items;
        final int columns;
        /** A page drawn by its own view (focus moves through it) instead of rows. */
        final View content;
        int selected;

        Page(String title, List<Item> items) {
            this(title, items, 1);
        }

        Page(String title, List<Item> items, int columns) {
            this.title = title;
            this.items = items;
            this.columns = columns;
            this.content = null;
        }

        Page(String title, View content) {
            this.title = title;
            this.items = new ArrayList<>();
            this.columns = 1;
            this.content = content;
        }
    }

    private static final class RowViews {
        TextView title;
        TextView value;
        TextView decrease, increase;
        ImageView icon;
        boolean danger;
        /** A value changed with left / right: drawn in the accent off the pill. */
        boolean stepper;
        /** Lit (on the white pill: dark words) or not; -1 before its first colour. */
        int lit = -1;
        android.animation.ValueAnimator fade;
    }

    /** The words on the white pill (dark) and off it (white), console style. */
    private static final int INK = 0xFF111114;
    private static final int INK_SOFT = 0xA6111114;
    private static final int TEXT = 0xEBFFFFFF;
    private static final int TEXT_SOFT = 0x8CFFFFFF;

    private final float d;
    private final int accent;
    private final View scrim;
    /** The floating glass card: base, live frosted game, then the content with its tint. */
    private final FrameLayout card;
    private final ImageView glass;
    private final android.graphics.Matrix glassMatrix = new android.graphics.Matrix();
    private final int[] cardLoc = new int[2];
    private final int[] srcLoc = new int[2];
    private final LinearLayout panel;
    private final TextView titleView;
    private final TextView subtitleView;
    private final TextView statsView;
    /** Live numbers as small tiles (ping, FPS, Mbps, battery), under the subtitle. */
    private final LinearLayout statTiles;
    /** A note beside the card, on the screen's other side ("The game keeps running"). */
    private final TextView asideNote;
    private final TextView pageTitleView;
    private final ScrollView scroll;
    private final FrameLayout listFrame;
    private final View pill;
    private final LinearLayout list;
    private final LinearLayout hints;
    private final List<Page> stack = new ArrayList<>();
    private final List<View> rowViews = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Listener listener;
    private boolean showing;
    private boolean hasBackdrop;
    private String confirmLabel = "Press A again";
    private int pillRetries;

    // Left-stick / D-pad repeat
    private int stickDir;
    private int stickXDir;
    private final Runnable stickRepeat = new Runnable() {
        @Override
        public void run() {
            if (stickDir != 0 && showing) {
                move(stickDir);
                handler.postDelayed(this, 105);
            }
        }
    };

    public StreamMenuView(Context context) {
        super(context);
        d = getResources().getDisplayMetrics().density;
        accent = PocketTheme.accent(context);
        setVisibility(GONE);
        setClickable(true);
        setFocusable(false);

        scrim = new View(context);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xB3000000, 0x73000000, 0x40000000}));
        scrim.setOnClickListener(v -> hide());
        addView(scrim, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        float r = RADIUS_DP * d;
        card = new FrameLayout(context);
        card.setClickable(true);
        GradientDrawable base = new GradientDrawable();
        base.setCornerRadius(r);
        base.setColor(0xF0141418);
        card.setBackground(base);
        card.setClipToOutline(true);
        card.setElevation(28 * d);
        LayoutParams cardLp = new LayoutParams(dp(360), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START);
        cardLp.setMargins(dp(12), dp(12), 0, dp(12));
        addView(card, cardLp);

        // The game itself, frosted, seen through the card (live while the stream runs)
        glass = new ImageView(context);
        glass.setScaleType(ImageView.ScaleType.MATRIX);
        glass.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(glass, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        // Acrylic: the smoky base (the card), a fine grain and a hairline edge
        panel.setBackground(new AcrylicFinish(r, d));
        panel.setPadding(dp(16), dp(20), dp(14), dp(12));
        card.addView(panel, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        titleView = text(18f, 0xFFFFFFFF, true);
        titleView.setTypeface(PocketFonts.semibold());
        titleView.setLetterSpacing(-0.02f);
        titleView.setPadding(dp(6), 0, 0, 0);
        titleView.setSingleLine(true);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        panel.addView(titleView);
        subtitleView = text(11.5f, 0x94FFFFFF, false);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        subtitleView.setPadding(dp(6), dp(2), 0, 0);
        panel.addView(subtitleView);
        statsView = text(10.5f, 0x73FFFFFF, false);
        statsView.setMaxLines(2);
        statsView.setLineSpacing(0, 1.15f);
        statsView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        statsView.setPadding(dp(6), dp(2), 0, 0);
        panel.addView(statsView);

        statTiles = new LinearLayout(context);
        statTiles.setOrientation(LinearLayout.HORIZONTAL);
        statTiles.setVisibility(GONE);
        LinearLayout.LayoutParams tilesLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tilesLp.setMargins(dp(4), dp(12), dp(2), 0);
        panel.addView(statTiles, tilesLp);

        asideNote = text(11.5f, 0xFFFFFFFF, true);
        asideNote.setTypeface(PocketFonts.semibold());
        asideNote.setGravity(Gravity.CENTER_VERTICAL);
        asideNote.setSingleLine(true);
        asideNote.setPadding(dp(12), dp(7), dp(14), dp(7));
        GradientDrawable noteBg = new GradientDrawable();
        noteBg.setColor(0xE6121417);
        noteBg.setStroke(Math.max(1, dp(1)), 0xFF262B32);
        noteBg.setCornerRadius(dp(18));
        asideNote.setBackground(noteBg);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xFF5BE38F);
        dot.setSize(dp(7), dp(7));
        asideNote.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null);
        asideNote.setCompoundDrawablePadding(dp(8));
        asideNote.setVisibility(GONE);
        addView(asideNote, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START));

        // A hairline under the title
        View rule = new View(context);
        rule.setBackgroundColor(0x1FFFFFFF);
        LinearLayout.LayoutParams ruleLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, Math.round(0.6f * d)));
        ruleLp.setMargins(dp(6), dp(14), dp(4), dp(8));
        panel.addView(rule, ruleLp);

        pageTitleView = text(10.5f, 0x99FFFFFF, true);
        pageTitleView.setAllCaps(true);
        pageTitleView.setLetterSpacing(0.12f);
        pageTitleView.setPadding(dp(8), dp(2), 0, dp(6));
        pageTitleView.setVisibility(GONE);
        panel.addView(pageTitleView);

        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFocusable(false);
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        listFrame = new FrameLayout(context);
        listFrame.setClipChildren(false);

        // The lit pill behind the selected row: it glides from row to row. Console style: a
        // white pill with dark words on it (and a short bar in the accent at its start)
        pill = new View(context);
        pill.setBackground(new SelectionPill(d, accent == 0xFFFFFFFF ? 0xFFFFFFFF : accent,
                context.getResources().getConfiguration().getLayoutDirection() == LAYOUT_DIRECTION_RTL));
        pill.setPivotX(0);
        pill.setVisibility(INVISIBLE);
        listFrame.addView(pill, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, dp(8));
        listFrame.addView(list, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scroll.addView(listFrame, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        hints = new LinearLayout(context);
        hints.setOrientation(LinearLayout.HORIZONTAL);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        hints.setPadding(dp(2), dp(8), 0, dp(2));
        panel.addView(hints);
    }

    private static final float RADIUS_DP = 22f;
    private boolean endSide;

    /**
     * Where the card sits: at the end (right) of the screen, like a console's options menu over
     * its home screen, or at the start (the in-stream menu). Width in dp.
     */
    public void setPlacement(boolean atEnd, int widthDp) {
        endSide = atEnd;
        LayoutParams lp = (LayoutParams) card.getLayoutParams();
        if (showing && !stack.isEmpty() && page().content != null) {
            // A view page is open: it keeps its width; this becomes the width to return to
            savedCardWidth = dp(widthDp);
        } else {
            // A new placement replaces any width remembered from an earlier view page
            savedCardWidth = Integer.MIN_VALUE;
            lp.width = dp(widthDp);
        }
        lp.gravity = atEnd ? Gravity.END : Gravity.START;
        lp.setMargins(atEnd ? 0 : dp(10), dp(10), atEnd ? dp(10) : 0, dp(10));
        lp.setMarginStart(atEnd ? 0 : dp(10));
        lp.setMarginEnd(atEnd ? dp(10) : 0);
        card.setLayoutParams(lp);
        placeAsideNote();
    }

    private void placeAsideNote() {
        LayoutParams lp = (LayoutParams) asideNote.getLayoutParams();
        lp.gravity = Gravity.TOP | (endSide ? Gravity.START : Gravity.END);
        lp.topMargin = dp(18);
        lp.setMarginStart(dp(18));
        lp.setMarginEnd(dp(18));
        asideNote.setLayoutParams(lp);
    }

    /** A note beside the card ("The game keeps running behind the menu"), or null for none. */
    public void setAsideNote(String text) {
        asideNote.setText(text);
        asideNote.setVisibility(text == null || text.isEmpty() ? GONE : VISIBLE);
    }

    /**
     * Live numbers under the subtitle, each {value, label} (2 ms / Ping, 120 / FPS...); null
     * removes them. Called again with the same count it only changes the words (no flicker).
     */
    public void setStatTiles(List<String[]> tiles) {
        if (tiles == null || tiles.isEmpty()) {
            statTiles.removeAllViews();
            statTiles.setVisibility(GONE);
            return;
        }
        if (statTiles.getChildCount() != tiles.size()) {
            statTiles.removeAllViews();
            for (int i = 0; i < tiles.size(); i++) {
                LinearLayout tile = new LinearLayout(getContext());
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setPadding(dp(10), dp(7), dp(6), dp(7));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0x17FFFFFF);
                bg.setStroke(Math.max(1, dp(1)), 0x1FFFFFFF);
                bg.setCornerRadius(dp(12));
                tile.setBackground(bg);
                TextView value = text(15.5f, 0xFFFFFFFF, false);
                value.setTypeface(PocketFonts.bold());
                value.setSingleLine(true);
                value.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tile.addView(value);
                TextView label = text(10f, TEXT_SOFT, true);
                label.setSingleLine(true);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                label.setPadding(0, dp(1), 0, 0);
                tile.addView(label);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                lp.setMarginStart(i > 0 ? dp(6) : 0);
                statTiles.addView(tile, lp);
            }
        }
        for (int i = 0; i < tiles.size(); i++) {
            ViewGroup tile = (ViewGroup) statTiles.getChildAt(i);
            String[] t = tiles.get(i);
            ((TextView) tile.getChildAt(0)).setText(t.length > 0 ? t[0] : "");
            ((TextView) tile.getChildAt(1)).setText(t.length > 1 ? t[1] : "");
            tile.setContentDescription((t.length > 1 ? t[1] + ", " : "") + (t.length > 0 ? t[0] : ""));
        }
        statTiles.setVisibility(VISIBLE);
    }

    /** True when the card comes in from the right edge of the screen. */
    private boolean fromRight() {
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        return endSide != rtl;
    }

    /** The grain and hairline edge of the acrylic card. */
    private static final class AcrylicFinish extends android.graphics.drawable.Drawable {
        private final float radius;
        private final android.graphics.Paint grain = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint edge = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();

        AcrylicFinish(float radius, float d) {
            this.radius = radius;
            grain.setShader(LiveGlass.grain());
            grain.setAlpha(100);
            edge.setStyle(android.graphics.Paint.Style.STROKE);
            edge.setStrokeWidth(Math.max(1f, 0.75f * d));
        }

        @Override
        protected void onBoundsChange(@androidx.annotation.NonNull android.graphics.Rect bounds) {
            float inset = edge.getStrokeWidth() / 2f;
            rect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset);
            edge.setShader(new android.graphics.LinearGradient(0, bounds.top, 0, bounds.bottom,
                    new int[]{0x33FFFFFF, 0x17FFFFFF, 0x12FFFFFF}, new float[]{0f, 0.35f, 1f},
                    android.graphics.Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(@androidx.annotation.NonNull android.graphics.Canvas canvas) {
            canvas.drawRoundRect(rect, radius, radius, grain);
            canvas.drawRoundRect(rect, radius, radius, edge);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** The selected row: a soft light fill and a short bar at its start. */
    private static final class SelectionPill extends android.graphics.drawable.Drawable {
        private final float d;
        private final boolean rtl;
        private final android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint bar = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();
        private final android.graphics.RectF barRect = new android.graphics.RectF();

        private final boolean showBar;
        private final android.graphics.Paint sheen = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        SelectionPill(float d, int accent, boolean rtl) {
            this.d = d;
            this.rtl = rtl;
            fill.setColor(0xF5FFFFFF);
            // On a white pill a white bar would vanish: then none
            showBar = (accent & 0x00FFFFFF) != 0x00FFFFFF;
            bar.setColor(accent);
        }

        @Override
        protected void onBoundsChange(@androidx.annotation.NonNull android.graphics.Rect b) {
            // A faint light from the top, like a lit key
            sheen.setShader(new android.graphics.LinearGradient(0, b.top, 0, b.bottom,
                    0x00FFFFFF, 0x14000000, android.graphics.Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(@androidx.annotation.NonNull android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            rect.set(b);
            float r = Math.min(12 * d, b.height() / 2f);
            canvas.drawRoundRect(rect, r, r, fill);
            canvas.drawRoundRect(rect, r, r, sheen);
            if (!showBar) {
                return;
            }
            float h = Math.min(18 * d, b.height() * 0.42f);
            float top = b.centerY() - h / 2f;
            float w = 3.5f * d;
            float inset = 6 * d;
            if (rtl) {
                barRect.set(b.right - inset - w, top, b.right - inset, top + h);
            }
            else {
                barRect.set(b.left + inset, top, b.left + inset + w, top + h);
            }
            canvas.drawRoundRect(barRect, w / 2f, w / 2f, bar);
        }

        @Override
        public void setAlpha(int alpha) {
            fill.setAlpha(Math.round(0xF5 * alpha / 255f));
            sheen.setAlpha(alpha);
            bar.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * The card's own colour under the glass. Screens that already blur what's behind the menu
     * use a lighter one, so the card reads as glass over them.
     */
    public void setBaseColor(int color) {
        GradientDrawable base = new GradientDrawable();
        base.setCornerRadius(RADIUS_DP * d);
        base.setColor(color);
        card.setBackground(base);
    }

    private View headerExtra;

    /** A view shown under the stats line (e.g. live graphs), or null to remove it. */
    public void setHeaderExtra(View view) {
        if (headerExtra == view) {
            return;
        }
        if (headerExtra != null) {
            panel.removeView(headerExtra);
        }
        headerExtra = view;
        if (view != null) {
            if (view.getParent() instanceof ViewGroup) {
                ((ViewGroup) view.getParent()).removeView(view);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(10);
            lp.setMarginEnd(dp(6));
            panel.addView(view, panel.indexOfChild(statsView) + 1, lp);
        }
    }

    public void setConfirmLabel(String label) {
        confirmLabel = label;
    }

    public boolean isShowing() {
        return showing;
    }

    /**
     * The game picture seen through the glass card (a frame from FrostedGlass; call again with
     * each new frame for live glass). source is the view the picture was copied from.
     */
    public void setBackdrop(Bitmap bitmap, View source) {
        if (!showing || bitmap == null || source == null) {
            return;
        }
        // Line the picture up with where the game really is behind the card
        card.getLocationInWindow(cardLoc);
        source.getLocationInWindow(srcLoc);
        glassMatrix.setScale(source.getWidth() / (float) bitmap.getWidth(), source.getHeight() / (float) bitmap.getHeight());
        glassMatrix.postTranslate(srcLoc[0] - cardLoc[0], srcLoc[1] - cardLoc[1]);
        glass.setImageMatrix(glassMatrix);
        boolean first = !hasBackdrop;
        hasBackdrop = true;
        glass.setImageBitmap(bitmap);
        if (first) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                android.graphics.ColorMatrix vibrancy = new android.graphics.ColorMatrix();
                vibrancy.setSaturation(1.35f);
                android.graphics.ColorMatrix dim = new android.graphics.ColorMatrix();
                dim.setScale(0.62f, 0.62f, 0.62f, 1f);
                vibrancy.postConcat(dim);
                float radius = 22 * d;
                glass.setRenderEffect(android.graphics.RenderEffect.createChainEffect(
                        android.graphics.RenderEffect.createColorFilterEffect(new android.graphics.ColorMatrixColorFilter(vibrancy)),
                        android.graphics.RenderEffect.createBlurEffect(radius, radius, android.graphics.Shader.TileMode.CLAMP)));
            }
            else {
                glass.setColorFilter(0x99000000, android.graphics.PorterDuff.Mode.SRC_ATOP);
            }
            glass.setAlpha(0f);
            glass.animate().alpha(1f).setDuration(240).start();
        }
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private boolean animated() {
        return PocketPrefs.animationsEnabled(getContext());
    }

    private TextView text(float sp, int color, boolean medium) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (medium) {
            t.setTypeface(com.limelight.pocket.ui.PocketFonts.medium());
        }
        return t;
    }

    // ---- Showing ------------------------------------------------------------------------

    public void show(String title, String subtitle, String stats, List<Item> root,
                     ConsoleActivity.Hint... hintItems) {
        showPage(title, subtitle, stats, new Page(null, root), hintItems);
    }

    /** The in-game action grid shares the menu's input handling and page stack. */
    public void showGrid(String title, String subtitle, String stats, List<Item> actions,
                         ConsoleActivity.Hint... hintItems) {
        int window = getResources().getConfiguration().screenWidthDp;
        int width = Math.min(540, Math.max(1, window - 24));
        int columns = width >= 440 && getResources().getConfiguration().fontScale < 1.4f ? 4 : 2;
        setPlacement(endSide, width);
        showPage(title, subtitle, stats, new Page(null, actions, columns), hintItems);
    }

    private void showPage(String title, String subtitle, String stats, Page root,
                          ConsoleActivity.Hint... hintItems) {
        titleView.setText(title);
        subtitleView.setText(subtitle);
        subtitleView.setVisibility(subtitle == null || subtitle.isEmpty() ? GONE : VISIBLE);
        statsView.setText(stats);
        statsView.setVisibility(stats == null || stats.isEmpty() ? GONE : VISIBLE);
        ConsoleActivity.fillHintBar(getContext(), hints, hintItems);
        stack.clear();
        stack.add(root);
        boolean wasShowing = showing;
        showing = true;
        if (!wasShowing) {
            glass.animate().cancel();
            glass.setImageDrawable(null);
            hasBackdrop = false;
        }
        render(0);
        PocketSounds.play(getContext(), PocketSounds.OPEN);

        animate().cancel();
        card.animate().cancel();
        scrim.animate().cancel();
        setVisibility(VISIBLE);
        boolean right = fromRight();
        scrim.setBackground(new GradientDrawable(right ? GradientDrawable.Orientation.RIGHT_LEFT
                : GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0x99000000, 0x59000000, 0x33000000}));
        if (animated() && !wasShowing) {
            scrim.setAlpha(0f);
            scrim.animate().alpha(1f).setDuration(180).start();
            if (asideNote.getVisibility() == VISIBLE) {
                asideNote.animate().cancel();
                asideNote.setAlpha(0f);
                asideNote.setTranslationY(-dp(10));
                asideNote.animate().alpha(1f).translationY(0).setStartDelay(140).setDuration(360)
                        .setInterpolator(Spring.SOFT).start();
            }
            card.setTranslationX(right ? dp(48) : -dp(48));
            card.setAlpha(0f);
            card.setScaleX(0.97f);
            card.setScaleY(0.97f);
            card.animate().translationX(0).alpha(1f).scaleX(1f).scaleY(1f).setDuration(460)
                    .setInterpolator(Spring.SOFT).start();
            cascadeHeader();
        }
        else {
            scrim.setAlpha(1f);
            asideNote.animate().cancel();
            asideNote.setAlpha(1f);
            asideNote.setTranslationY(0);
            card.setTranslationX(0);
            card.setAlpha(1f);
            card.setScaleX(1f);
            card.setScaleY(1f);
        }
    }

    /** The graphs and the tiles under the title come in one after another, just after the card. */
    private void cascadeHeader() {
        long delay = 110;
        if (headerExtra != null) {
            slideIn(headerExtra, delay);
            delay += 50;
        }
        if (statTiles.getVisibility() == VISIBLE) {
            for (int i = 0; i < statTiles.getChildCount(); i++) {
                slideIn(statTiles.getChildAt(i), delay);
                delay += 40;
            }
        }
    }

    private void slideIn(View v, long delay) {
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(dp(8));
        v.animate().alpha(1f).translationY(0).setStartDelay(delay).setDuration(340)
                .setInterpolator(Spring.SOFT).start();
    }

    public void hide() {
        if (!showing) {
            return;
        }
        showing = false;
        stickDir = 0;
        stickXDir = 0;
        handler.removeCallbacks(stickRepeat);
        if (animated()) {
            scrim.animate().alpha(0f).setDuration(150).start();
            asideNote.animate().alpha(0f).setStartDelay(0).setDuration(130).start();
            card.animate().translationX(fromRight() ? dp(36) : -dp(36)).alpha(0f).scaleX(0.98f).scaleY(0.98f).setDuration(160)
                    .setInterpolator(PocketUi.EASE)
                    .withEndAction(() -> {
                        setVisibility(GONE);
                        glass.setImageDrawable(null);
                        hasBackdrop = false;
                    }).start();
        }
        else {
            setVisibility(GONE);
            glass.setImageDrawable(null);
            hasBackdrop = false;
        }
        if (listener != null) {
            listener.onMenuClosed();
        }
    }

    // ---- View pages ------------------------------------------------------------------------
    // A page can be a whole view (the Headphones Center) rather than rows. The D-pad and the
    // stick move Android focus through it, A clicks the focused control, B comes back as on any
    // page; touch works as usual. The card widens for it, and narrows again on leaving it.

    /** Shows the menu with a view as its first page. */
    public void showView(String title, String subtitle, View content, ConsoleActivity.Hint... hintItems) {
        showPage(title, subtitle, null, new Page(null, content), hintItems);
    }

    /** Opens a view as a sub page. B comes back. */
    public void pushView(String title, View content) {
        stack.add(new Page(title, content));
        render(1);
    }

    /** True while this view is the visible page. */
    public boolean isCurrentView(View content) {
        return showing && !stack.isEmpty() && content != null && page().content == content;
    }

    /** True while this view is anywhere in the open menu's pages (another page may be on top). */
    public boolean holdsView(View content) {
        if (!showing || content == null) return false;
        for (Page p : stack) {
            if (p.content == content) return true;
        }
        return false;
    }

    /** Goes back one page (a chooser closing itself after a pick). */
    public boolean popPage() {
        return showing && pop();
    }

    /** The width a view page gets: room for two panes on a handheld, within the screen. */
    private int viewPageWidthPx() {
        int screen = getResources().getConfiguration().screenWidthDp;
        return dp(Math.max(300, Math.min(660, screen - 24)));
    }

    private int savedCardWidth = Integer.MIN_VALUE;

    private void fitCard(Page page) {
        LayoutParams lp = (LayoutParams) card.getLayoutParams();
        if (page.content != null) {
            if (savedCardWidth == Integer.MIN_VALUE) savedCardWidth = lp.width;
            lp.width = viewPageWidthPx();
            card.setLayoutParams(lp);
        } else if (savedCardWidth != Integer.MIN_VALUE) {
            lp.width = savedCardWidth;
            savedCardWidth = Integer.MIN_VALUE;
            card.setLayoutParams(lp);
        }
    }

    /** The view page's default control (or its first) takes focus. */
    private static void focusInto(View content) {
        if (content.findFocus() != null) return;
        // Opened by touch: leave touch mode so the page shows where the controller is, as a
        // console does (a tap still works on any control)
        if (content.isInTouchMode()) content.requestFocusFromTouch();
        if (android.os.Build.VERSION.SDK_INT >= 26 && content.restoreDefaultFocus()) return;
        if (content.findFocus() == null) content.requestFocus();
    }

    private static boolean inside(View parent, View v) {
        for (View at = v; at != null; at = at.getParent() instanceof View ? (View) at.getParent() : null) {
            if (at == parent) return true;
        }
        return false;
    }

    /** Moves focus inside a view page; never out of it. */
    private void contentMove(int focusDirection) {
        View content = page().content;
        View focused = content.findFocus();
        if (focused == null) {
            focusInto(content);
            return;
        }
        // Searched inside the page only: views of the screen behind the menu (still focusable,
        // only hidden from accessibility) must never win a nearer-looking match
        View next = content instanceof ViewGroup
                ? android.view.FocusFinder.getInstance().findNextFocus((ViewGroup) content, focused, focusDirection)
                : null;
        if (next != null && next != focused && inside(content, next) && next.requestFocus(focusDirection)) {
            PocketSounds.play(getContext(), PocketSounds.NAV);
        }
    }

    private void contentActivate() {
        View focused = page().content.findFocus();
        if (focused != null && focused.isClickable()) {
            PocketSounds.play(getContext(), PocketSounds.SELECT);
            focused.performClick();
        }
    }

    /** Opens a sub page (Shortcuts, PC commands, ...). B comes back. */
    public void push(String title, List<Item> items) {
        stack.add(new Page(title, items));
        render(1);
    }

    /** Update the requested page only while it is still the visible page. */
    public void replaceCurrentPage(List<Item> original, List<Item> items) {
        if (!showing || page().items != original) return;
        int index = stack.size() - 1;
        stack.set(index, new Page(page().title, items, page().columns));
        render(0);
    }

    /** A page-specific asynchronous observer must never publish into another page. */
    public boolean isCurrentPage(List<Item> items) {
        return showing && !stack.isEmpty() && page().items == items;
    }

    /** Refresh a live panel without restarting the selection or animating the whole list. */
    public boolean refreshLivePage(List<Item> original, List<Item> items) {
        if (!isCurrentPage(original)) return false;
        Page previous = page();
        Page next = new Page(previous.title, items, previous.columns);
        next.selected = -1;
        if (previous.selected >= 0 && previous.selected < previous.items.size()) {
            String label = previous.items.get(previous.selected).title;
            for (int i = 0; i < items.size(); i++) {
                if (!items.get(i).header && label.equals(items.get(i).title)) {
                    next.selected = i;
                    break;
                }
            }
        }
        stack.set(stack.size() - 1, next);
        render(-2);
        return true;
    }

    private boolean pop() {
        if (stack.size() <= 1) {
            return false;
        }
        stack.remove(stack.size() - 1);
        render(-1);
        return true;
    }

    private Page page() {
        return stack.get(stack.size() - 1);
    }

    // ---- Rendering ----------------------------------------------------------------------

    /** direction: 1 = page pushed (slides in from the right), -1 = popped, 0 = fresh. */
    private void render(int direction) {
        Page page = page();
        fitCard(page);
        if (page.content != null) {
            pageTitleView.setText(page.title != null ? "‹  " + page.title : "");
            pageTitleView.setVisibility(page.title != null ? VISIBLE : GONE);
            list.removeAllViews();
            rowViews.clear();
            if (page.content.getParent() instanceof ViewGroup) {
                ((ViewGroup) page.content.getParent()).removeView(page.content);
            }
            list.addView(page.content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            pill.setVisibility(INVISIBLE);
            scroll.scrollTo(0, 0);
            list.post(() -> {
                if (showing && page() == page) focusInto(page.content);
            });
            return;
        }
        // A popped page keeps its row; a new page starts at the top
        if (direction >= 0 || page.selected < 0 || page.selected >= page.items.size()
                || page.items.get(page.selected).header) {
            page.selected = firstSelectable(page);
        }
        for (Item item : page.items) {
            item.armed = false;
        }
        pageTitleView.setText(page.title != null ? "‹  " + page.title : "");
        pageTitleView.setVisibility(page.title != null ? VISIBLE : GONE);

        list.removeAllViews();
        rowViews.clear();
        LinearLayout tiles = null;
        for (int i = 0; i < page.items.size(); i++) {
            Item item = page.items.get(i);
            View row;
            if (page.columns > 1) {
                if (i % page.columns == 0) {
                    tiles = new LinearLayout(getContext());
                    tiles.setWeightSum(page.columns);
                    list.addView(tiles, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
                }
                row = buildTile(item, i);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
                lp.setMargins(dp(3), dp(3), dp(3), dp(3));
                tiles.addView(row, lp);
            } else {
                row = item.header ? buildHeader(item) : buildRow(item, i);
                list.addView(row);
            }
            rowViews.add(row);
        }
        scroll.scrollTo(0, 0);
        pill.setVisibility(INVISIBLE);
        // Place the pill once rows have a size, without sliding from the old page
        pillRetries = 0;
        list.post(() -> { if (showing && page() == page) updateSelection(false, direction == -2); });

        if (animated() && direction != -2) {
            // The rows arrive one after another, from the side the page came from
            listFrame.animate().cancel();
            listFrame.setAlpha(1f);
            listFrame.setTranslationX(0);
            float dx = direction > 0 ? 24 : (direction < 0 ? -24 : -16);
            if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
                dx = -dx;
            }
            PocketMotion.cascade(list, direction == 0 ? 80 : 0, 16, dx, 0, 14);
        }
    }

    private View buildHeader(Item item) {
        TextView h = text(10f, 0x80FFFFFF, true);
        h.setTypeface(PocketFonts.semibold());
        h.setText(item.title);
        h.setAllCaps(true);
        h.setLetterSpacing(0.12f);
        h.setPadding(dp(14), list.getChildCount() == 0 ? 0 : dp(14), 0, dp(6));
        return h;
    }

    private View buildRow(final Item item, final int index) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(44));
        row.setPadding(dp(18), dp(7), dp(14), dp(7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(2);
        row.setLayoutParams(lp);
        row.setClickable(true);
        row.setFocusable(false);
        row.setOnClickListener(v -> {
            Page page = page();
            page.selected = index;
            updateSelection(true, false);
            activate();
        });

        RowViews views = new RowViews();
        views.danger = item.danger;
        views.stepper = item.stepper != null && !item.stepButtons;
        if (item.icon != null) {
            views.icon = new ImageView(getContext());
            views.icon.setImageDrawable(PocketIcons.drawable(item.icon, dp(20), 0xFFFFFFFF));
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(20), dp(20));
            ilp.setMarginEnd(dp(14));
            row.addView(views.icon, ilp);
        }

        boolean note = item.isNote();
        views.title = text(note ? 12f : 14f, 0xFFFFFFFF, !note);
        views.title.setText(item.title);
        if (note) {
            // A plain note (tips, explanations): wrap instead of cutting it off
            views.title.setMaxLines(5);
            views.title.setLineSpacing(0, 1.12f);
            views.title.setAlpha(0.8f);
        }
        else {
            views.title.setSingleLine(true);
        }
        views.title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(views.title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        views.value = text(12.5f, TEXT_SOFT, true);
        views.value.setSingleLine(true);
        if (item.stepButtons) {
            views.decrease = stepButton(item, index, -1);
            views.increase = stepButton(item, index, 1);
            row.addView(views.decrease, new LinearLayout.LayoutParams(dp(44), dp(38)));
        } else {
            views.value.setPadding(dp(10), 0, 0, 0);
        }
        row.addView(views.value);
        if (views.increase != null) row.addView(views.increase, new LinearLayout.LayoutParams(dp(44), dp(38)));
        row.setTag(views);
        refreshRowValue(item, row, false);
        return row;
    }

    private TextView stepButton(Item item, int index, int direction) {
        TextView button = text(16f, 0xFFFFFFFF, true);
        button.setText(direction < 0 ? "−" : "+");
        button.setGravity(Gravity.CENTER);
        button.setContentDescription(getContext().getString(direction < 0 ? com.limelight.R.string.horizon_step_decrease
                : com.limelight.R.string.horizon_step_increase, item.title));
        button.setOnClickListener(v -> {
            page().selected = index;
            stepValue(direction);
        });
        button.setFocusable(false);
        return button;
    }

    private View buildTile(Item item, int index) {
        LinearLayout tile = new LinearLayout(getContext());
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(6), dp(6), dp(6), dp(6));
        tile.setMinimumHeight(dp(66));
        tile.setFocusable(false);
        tile.setContentDescription(item.value == null ? item.title : item.title + ", " + item.value);
        tile.setOnClickListener(v -> {
            page().selected = index;
            updateSelection(false, false);
            activate();
        });
        GradientDrawable surface = new GradientDrawable();
        surface.setCornerRadius(dp(10));
        tile.setBackground(surface);
        RowViews views = new RowViews();
        if (item.icon != null) {
            views.icon = new ImageView(getContext());
            views.icon.setImageDrawable(PocketIcons.drawable(item.icon, dp(22), 0xFFFFFFFF));
            tile.addView(views.icon, new LinearLayout.LayoutParams(dp(22), dp(22)));
        }
        views.title = text(13f, TEXT, true);
        views.title.setText(item.title);
        views.title.setGravity(Gravity.CENTER);
        views.title.setMaxLines(2);
        views.title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tile.addView(views.title);
        views.value = text(10f, TEXT_SOFT, false);
        views.value.setText(item.value);
        views.value.setVisibility(item.value == null ? GONE : VISIBLE);
        views.value.setGravity(Gravity.CENTER);
        tile.addView(views.value);
        tile.setTag(views);
        return tile;
    }

    private void refreshRowValue(Item item, View row, boolean animate) {
        TextView value = ((RowViews) row.getTag()).value;
        String text;
        if (item.armed) {
            text = confirmLabel;
        }
        else if (item.stepper != null && !item.stepButtons) {
            text = "‹  " + (item.value != null ? item.value : "") + "  ›";
        }
        else if (item.submenu) {
            text = item.value != null ? item.value + "  ›" : "›";
        }
        else {
            text = item.value != null ? item.value : "";
        }
        value.setText(text);
        value.setVisibility(text.isEmpty() ? GONE : VISIBLE);
        if (animate && animated()) {
            value.setTranslationX(dp(6));
            value.setAlpha(0.3f);
            value.animate().translationX(0).alpha(1f).setDuration(220).setInterpolator(Spring.POP).start();
        }
    }

    /** Moves the pill to the selected row and recolours rows. */
    private void updateSelection(boolean slide, boolean scrollIntoView) {
        Page page = page();
        View target = null;
        for (int i = 0; i < rowViews.size() && i < page.items.size(); i++) {
            Item item = page.items.get(i);
            if (item.header) {
                continue;
            }
            View row = rowViews.get(i);
            boolean selected = i == page.selected;
            RowViews views = (RowViews) row.getTag();
            if (page.columns > 1) {
                ((GradientDrawable) row.getBackground()).setColor(selected ? 0xFFF5F6F8 : 0x24FFFFFF);
                row.setSelected(selected);
            }
            tint(views, selected, item.armed, page.columns == 1 && slide);
            if (!selected && item.armed) {
                item.armed = false;
                refreshRowValue(item, row, false);
            }
            if (selected) {
                target = row;
            }
        }
        if (page.columns > 1) {
            pill.setVisibility(INVISIBLE);
            if (target != null && scrollIntoView) {
                View group = (View) target.getParent();
                group.requestRectangleOnScreen(new android.graphics.Rect(0, 0, group.getWidth(), group.getHeight()));
            }
            return;
        }
        if (target == null || target.getHeight() == 0) {
            pill.setVisibility(INVISIBLE);
            if (target != null && showing && pillRetries++ < 4) {
                // Not laid out yet: try again after the next layout pass
                list.post(() -> updateSelection(false, false));
            }
            return;
        }
        ViewGroup.LayoutParams lp = pill.getLayoutParams();
        int height = target.getHeight();
        float y = target.getTop();
        boolean wasVisible = pill.getVisibility() == VISIBLE;
        pill.setVisibility(VISIBLE);
        pill.animate().cancel();
        if (slide && wasVisible && animated()) {
            if (lp.height != height) {
                lp.height = height;
                pill.setLayoutParams(lp);
            }
            pill.animate().translationY(y).setDuration(260).setInterpolator(Spring.SOFT).start();
            // A soft "press" so the move reads as physical
            pill.setScaleX(0.985f);
            pill.animate().scaleX(1f).setDuration(260).setInterpolator(Spring.POP).start();
        }
        else {
            lp.height = height;
            pill.setLayoutParams(lp);
            pill.setTranslationY(y);
            if (animated() && !wasVisible) {
                pill.setAlpha(0f);
                pill.animate().alpha(1f).setDuration(160).start();
            }
        }
        if (scrollIntoView) {
            final View row = target;
            row.post(() -> {
                int top = row.getTop() - dp(44);
                int bottom = row.getBottom() + dp(44) - scroll.getHeight();
                if (top < scroll.getScrollY()) {
                    scroll.smoothScrollTo(0, Math.max(0, top));
                }
                else if (bottom > scroll.getScrollY()) {
                    scroll.smoothScrollTo(0, bottom);
                }
            });
        }
    }

    /** A row's words and icon: dark on the white pill, white off it (a short crossfade). */
    private void tint(final RowViews v, boolean selected, final boolean armed, boolean animate) {
        int want = selected ? 1 : 0;
        final int title = v.danger ? (selected ? 0xFFC62828 : 0xFFFF9A8A) : (selected ? INK : TEXT);
        final int value = armed ? (selected ? 0xFFC62828 : 0xFFFF8A80) : (selected ? INK_SOFT
                : v.stepper ? stepInk() : TEXT_SOFT);
        final int icon = v.danger ? (selected ? 0xFFC62828 : 0xFFFF9A8A) : (selected ? INK : 0xCCFFFFFF);
        if (v.fade != null) {
            v.fade.cancel();
            v.fade = null;
        }
        if (v.lit == want || v.lit < 0 || !animate || !animated()) {
            v.lit = want;
            v.title.setTextColor(title);
            tintValues(v, value);
            if (v.icon != null) {
                v.icon.setColorFilter(icon, PorterDuff.Mode.SRC_IN);
            }
            return;
        }
        v.lit = want;
        final int t0 = v.title.getCurrentTextColor();
        final int v0 = v.value.getCurrentTextColor();
        final int i0 = v.danger ? (selected ? 0xFFFF9A8A : 0xFFC62828) : (selected ? 0xCCFFFFFF : INK);
        final android.animation.ArgbEvaluator argb = new android.animation.ArgbEvaluator();
        v.fade = android.animation.ValueAnimator.ofFloat(0f, 1f);
        // The pill reaches the row a moment after it starts: the words turn as it arrives
        v.fade.setStartDelay(selected ? 60 : 0);
        v.fade.setDuration(selected ? 180 : 140);
        v.fade.addUpdateListener(a -> {
            float f = a.getAnimatedFraction();
            v.title.setTextColor((int) argb.evaluate(f, t0, title));
            tintValues(v, (int) argb.evaluate(f, v0, value));
            if (v.icon != null) {
                v.icon.setColorFilter((int) argb.evaluate(f, i0, icon), PorterDuff.Mode.SRC_IN);
            }
        });
        v.fade.start();
    }

    /** A value changed with left / right, off the pill: the accent (white stays a soft white). */
    private int stepInk() {
        return (accent & 0x00FFFFFF) == 0x00FFFFFF ? TEXT_SOFT : (accent & 0x00FFFFFF) | 0xE6000000;
    }

    private static void tintValues(RowViews views, int color) {
        views.value.setTextColor(color);
        if (views.decrease != null) {
            views.decrease.setTextColor(color);
            views.increase.setTextColor(color);
        }
    }

    private static int firstSelectable(Page page) {
        for (int i = 0; i < page.items.size(); i++) {
            if (!page.items.get(i).header) {
                return i;
            }
        }
        return -1;
    }

    // ---- Input --------------------------------------------------------------------------

    private void move(int direction) {
        Page page = page();
        if (page.content != null) {
            contentMove(direction > 0 ? View.FOCUS_DOWN : View.FOCUS_UP);
            return;
        }
        if (page.columns > 1) {
            moveTile(0, direction);
            return;
        }
        int n = page.items.size();
        if (n == 0) {
            return;
        }
        int i = page.selected;
        for (int tries = 0; tries < n; tries++) {
            i = (i + direction + n) % n;
            if (!page.items.get(i).header) {
                break;
            }
        }
        if (i != page.selected) {
            page.selected = i;
            PocketUi.tick(getContext());
            updateSelection(true, true);
        }
    }

    private void moveTile(int horizontal, int vertical) {
        Page page = page();
        int index = page.selected;
        if (index < 0) return;
        int column = index % page.columns + horizontal;
        int row = index / page.columns + vertical;
        int target = row * page.columns + column;
        if (column < 0 || column >= page.columns || row < 0 || target >= page.items.size()) return;
        page.selected = target;
        PocketUi.tick(getContext());
        updateSelection(false, true);
    }

    private void horizontal(int direction) {
        if (page().content != null) {
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            contentMove((direction > 0) != rtl ? View.FOCUS_RIGHT : View.FOCUS_LEFT);
            return;
        }
        if (page().columns > 1) moveTile(direction, 0);
        else stepValue(direction);
    }

    private void jumpSection(int direction) {
        if (page().content != null) return;
        Page page = page();
        int n = page.items.size();
        int i = page.selected;
        for (int step = 0; step < n; step++) {
            i += direction;
            if (i < 0 || i >= n) {
                return;
            }
            if (page.items.get(i).header) {
                int target = i + 1;
                if (direction < 0) {
                    int j = i - 1;
                    while (j >= 0 && !page.items.get(j).header) {
                        j--;
                    }
                    target = j + 1;
                }
                if (target >= 0 && target < n && !page.items.get(target).header) {
                    page.selected = target;
                    PocketUi.tick(getContext());
                    updateSelection(true, true);
                }
                return;
            }
        }
    }

    private void stepValue(int direction) {
        Page page = page();
        if (page.selected < 0) {
            return;
        }
        Item item = page.items.get(page.selected);
        if (item.stepper == null) {
            return;
        }
        runStep(item, item.stepper, direction);
    }

    private void runStep(Item item, ValueStepper stepper, int direction) {
        Page page = page();
        String before = item.value;
        item.value = stepper.step(direction);
        refreshRowValue(item, rowViews.get(page.selected), true);
        updateSelection(false, false);
        String on = getContext().getString(com.limelight.R.string.pocket_on);
        String off = getContext().getString(com.limelight.R.string.pocket_off);
        if (on.equals(item.value) && !on.equals(before)) {
            PocketSounds.play(getContext(), PocketSounds.TOGGLE_ON);
        }
        else if (off.equals(item.value) && !off.equals(before)) {
            PocketSounds.play(getContext(), PocketSounds.TOGGLE_OFF);
        }
        else {
            PocketUi.tick(getContext());
        }
    }

    private void activate() {
        Page page = page();
        if (page.content != null) {
            contentActivate();
            return;
        }
        if (page.selected < 0) {
            return;
        }
        Item item = page.items.get(page.selected);
        if (item.press != null) {
            runStep(item, item.press, 0);
            return;
        }
        if (item.stepper != null) {
            stepValue(1);
            return;
        }
        if (item.confirm && !item.armed) {
            item.armed = true;
            refreshRowValue(item, rowViews.get(page.selected), true);
            updateSelection(false, false);
            PocketSounds.play(getContext(), PocketSounds.SELECT);
            return;
        }
        if (item.action == null && item.keepOpen) {
            // An info row (connection test, notes): nothing to do
            return;
        }
        PocketSounds.play(getContext(), PocketSounds.SELECT);
        Object tag = rowViews.get(page.selected).getTag();
        if (tag instanceof RowViews && ((RowViews) tag).icon != null) {
            PocketMotion.pop(((RowViews) tag).icon, 0.7f);
        }
        if (animated()) {
            pill.animate().scaleX(0.97f).setDuration(70).withEndAction(() ->
                    pill.animate().scaleX(1f).setDuration(220).setInterpolator(Spring.POP).start()).start();
        }
        if (!item.keepOpen) {
            hide();
        }
        if (item.action != null) {
            item.action.run();
        }
    }

    private void back() {
        PocketSounds.play(getContext(), stack.size() > 1 ? PocketSounds.BACK : PocketSounds.CLOSE);
        if (!pop()) {
            hide();
        }
    }

    /** All keys go here while the menu is open. Always consumes. */
    public boolean handleKey(KeyEvent event) {
        int keyCode = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (down && event.getRepeatCount() == 0) {
            ConsoleActivity.pulseHint(hints, keyCode);
        }
        if (!down) {
            return true;
        }
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                move(-1);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                move(1);
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                horizontal(rtl ? 1 : -1);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                horizontal(rtl ? -1 : 1);
                break;
            case KeyEvent.KEYCODE_BUTTON_L1:
                jumpSection(-1);
                break;
            case KeyEvent.KEYCODE_BUTTON_R1:
                jumpSection(1);
                break;
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
                if (event.getRepeatCount() == 0) {
                    activate();
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
                if (event.getRepeatCount() == 0) {
                    back();
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_START:
            case KeyEvent.KEYCODE_MENU:
                if (event.getRepeatCount() == 0) {
                    PocketSounds.play(getContext(), PocketSounds.CLOSE);
                    hide();
                }
                break;
            default:
                break;
        }
        return true;
    }

    /** Left stick / hat (y down positive). Up/down move with auto-repeat; left/right change values. */
    public void onStick(float x, float y) {
        if (!showing) {
            return;
        }
        int xDir = x > 0.6f ? 1 : (x < -0.6f ? -1 : 0);
        if (xDir != stickXDir) {
            stickXDir = xDir;
            if (xDir != 0 && Math.abs(x) > Math.abs(y)) {
                boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                horizontal(rtl ? -xDir : xDir);
            }
        }
        if (Math.abs(x) > Math.abs(y) && Math.abs(x) > 0.6f) {
            y = 0;
        }
        int dir = 0;
        if (y > 0.6f) {
            dir = 1;
        }
        else if (y < -0.6f) {
            dir = -1;
        }
        if (dir != stickDir) {
            stickDir = dir;
            handler.removeCallbacks(stickRepeat);
            if (dir != 0) {
                move(dir);
                handler.postDelayed(stickRepeat, 380);
            }
        }
    }
}
