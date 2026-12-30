package com.limelight.pocket.ui;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.pocket.ConsoleActivity;
import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.PocketSounds;

import java.util.List;

/**
 * How the libraries are laid out: a carousel under the hero (the default), a grid of covers
 * (like a console's library page) or a list (a line per game: its icon, its name, where it is
 * from and how long it was played), both beside a pane that tells about the game (see
 * {@link GamePane}); and the cards' shape: covers, wide capsules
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

    private static Activity activityOf(Context c) {
        for (Context x = c; x instanceof ContextWrapper; x = ((ContextWrapper) x).getBaseContext()) {
            if (x instanceof Activity) {
                return (Activity) x;
            }
        }
        return null;
    }

    public static String viewMode(Context c) {
        Activity a = activityOf(c);
        // Only a library lays its games out the way that was chosen: the start screen's rows (the
        // PCs, the pinned games) are always shelves
        return a != null && !isApplied(a) ? MODE_CAROUSEL : PocketPrefs.viewMode(c);
    }

    /** A line per game (in a library that shows them so). */
    public static boolean isList(Context c) {
        return MODE_XMB.equals(viewMode(c));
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

    /** A line of the list (dp): its icon, the room round it in the line's box, the box's corners. */
    private static final float LINE_ICON_DP = 44f;
    private static final float LINE_ROOM_DP = 7f;
    static final float LINE_RADIUS_DP = 14f;
    static final float LINE_ICON_RADIUS_DP = 10f;
    /** From the icon to the words, and from one line to the next (dp). */
    static final float LINE_WORDS_DP = 13f;
    static final float LINE_GAP_DP = 5f;
    /** Where the lines begin and end across the screen, and the first one's top (dp). */
    static final float LINES_START_DP = 18f;
    static final float LINES_END_DP = 8f;
    static final float LINES_TOP_DP = 8f;

    /** The same for every layout: a shelf's neighbours step aside, a list has names beside it. */
    static float framePaddingDp(Context c) {
        String mode = viewMode(c);
        return MODE_GRID.equals(mode) ? GRID_ROOM_DP : MODE_XMB.equals(mode) ? LINE_ROOM_DP : 14f;
    }

    /** A card's width over its height. */
    private static float shape(String style) {
        return STYLE_WIDE.equals(style) ? 2.14f : STYLE_ICON.equals(style) ? 1f : 108f / 162f;
    }

    /** A card's width in this screen's grid (dp): its columns share the space evenly. 0: no grid yet. */
    private static float gridCard(Context c) {
        Activity a = activityOf(c);
        Object w = a != null ? a.getWindow().getDecorView().getTag(R.id.pocket_grid_card) : null;
        return w instanceof Float ? (Float) w : 0f;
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
        return STYLE_ICON.equals(style) ? (MODE_XMB.equals(mode) ? LINE_ICON_DP : 112f) : 108f;
    }

    public static float cardHeightDp(Context c) {
        return cardWidthDp(c) / shape(cardStyle(c));
    }

    /** What a screen's cards look like: asked on the main thread, for the art that is loaded on others. */
    public static final class Card {
        public final String style;
        final float width;
        final float height;
        /** Big enough to have the game's name on a cover made for it (an icon in the list has it beside it). */
        final boolean named;

        private Card(Context c) {
            style = cardStyle(c);
            width = cardWidthDp(c);
            height = cardHeightDp(c);
            named = width >= 80f;
        }

        /** The same for cards that show the same pictures. */
        public String key() {
            return style + (named ? "" : "-");
        }
    }

    public static Card card(Context c) {
        return new Card(c);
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
        String mode = viewMode(c);
        // In the grid the card sits in the middle of its column (not at its start)
        int gravity = MODE_GRID.equals(mode) ? Gravity.CENTER_HORIZONTAL
                : MODE_XMB.equals(mode) ? Gravity.CENTER_VERTICAL | Gravity.START
                : FrameLayout.LayoutParams.UNSPECIFIED_GRAVITY;
        if (MODE_XMB.equals(mode)) {
            // An icon's corners, not a cover's
            View art = card.findViewWithTag("glow_target");
            if (art instanceof CardView) {
                ((CardView) art).setRadius(LINE_ICON_RADIUS_DP * d);
            }
            View edge = card.findViewWithTag("focus_ring");
            if (edge != null) {
                edge.setVisibility(View.GONE);
            }
        }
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
     * The card's frame: as wide as its column in the grid (so the card centres in it) and as the
     * games' space in the list, where it is the line itself: a quiet box that wears the look's
     * selection while you are on it, like a line of any menu.
     */
    public static void frame(View frame, View card) {
        if (!(frame instanceof FrameLayout) || card == null || card.findViewById(R.id.grid_mask) == null) {
            return;
        }
        Context c = frame.getContext();
        String mode = viewMode(c);
        ViewGroup.LayoutParams lp = frame.getLayoutParams();
        int want = MODE_CAROUSEL.equals(mode) ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT;
        if (lp != null && lp.width != want) {
            lp.width = want;
            frame.setLayoutParams(lp);
        }
        if (MODE_XMB.equals(mode) && frame.getTag(R.id.pocket_line) == null) {
            frame.setTag(R.id.pocket_line, Boolean.TRUE);
            frame.setBackground(Skin.of(c).rowFace(c, LINE_RADIUS_DP, true));
        }
    }

    /**
     * What the list says about a card's game beside its name. about: under the name; end: at the
     * line's end, after icon (a PocketIcons name), in the look's own colour when lit.
     */
    public static void say(View card, CharSequence about, CharSequence end, String icon, boolean lit) {
        card.setTag(R.id.pocket_line_about, about);
        card.setTag(R.id.pocket_line_end, end);
        card.setTag(R.id.pocket_line_icon, icon);
        card.setTag(R.id.pocket_line_lit, lit);
    }

    /** The words beside an icon in the list, or none. Called for every bound card. */
    public static void label(View frame, View card) {
        if (!(frame instanceof FrameLayout)) {
            return;
        }
        FrameLayout f = (FrameLayout) frame;
        RowWords words = f.findViewWithTag(RowWords.TAG);
        Context c = frame.getContext();
        if (!isList(c) || card == null || card.findViewById(R.id.grid_mask) == null) {
            if (words != null) {
                f.removeView(words);
            }
            return;
        }
        if (words == null) {
            words = new RowWords(c);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
            lp.setMarginStart(Math.round((LINE_ICON_DP + LINE_WORDS_DP) * c.getResources().getDisplayMetrics().density));
            f.addView(words, lp);
        }
        CharSequence name = card.getContentDescription();
        if (name == null || name.length() == 0) {
            TextView t = card.findViewById(R.id.grid_text);
            name = t != null ? t.getText() : "";
        }
        words.say(name, card.getTag(R.id.pocket_line_about), card.getTag(R.id.pocket_line_end),
                card.getTag(R.id.pocket_line_icon), Boolean.TRUE.equals(card.getTag(R.id.pocket_line_lit)));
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
            final int half = Math.round(LINE_GAP_DP / 2f * d);
            list.addItemDecoration(new RecyclerView.ItemDecoration() {
                @Override
                public void getItemOffsets(@NonNull Rect out, @NonNull View line, @NonNull RecyclerView parent,
                                           @NonNull RecyclerView.State state) {
                    out.set(0, half, 0, half);
                }
            });
            list.setPaddingRelative(Math.round(LINES_START_DP * d), Math.round(LINES_TOP_DP * d) - half,
                    Math.round((pane != null ? LINES_END_DP : LINES_START_DP) * d), Math.round(10 * d));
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
