package com.limelight.pocket.ui;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.pocket.ConsoleActivity;
import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.PocketSounds;

import java.util.List;

/**
 * How the libraries are laid out: a carousel under the hero (the default), a grid of covers
 * (like a console's library page) or a list (XMB, the cross media bar of the handhelds of old:
 * an icon and a name per line, the one you're on in the middle), both beside a pane that tells
 * about the game (see {@link GamePane}); and the cards' shape: covers, wide capsules
 * (SteamGridDB's 920x430) or square icons (SteamGridDB's icons).
 */
public final class LibraryLayout {
    private LibraryLayout() {}

    public static final String MODE_CAROUSEL = "carousel";
    public static final String MODE_GRID = "grid";
    public static final String MODE_XMB = "xmb";
    public static final String[] MODES = {MODE_CAROUSEL, MODE_GRID, MODE_XMB};

    public static final String STYLE_COVER = "cover";
    public static final String STYLE_WIDE = "wide";
    public static final String STYLE_ICON = "icon";
    public static final String[] STYLES = {STYLE_COVER, STYLE_WIDE, STYLE_ICON};

    private static final String LABEL_TAG = "pocket_xmb_label";

    public static String viewMode(Context c) {
        return PocketPrefs.viewMode(c);
    }

    public static String cardStyle(Context c) {
        // The list always shows icons
        return MODE_XMB.equals(viewMode(c)) ? STYLE_ICON : PocketPrefs.cardStyle(c);
    }

    /** True when the library has no hero above it (grid, list): UP and DOWN move in the library. */
    public static boolean isVertical(Context c) {
        String m = viewMode(c);
        return MODE_GRID.equals(m) || MODE_XMB.equals(m);
    }

    /** Empty room round each card in a grid (dp): where the chosen one grows and its ring sits. */
    private static final float GRID_ROOM_DP = 6f;

    /** The same for every layout: a shelf's neighbours step aside, a list has names beside it. */
    static float framePaddingDp(Context c) {
        String mode = viewMode(c);
        return MODE_GRID.equals(mode) ? GRID_ROOM_DP : MODE_XMB.equals(mode) ? 9f : 14f;
    }

    /** A card's width over its height. */
    private static float shape(String style) {
        return STYLE_WIDE.equals(style) ? 2.14f : STYLE_ICON.equals(style) ? 1f : 108f / 162f;
    }

    /** A card's width in this screen's grid (dp): its columns share the space evenly. 0: no grid yet. */
    private static float gridCard(Context c) {
        for (Context x = c; x instanceof ContextWrapper; x = ((ContextWrapper) x).getBaseContext()) {
            if (x instanceof Activity) {
                Object w = ((Activity) x).getWindow().getDecorView().getTag(R.id.pocket_grid_card);
                return w instanceof Float ? (Float) w : 0f;
            }
        }
        return 0f;
    }

    public static float cardWidthDp(Context c) {
        String mode = viewMode(c);
        String style = cardStyle(c);
        if (MODE_GRID.equals(mode)) {
            float w = gridCard(c);
            return w > 0f ? w : STYLE_WIDE.equals(style) ? 214f : STYLE_ICON.equals(style) ? 90f : 108f;
        }
        if (STYLE_WIDE.equals(style)) {
            return 214f;
        }
        return STYLE_ICON.equals(style) ? (MODE_XMB.equals(mode) ? 64f : 112f) : 108f;
    }

    public static float cardHeightDp(Context c) {
        return cardWidthDp(c) / shape(cardStyle(c));
    }

    /** Gives a game card (app_grid_item) the size of the chosen style. PC cards are left alone. */
    public static void sizeCard(Context c, View card) {
        if (card == null || card.findViewById(R.id.grid_mask) == null) {
            return;
        }
        ViewGroup.LayoutParams lp = card.getLayoutParams();
        float d = c.getResources().getDisplayMetrics().density;
        int w = Math.round(cardWidthDp(c) * d);
        int h = Math.round(cardHeightDp(c) * d);
        // In the grid the card sits in the middle of its column (not at its start)
        int gravity = MODE_GRID.equals(viewMode(c)) ? Gravity.CENTER_HORIZONTAL : FrameLayout.LayoutParams.UNSPECIFIED_GRAVITY;
        if (lp == null) {
            FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(w, h);
            flp.gravity = gravity;
            card.setLayoutParams(flp);
        }
        else if (lp.width != w || lp.height != h
                || (lp instanceof FrameLayout.LayoutParams && ((FrameLayout.LayoutParams) lp).gravity != gravity)) {
            lp.width = w;
            lp.height = h;
            if (lp instanceof FrameLayout.LayoutParams) {
                ((FrameLayout.LayoutParams) lp).gravity = gravity;
            }
            card.setLayoutParams(lp);
        }
    }

    /**
     * The card's frame in the list: as wide as its column in the grid (so the card centres in
     * it), and scaled around the card itself in the list (not around the card and its name), so
     * the focus ring stays exactly on the card.
     */
    public static void frame(View frame, View card) {
        if (!(frame instanceof FrameLayout) || card == null || card.findViewById(R.id.grid_mask) == null) {
            return;
        }
        Context c = frame.getContext();
        String mode = viewMode(c);
        ViewGroup.LayoutParams lp = frame.getLayoutParams();
        int want = MODE_GRID.equals(mode) ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
        if (lp != null && lp.width != want) {
            lp.width = want;
            frame.setLayoutParams(lp);
        }
        if (MODE_XMB.equals(mode)) {
            float d = c.getResources().getDisplayMetrics().density;
            frame.setPivotX(frame.getPaddingLeft() + cardWidthDp(c) * d / 2f);
            frame.setPivotY(frame.getPaddingTop() + cardHeightDp(c) * d / 2f);
        }
    }

    /** The list's name next to a card (XMB), or none. Called for every bound card. */
    public static void label(View frame, View card) {
        if (!(frame instanceof FrameLayout)) {
            return;
        }
        FrameLayout f = (FrameLayout) frame;
        TextView label = f.findViewWithTag(LABEL_TAG);
        Context c = frame.getContext();
        if (!MODE_XMB.equals(viewMode(c)) || card == null || card.findViewById(R.id.grid_mask) == null) {
            if (label != null) {
                f.removeView(label);
            }
            return;
        }
        float d = c.getResources().getDisplayMetrics().density;
        if (label == null) {
            label = new TextView(c);
            label.setTag(LABEL_TAG);
            label.setTypeface(PocketFonts.semibold());
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            label.setLetterSpacing(-0.01f);
            label.setTextColor(0xFFFFFFFF);
            label.setShadowLayer(8 * d, 0, 0, 0x99000000);
            label.setMaxLines(1);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            // Next to the card, past the room its focus ring and zoom take
            // (as wide as the list leaves it)
            float room = ((View) f.getParent()) != null && ((View) f.getParent()).getWidth() > 0
                    ? ((View) f.getParent()).getWidth() / d - 150f : 300f;
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(Math.max(160f, Math.min(380f, room)) * d),
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.START);
            lp.setMarginStart(Math.round(f.getPaddingLeft() + (cardWidthDp(c) * 1.13f + 16) * d));
            f.addView(label, lp);
        }
        CharSequence name = card.getContentDescription();
        if (name == null || name.length() == 0) {
            TextView t = card.findViewById(R.id.grid_text);
            name = t != null ? t.getText() : "";
        }
        label.setText(name);
        // The frame itself grows around the card: the name only brightens
        label.setAlpha(frame.hasFocus() ? 1f : 0.55f);
        label.setScaleX(1f);
        label.setScaleY(1f);
    }

    /** True when this screen's library is laid out by apply() (SELECT switches its layout). */
    public static boolean isApplied(Activity a) {
        return Boolean.TRUE.equals(a.getWindow().getDecorView().getTag(R.id.pocket_layouts_on));
    }

    /**
     * Lays the screen out for the chosen mode (after the screen set its carousel up). The
     * carousel needs nothing; a grid or a list takes the hero's place, and what the hero tells
     * moves into a pane at its side.
     */
    public static void apply(Activity a, RecyclerView list) {
        View decor = a.getWindow().getDecorView();
        decor.setTag(R.id.pocket_layouts_on, Boolean.TRUE);
        decor.setTag(R.id.pocket_grid_card, null);
        String mode = viewMode(a);
        if (MODE_CAROUSEL.equals(mode) || list == null) {
            return;
        }
        float d = a.getResources().getDisplayMetrics().density;
        GamePane pane = GamePane.install(a);
        View hero = a.findViewById(R.id.pocketHero);
        if (hero != null) {
            moveSection(a);
            ViewGroup.LayoutParams hlp = hero.getLayoutParams();
            hlp.height = 0;
            hero.setLayoutParams(hlp);
            hero.setVisibility(View.GONE);
        }
        View indicator = a.findViewById(R.id.pocketRowIndicator);
        if (indicator != null) {
            indicator.setVisibility(View.GONE);
        }
        // The games fill the space the hero had, up to the pane
        float beside = pane != null ? pane.widthDp() + GamePane.END_DP + GamePane.GAP_DP : 0f;
        if (list.getParent() instanceof LinearLayout) {
            LinearLayout column = (LinearLayout) list.getParent();
            ViewGroup.LayoutParams clp = column.getLayoutParams();
            clp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            if (clp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) clp).setMarginEnd(Math.round(beside * d));
            }
            column.setLayoutParams(clp);
        }
        ViewGroup.LayoutParams lp = list.getLayoutParams();
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
        list.setLayoutParams(lp);
        list.setClipToPadding(false);
        if (list instanceof CarouselRow) {
            ((CarouselRow) list).setVertical(true);
        }
        float wide = a.getResources().getDisplayMetrics().widthPixels / d - beside;
        if (MODE_XMB.equals(mode)) {
            // Room above and below, so the first and the last can stand in the middle too
            int room = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.27f);
            list.setPadding(Math.round(18 * d), room, Math.round(12 * d), room);
            list.setLayoutManager(new GlideGrid(a, 1));
            return;
        }
        float start = 15f;
        float end = pane != null ? 6f : 15f;
        String style = cardStyle(a);
        float pitch = STYLE_WIDE.equals(style) ? 236f : STYLE_ICON.equals(style) ? 102f : 119f;
        float usable = wide - start - end;
        int columns = Math.max(2, Math.round(usable / pitch));
        decor.setTag(R.id.pocket_grid_card, usable / columns - 2 * GRID_ROOM_DP);
        list.setPadding(Math.round(start * d), Math.round(14 * d), Math.round(end * d), Math.round(16 * d));
        list.setLayoutManager(new GlideGrid(a, columns));
    }

    /** With no hero over the games, what the hero called them stands beside the screen's name. */
    public static void moveSection(Activity a) {
        View section = a.findViewById(R.id.pocketSectionTitle);
        View title = a.findViewById(R.id.appListText);
        if (section == null || title == null || !(title.getParent() instanceof View)
                || !(title.getParent().getParent() instanceof LinearLayout)
                || !(section.getParent() instanceof ViewGroup)) {
            return;
        }
        LinearLayout row = (LinearLayout) title.getParent().getParent();
        int at = row.indexOfChild((View) title.getParent()) + 1;
        if (at < row.getChildCount() && SectionBar.TAG.equals(row.getChildAt(at).getTag())) {
            at++;
        }
        ((ViewGroup) section.getParent()).removeView(section);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(Math.round(12 * a.getResources().getDisplayMetrics().density));
        row.addView(section, at, lp);
    }

    // ---- Settings ---------------------------------------------------------------------------

    private static int indexOf(String[] all, String v) {
        for (int i = 0; i < all.length; i++) {
            if (all[i].equals(v)) {
                return i;
            }
        }
        return 0;
    }

    /** "View" and "Cards" in a screen's options (the screen comes back laid out the new way). */
    public static void addSettings(final ConsoleActivity a, List<StreamMenuView.Item> items) {
        // One setting, the same as the SELECT button: the layout (left / right go through them)
        items.add(StreamMenuView.Item.value(a.getString(R.string.pocket_layout),
                a.getString(Layouts.ALL[Layouts.libraryIndex(a)].label), direction -> {
                    Layouts.Layout l = direction >= 0 ? Layouts.nextLibrary(a) : previous(a);
                    PocketSounds.play(a, PocketSounds.NAV);
                    a.getWindow().getDecorView().postDelayed(() -> {
                        if (!a.isFinishing()) {
                            a.recreate();
                        }
                    }, 350);
                    return a.getString(l.label);
                }));
        // This game's logo on its own, bigger or smaller (seen straight away behind the menu)
        if (MODE_CAROUSEL.equals(viewMode(a)) && a.heroUuid() != null) {
            final String uuid = a.heroUuid();
            final int id = a.heroId();
            items.add(StreamMenuView.Item.value(a.getString(R.string.pocket_logo_size_this),
                    PocketPrefs.logoScale(a, uuid, id) + "%", direction -> {
                        int now = PocketPrefs.logoScale(a, uuid, id);
                        int next = direction == 0 ? PocketPrefs.cycleLogoScale(now) : PocketPrefs.stepLogoScale(now, direction);
                        PocketPrefs.setLogoScale(a, uuid, id, next == PocketPrefs.logoScale(a) ? 0 : next);
                        a.refreshHeroLogoSize();
                        return next + "%";
                    }));
        }
        // Every game's logo bigger or smaller, seen straight away behind the menu
        if (MODE_CAROUSEL.equals(viewMode(a))) {
            items.add(StreamMenuView.Item.value(a.getString(R.string.pocket_logo_size),
                    PocketPrefs.logoScale(a) + "%", direction -> {
                        int now = PocketPrefs.logoScale(a);
                        int next = direction == 0 ? PocketPrefs.cycleLogoScale(now) : PocketPrefs.stepLogoScale(now, direction);
                        PocketPrefs.prefs(a).edit().putInt(PocketPrefs.KEY_LOGO_SCALE, next).apply();
                        a.refreshHeroLogoSize();
                        return next + "%";
                    }));
        }
    }

    private static Layouts.Layout previous(Context c) {
        // The libraries' layouts (Home's own Portal layout isn't one of them)
        int n = 0;
        for (Layouts.Layout each : Layouts.ALL) {
            if (each.arrange != Layouts.PORTAL) {
                n++;
            }
        }
        // nextLibrary n-1 times is the one before (and keeps the chip for it)
        Layouts.Layout l = null;
        for (int i = 0; i < n - 1; i++) {
            l = Layouts.nextLibrary(c);
        }
        return l;
    }
}
