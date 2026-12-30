package com.limelight.pocket.ui;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.drawable.GradientDrawable;
import android.os.BatteryManager;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ConsoleActivity;
import com.limelight.pocket.PocketPrefs;

import java.util.ArrayList;
import java.util.List;

/**
 * Your PCs: every PC as a big card (its state, how it is reached, what it plays), then Add a PC;
 * under them three facts about the focused one (connection, the stream it will get, waking it).
 * Opened with X from the start screen. A opens the PC's games, Y its options, X adds a PC, B
 * goes back.
 */
public class PcsScreen extends FrameLayout {

    /** One PC as the screen shows it. */
    public static final class Pc {
        public final String uuid;
        public final String name;
        public final String state;
        /** The state's dot: online, asleep, offline... */
        public final int dot;
        public final String line1;
        public final String line2;
        public final String connection;
        public final String wake;

        public Pc(String uuid, String name, String state, int dot, String line1, String line2,
                  String connection, String wake) {
            this.uuid = uuid;
            this.name = name;
            this.state = state;
            this.dot = dot;
            this.line1 = line1;
            this.line2 = line2;
            this.connection = connection;
            this.wake = wake;
        }

        boolean sameAs(Pc o) {
            return o != null && TextUtils.equals(uuid, o.uuid) && TextUtils.equals(name, o.name)
                    && TextUtils.equals(state, o.state) && dot == o.dot && TextUtils.equals(line1, o.line1)
                    && TextUtils.equals(line2, o.line2) && TextUtils.equals(connection, o.connection)
                    && TextUtils.equals(wake, o.wake);
        }
    }

    public interface Listener {
        void onPcOpen(int index, View card);

        void onPcOptions(int index, View card);

        void onAddPc();
    }

    public static final int DOT_ONLINE = 0xFF5BE38F;
    public static final int DOT_ASLEEP = 0xFFFFC978;
    public static final int DOT_OFFLINE = 0xFF6B737D;

    private static final float CARD_W = 158f;
    private static final float CARD_H = 186f;
    private static final float FOCUS_SCALE = 1.08f;

    private final float d;
    private final Skin skin;
    private final Listener listener;
    private final TextView summary;
    private final TextView battery;
    private final TextView clock;
    private final HorizontalScrollView scroller;
    private final LinearLayout row;
    private final TextView[] factValues = new TextView[3];
    private final TextView[] factLabels = new TextView[3];
    private final LinearLayout factRow;
    private final LinearLayout hints;
    private final List<Pc> pcs = new ArrayList<>();
    private String stream;
    private int focused = -1;
    private boolean showing;
    private boolean quietFocus;
    /** Which hints are up: a PC's (false) or the Add card's (true); null before the first. */
    private Boolean hintsForAdd;

    public PcsScreen(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        d = getResources().getDisplayMetrics().density;
        skin = Skin.of(context);
        setBackgroundColor(skin.bg);
        setClickable(true);
        setVisibility(GONE);

        // The same moving backdrop as every other screen
        addView(new AuroraView(context), new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(0, dp(14), 0, dp(8));
        addView(column, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Your PCs · 3 PCs · 1 online ..................................... 86%  21:40
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(30), 0, dp(24), 0);
        column.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));
        TextView title = text(21, 0xFFFFFFFF, PocketFonts.bold());
        title.setText(context.getString(R.string.pocket_my_pcs));
        title.setLetterSpacing(-0.015f);
        header.addView(title);
        summary = text(12, skin.soft, null);
        summary.setPadding(dp(10), dp(3), 0, 0);
        header.addView(summary);
        header.addView(new Space(context), new LinearLayout.LayoutParams(0, 1, 1f));
        battery = text(12, skin.text, PocketFonts.semibold());
        header.addView(battery);
        clock = text(12.5f, skin.text, PocketFonts.semibold());
        clock.setPadding(dp(12), 0, 0, 0);
        header.addView(clock);

        // The cards: room around them for the focused one to grow
        scroller = new HorizontalScrollView(context);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOverScrollMode(OVER_SCROLL_NEVER);
        scroller.setClipChildren(false);
        scroller.setClipToPadding(false);
        scroller.setFillViewport(false);
        scroller.setFocusable(false);
        row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setPadding(dp(24), dp(14), dp(40), dp(14));
        scroller.addView(row, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        scrollLp.topMargin = dp(10);
        column.addView(scroller, scrollLp);

        // Connection · Stream · Wake, for the focused PC
        factRow = new LinearLayout(context);
        factRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams factsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        factsLp.setMargins(dp(30), dp(6), dp(30), 0);
        column.addView(factRow, factsLp);
        int[] labels = {R.string.pocket_pcs_fact_connection, R.string.pocket_pcs_fact_stream, R.string.pocket_pcs_fact_wake};
        for (int i = 0; i < 3; i++) {
            LinearLayout tile = new LinearLayout(context);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(dp(12), dp(9), dp(10), dp(9));
            tile.setBackground(skin.cardFace(context, 14));
            factLabels[i] = text(9.5f, skin.soft, PocketFonts.bold());
            factLabels[i].setAllCaps(true);
            factLabels[i].setLetterSpacing(0.1f);
            factLabels[i].setText(context.getString(labels[i]));
            tile.addView(factLabels[i]);
            factValues[i] = text(12, skin.text, PocketFonts.semibold());
            factValues[i].setMaxLines(2);
            factValues[i].setEllipsize(TextUtils.TruncateAt.END);
            factValues[i].setPadding(0, dp(4), 0, 0);
            tile.addView(factValues[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lp.setMarginStart(i > 0 ? dp(10) : 0);
            factRow.addView(tile, lp);
        }

        column.addView(new Space(context), new LinearLayout.LayoutParams(1, 0, 1f));
        hints = ConsoleScreen.hintBar(context);
        // (this screen lies over the home screen, which has hints of its own)
        hints.setId(View.NO_ID);
        hints.setTag(null);
        LiveGlass.attach(hints, null, LiveGlass.STYLE_PILL);
        LinearLayout.LayoutParams hintsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hintsLp.gravity = Gravity.END;
        hintsLp.setMarginEnd(dp(18));
        column.addView(hints, hintsLp);
    }

    public boolean isShowing() {
        return showing;
    }

    /** The focused card: a PC (0...), the Add card (pcs count), or -1. */
    /** What a stream from here will be, in a few words: 1080p · 120 FPS · HEVC · 80 Mbps · HDR. */
    public static String streamWords(int height, float fps, int bitrateKbps, String codec, boolean hdr) {
        List<String> out = new ArrayList<>();
        if (height > 0) {
            out.add(height + "p");
        }
        if (fps > 0) {
            out.add(Math.round(fps) + " FPS");
        }
        if (codec != null && codec.startsWith("FORCE_")) {
            String c = codec.substring("FORCE_".length());
            out.add("H264".equals(c) ? "H.264" : c);
        }
        if (bitrateKbps > 0) {
            float mbps = bitrateKbps / 1000f;
            out.add((mbps >= 10 || mbps == Math.round(mbps) ? String.valueOf(Math.round(mbps))
                    : String.format(java.util.Locale.ROOT, "%.1f", mbps)) + " Mbps");
        }
        if (hdr) {
            out.add("HDR");
        }
        return android.text.TextUtils.join("  \u00b7  ", out);
    }

    public int focusedIndex() {
        return focused;
    }

    /** Shows the PCs, the given one focused. stream: what a stream will be (1080p · 120 FPS...). */
    public void show(List<Pc> list, int focus, String streamLine) {
        stream = streamLine;
        boolean was = showing;
        showing = true;
        setVisibility(VISIBLE);
        rebuild(list);
        refreshStatus();
        int target = Math.max(0, Math.min(focus, pcs.size()));
        quietFocus = true;
        View card = row.getChildAt(target);
        if (card != null) {
            card.requestFocus();
        }
        quietFocus = false;
        showFacts(target, false);
        if (!was && PocketPrefs.animationsEnabled(getContext())) {
            animate().cancel();
            setAlpha(0f);
            animate().alpha(1f).setDuration(200).setInterpolator(PocketUi.EASE).start();
            // The cards come in one after another, then the facts
            PocketMotion.cascade(row, 40, 45, 18, 0, 8);
            factRow.setAlpha(0f);
            factRow.setTranslationY(dp(8));
            factRow.animate().alpha(1f).translationY(0).setStartDelay(200).setDuration(320)
                    .setInterpolator(Spring.SOFT).start();
        }
        else {
            setAlpha(1f);
            factRow.setAlpha(1f);
            factRow.setTranslationY(0);
        }
    }

    /** New states (a PC woke, went away, was added): the cards change in place, focus stays. */
    public void update(List<Pc> list, String streamLine) {
        if (!showing) {
            return;
        }
        stream = streamLine;
        int keep = focused;
        boolean addFocused = keep >= pcs.size();
        boolean sameShape = list.size() == pcs.size();
        for (int i = 0; sameShape && i < list.size(); i++) {
            sameShape = TextUtils.equals(list.get(i).uuid, pcs.get(i).uuid);
        }
        if (sameShape) {
            for (int i = 0; i < list.size(); i++) {
                if (!list.get(i).sameAs(pcs.get(i))) {
                    pcs.set(i, list.get(i));
                    bindCard(row.getChildAt(i), list.get(i));
                }
            }
        }
        else {
            String keepUuid = !addFocused && keep >= 0 ? pcs.get(keep).uuid : null;
            rebuild(list);
            // The same PC if it is still there, else the nearest one (Add stays Add)
            int target = addFocused || pcs.isEmpty() ? pcs.size() : Math.max(0, Math.min(keep, pcs.size() - 1));
            for (int i = 0; keepUuid != null && i < pcs.size(); i++) {
                if (keepUuid.equals(pcs.get(i).uuid)) {
                    target = i;
                    break;
                }
            }
            quietFocus = true;
            View card = row.getChildAt(target);
            if (card != null) {
                card.requestFocus();
            }
            quietFocus = false;
        }
        refreshStatus();
        showFacts(focused, false);
    }

    public void hide() {
        if (!showing) {
            return;
        }
        showing = false;
        if (PocketPrefs.animationsEnabled(getContext())) {
            animate().cancel();
            animate().alpha(0f).setDuration(160).setInterpolator(PocketUi.EASE)
                    .withEndAction(() -> {
                        if (!showing) {
                            setVisibility(GONE);
                        }
                    }).start();
        }
        else {
            setVisibility(GONE);
        }
    }

    private void rebuild(List<Pc> list) {
        pcs.clear();
        pcs.addAll(list);
        row.removeAllViews();
        focused = -1;
        for (int i = 0; i < pcs.size(); i++) {
            View card = buildCard(i);
            bindCard(card, pcs.get(i));
            row.addView(card, cardLp());
        }
        row.addView(buildAddCard(pcs.size()), cardLp());
        String count = getResources().getQuantityString(R.plurals.pocket_pcs_count, pcs.size(), pcs.size());
        int online = 0;
        for (Pc pc : pcs) {
            if (pc.dot == DOT_ONLINE) {
                online++;
            }
        }
        summary.setText(pcs.isEmpty() ? "" : getContext().getString(R.string.pocket_pcs_summary, count, online));
    }

    private LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(CARD_W) + dp(8), dp(CARD_H) + dp(8));
        lp.setMarginEnd(dp(12));
        return lp;
    }

    /** A card in a frame: the frame is what takes focus; its ring shows around the card. */
    private FrameLayout frame(final int index) {
        final FrameLayout frame = new FrameLayout(getContext());
        frame.setFocusable(true);
        frame.setClickable(true);
        frame.setClipChildren(false);
        frame.setPadding(dp(4), dp(4), dp(4), dp(4));
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            frame.setDefaultFocusHighlightEnabled(false);
        }
        final Skin.Ring ring = skin.ring(getContext(), 21);
        ring.setAlpha(0);
        frame.setBackground(ring);
        frame.setOnFocusChangeListener((v, has) -> {
            float s = has ? FOCUS_SCALE : 1f;
            boolean motion = PocketPrefs.animationsEnabled(getContext());
            if (motion) {
                v.animate().scaleX(s).scaleY(s).setDuration(has ? 300 : 200)
                        .setInterpolator(has ? Spring.POP : PocketUi.EASE).start();
                android.animation.ValueAnimator fade = android.animation.ValueAnimator.ofInt(ring.getAlpha(), has ? 255 : 0);
                fade.setDuration(has ? 180 : 120);
                fade.addUpdateListener(a -> ring.setAlpha((int) a.getAnimatedValue()));
                fade.start();
            }
            else {
                v.setScaleX(s);
                v.setScaleY(s);
                ring.setAlpha(has ? 255 : 0);
            }
            if (has) {
                boolean moved = focused != index && focused >= 0;
                showFacts(index, moved);
                if (moved && !quietFocus) {
                    PocketUi.tick(getContext());
                }
            }
        });
        frame.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BUTTON_Y || keyCode == KeyEvent.KEYCODE_MENU) {
                if (event.getAction() == KeyEvent.ACTION_UP && index < pcs.size()) {
                    listener.onPcOptions(index, v);
                }
                return true;
            }
            return false;
        });
        frame.setOnLongClickListener(v -> {
            if (index < pcs.size()) {
                listener.onPcOptions(index, v);
            }
            return true;
        });
        return frame;
    }

    private View buildCard(final int index) {
        FrameLayout frame = frame(index);
        frame.setOnClickListener(v -> {
            PocketMotion.pop(v, 0.96f);
            listener.onPcOpen(index, v);
        });
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(13), dp(13), dp(13));
        card.setBackground(skin.cardFace(getContext(), 17));
        frame.addView(card, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        ImageView icon = new ImageView(getContext());
        icon.setTag("icon");
        icon.setPadding(dp(8), dp(8), dp(8), dp(8));
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        top.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));
        top.addView(new Space(getContext()), new LinearLayout.LayoutParams(0, 1, 1f));
        TextView chip = text(10, skin.text, PocketFonts.bold());
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(8), dp(3), dp(9), dp(3));
        chip.setCompoundDrawablePadding(dp(6));
        chip.setBackground(skin.tileFace(getContext(), 10));
        chip.setTag("chip");
        top.addView(chip);

        card.addView(new Space(getContext()), new LinearLayout.LayoutParams(1, 0, 1f));
        TextView name = text(16, 0xFFFFFFFF, PocketFonts.bold());
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setLetterSpacing(-0.01f);
        name.setTag("name");
        card.addView(name);
        TextView line1 = text(11.5f, 0xC7FFFFFF, null);
        line1.setMaxLines(2);
        line1.setEllipsize(TextUtils.TruncateAt.END);
        line1.setPadding(0, dp(5), 0, 0);
        line1.setTag("line1");
        card.addView(line1);
        TextView line2 = text(11.5f, skin.soft, null);
        line2.setSingleLine(true);
        line2.setEllipsize(TextUtils.TruncateAt.END);
        line2.setPadding(0, dp(3), 0, 0);
        line2.setTag("line2");
        card.addView(line2);
        return frame;
    }

    private void bindCard(View frame, Pc pc) {
        if (frame == null) {
            return;
        }
        // On and ready: the PC's icon is lit in both colours; asleep or away it's a quiet tile
        ImageView icon = frame.findViewWithTag("icon");
        boolean ready = pc.dot == DOT_ONLINE;
        icon.setBackground(ready ? skin.accentFace(getContext(), 12) : skin.tileFace(getContext(), 12));
        icon.setImageDrawable(PocketIcons.drawable("DESKTOP", dp(22), ready ? skin.onAccent : 0xC7FFFFFF));
        TextView chip = frame.findViewWithTag("chip");
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(pc.dot);
        dot.setSize(dp(7), dp(7));
        chip.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null);
        chip.setText(pc.state);
        ((TextView) frame.findViewWithTag("name")).setText(pc.name);
        TextView line1 = frame.findViewWithTag("line1");
        line1.setText(pc.line1);
        line1.setVisibility(TextUtils.isEmpty(pc.line1) ? GONE : VISIBLE);
        TextView line2 = frame.findViewWithTag("line2");
        line2.setText(pc.line2);
        line2.setVisibility(TextUtils.isEmpty(pc.line2) ? GONE : VISIBLE);
        StringBuilder said = new StringBuilder(pc.name).append(", ").append(pc.state);
        if (!TextUtils.isEmpty(pc.line1)) {
            said.append(", ").append(pc.line1);
        }
        if (!TextUtils.isEmpty(pc.line2)) {
            said.append(", ").append(pc.line2);
        }
        frame.setContentDescription(said);
    }

    private View buildAddCard(int index) {
        FrameLayout frame = frame(index);
        frame.setOnClickListener(v -> {
            PocketMotion.pop(v, 0.96f);
            listener.onAddPc();
        });
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x00000000);
        bg.setStroke(Math.max(1, Math.round(1.5f * d)), Skin.withAlpha(skin.accent, 0x8C), dp(6), dp(5));
        bg.setCornerRadius(skin.corner(17) * d);
        card.setBackground(bg);
        frame.addView(card, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView plus = text(28, skin.accent, PocketFonts.regular());
        plus.setText("+");
        plus.setGravity(Gravity.CENTER);
        plus.setIncludeFontPadding(false);
        card.addView(plus);
        TextView label = text(14, skin.text, PocketFonts.bold());
        label.setText(getContext().getString(R.string.pocket_pcs_add));
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, dp(8), 0, 0);
        card.addView(label);
        TextView sub = text(11, skin.soft, null);
        sub.setText(getContext().getString(R.string.pocket_pcs_add_sub));
        sub.setGravity(Gravity.CENTER);
        sub.setLineSpacing(0, 1.15f);
        sub.setPadding(0, dp(6), 0, 0);
        card.addView(sub);
        frame.setContentDescription(label.getText() + ", " + sub.getText());
        return frame;
    }

    /** The facts and the hints follow the focused card (a quick crossfade when it moved). */
    private void showFacts(int index, boolean moved) {
        focused = index;
        Context c = getContext();
        String[] values;
        if (index >= 0 && index < pcs.size()) {
            Pc pc = pcs.get(index);
            values = new String[]{pc.connection, stream, pc.wake};
            if (!Boolean.FALSE.equals(hintsForAdd)) ConsoleActivity.fillHintBar(c, hints,
                    ConsoleActivity.hintA(c, R.string.pocket_pcs_hint_games),
                    ConsoleActivity.hintY(c, R.string.pocket_hint_options),
                    ConsoleActivity.hintX(c, R.string.pocket_pcs_add),
                    ConsoleActivity.hintB(c, R.string.pocket_hint_back));
            hintsForAdd = false;
        }
        else {
            values = new String[]{c.getString(R.string.pocket_pcs_add_connection), stream,
                    c.getString(R.string.pocket_pcs_add_wake)};
            if (!Boolean.TRUE.equals(hintsForAdd)) ConsoleActivity.fillHintBar(c, hints,
                    ConsoleActivity.hintA(c, R.string.pocket_pcs_add),
                    ConsoleActivity.hintB(c, R.string.pocket_hint_back));
            hintsForAdd = true;
        }
        for (int i = 0; i < 3; i++) {
            String v = values[i] == null || values[i].isEmpty() ? "\u2013" : values[i];
            if (moved && PocketPrefs.animationsEnabled(c) && !v.contentEquals(factValues[i].getText())) {
                factValues[i].animate().cancel();
                factValues[i].setAlpha(0.25f);
                factValues[i].setTranslationY(dp(3));
                factValues[i].animate().alpha(1f).translationY(0).setDuration(200)
                        .setInterpolator(PocketUi.EASE).start();
            }
            factValues[i].setText(v);
        }
    }

    /** The handheld's battery and clock in the corner (its status bar is hidden). */
    public void refreshStatus() {
        Intent b = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        String pct = "";
        if (b != null) {
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level >= 0 && scale > 0) {
                pct = Math.round(level * 100f / scale) + "%";
                if (b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0) {
                    pct = "\u26A1" + pct;
                }
            }
        }
        battery.setText(pct);
        clock.setText(android.text.format.DateFormat.getTimeFormat(getContext()).format(new java.util.Date()));
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    private TextView text(float sp, int color, android.graphics.Typeface face) {
        TextView t = new TextView(getContext());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (face != null) {
            t.setTypeface(face);
        }
        return t;
    }
}
