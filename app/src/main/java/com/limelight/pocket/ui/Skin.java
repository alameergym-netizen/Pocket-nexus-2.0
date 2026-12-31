package com.limelight.pocket.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;

import androidx.annotation.NonNull;

import com.limelight.pocket.PocketPrefs;

/**
 * One look for every screen: the menus, the keyboard, Settings, dialogs, notices and the boot all
 * take their colours, their glass and their selection from here, so whatever theme is on they
 * match. A theme brings a surface (the colour panels are made of), a second colour beside its
 * accent and a selection style; each can also be picked by hand.
 *
 * The colours are worked out with plain arithmetic, so the tests can check that every theme's
 * words stay readable.
 */
public final class Skin {
    // ---- What can be picked ---------------------------------------------------------------

    /** What panels, cards and keys are made of. */
    public static final String KEY_SURFACE = "pocket_surface";
    public static final String SURFACE_GRAPHITE = "graphite";
    public static final String SURFACE_BLACK = "black";
    public static final String SURFACE_SLATE = "slate";
    public static final String SURFACE_WARM = "warm";
    public static final String SURFACE_PLUM = "plum";
    /** A deep shade of the accent itself. */
    public static final String SURFACE_TINTED = "tinted";
    public static final String[] SURFACES = {SURFACE_GRAPHITE, SURFACE_BLACK, SURFACE_SLATE, SURFACE_WARM,
            SURFACE_PLUM, SURFACE_TINTED};

    /** How the selected row, key or button shows. */
    public static final String KEY_SELECT = "pocket_select";
    /** A white face with dark words. */
    public static final String SELECT_WHITE = "white";
    /** Filled with the theme's two colours. */
    public static final String SELECT_ACCENT = "accent";
    /** Tinted glass with a lit edge. */
    public static final String SELECT_GLASS = "glass";
    /** A quiet fill with a bar of colour at its start. */
    public static final String SELECT_BAR = "bar";
    public static final String[] SELECTS = {SELECT_WHITE, SELECT_ACCENT, SELECT_GLASS, SELECT_BAR};

    /** The second colour (gradients, the boot, the backdrop); 0: one that goes with the accent. */
    public static final String KEY_ACCENT2 = "pocket_accent2";

    /** How dense the frost is: see {@link #glass(Context)}. */
    public static final String KEY_GLASS_DEEP = "pocket_glass_deep";
    /** Solid panels, no blur. */
    public static final int GLASS_SOLID = 0;
    /** Clear glass: a lighter blur, more of what's behind, a bright rim. */
    public static final int GLASS_CLEAR = 1;
    /** Frosted: a deep blur under a smoky tint, with a fine grain. */
    public static final int GLASS_FROST = 2;
    /** The densest frost. */
    public static final int GLASS_DEEP = 3;

    /** Things that mean something keep their colour in every theme. */
    public static final int GOOD = 0xFF5BE38F;
    public static final int WARN = 0xFFFFB55C;
    public static final int BAD = 0xFFFF6A6A;
    /** Words of something that can't be undone: on a panel, and on a light selection. */
    public static final int DANGER = 0xFFFF9A8A;
    public static final int DANGER_INK = 0xFFB3261E;

    private static final int INK = 0xFF0C0C10;

    // ---- The colours ----------------------------------------------------------------------

    public final String surface;
    public final String select;
    public final int glass;
    public final int corners;

    public final int accent;
    public final int accent2;
    /** Words and icons over the two colours. */
    public final int onAccent;

    /** Behind everything. */
    public final int bg;
    /** A floating panel, and its lighter top. */
    public final int panel;
    public final int panelHi;
    /** A group of rows on the background. */
    public final int card;
    /** Small raised things: an icon's tile, a number's box, an idle button. */
    public final int tile;
    /** Keyboard keys (top, bottom), and the ones that do something. */
    public final int keyHi;
    public final int key;
    public final int specialHi;
    public final int special;
    /** Something sunk in: a text field, a track. */
    public final int well;

    public final int line = 0x14FFFFFF;
    public final int lineHi = 0x2BFFFFFF;
    public final int text = 0xF2FFFFFF;
    public final int soft = 0xA3FFFFFF;
    public final int faint = 0x73FFFFFF;

    /** The selection: its face (left, right), edge, words, and the tile of an icon on it. */
    public final int selectA;
    public final int selectB;
    public final int selectStroke;
    public final boolean selectBar;
    public final int onSelect;
    public final int onSelectSoft;
    public final int selectTile;
    /** True when the selection is a light face (its words are dark). */
    public final boolean selectLight;
    /** Words of something that can't be undone, on the selection. */
    public final int onSelectDanger;

    /** The one button that matters, and the lit key: always a solid face. */
    public final int primaryA;
    public final int primaryB;
    public final int onPrimary;

    private Skin(int accent, int accent2, String surface, String select, int glass, int corners) {
        this.accent = 0xFF000000 | accent;
        this.accent2 = accent2 == 0 ? second(this.accent) : 0xFF000000 | accent2;
        this.surface = known(SURFACES, surface, SURFACE_GRAPHITE);
        this.select = known(SELECTS, select, SELECT_WHITE);
        this.glass = glass < GLASS_SOLID || glass > GLASS_DEEP ? GLASS_FROST : glass;
        this.corners = corners;

        float hue;
        float sat;
        float lift = 1f;
        switch (this.surface) {
            case SURFACE_BLACK:
                hue = 240f;
                sat = 0f;
                lift = 0.6f;
                break;
            case SURFACE_SLATE:
                hue = 216f;
                sat = 0.24f;
                lift = 1.05f;
                break;
            case SURFACE_WARM:
                hue = 26f;
                sat = 0.14f;
                break;
            case SURFACE_PLUM:
                hue = 288f;
                sat = 0.22f;
                lift = 1.04f;
                break;
            case SURFACE_TINTED:
                float[] hs = hueSat(this.accent);
                hue = hs[0];
                sat = hs[1] < 0.12f ? 0.08f : 0.25f;
                lift = 1.05f;
                break;
            default:
                hue = 240f;
                sat = 0.08f;
                break;
        }
        bg = SURFACE_BLACK.equals(this.surface) ? 0xFF000000 : hsl(hue, sat, 0.032f * lift);
        panel = hsl(hue, sat, 0.082f * lift);
        panelHi = hsl(hue, sat, 0.125f * lift);
        card = hsl(hue, sat, 0.108f * lift);
        tile = hsl(hue, sat, 0.175f * lift);
        key = hsl(hue, sat, 0.262f * lift);
        keyHi = hsl(hue, sat, 0.312f * lift);
        special = hsl(hue, sat, 0.148f * lift);
        specialHi = hsl(hue, sat, 0.188f * lift);
        well = hsl(hue, sat, 0.045f * lift);

        // Dark or white over the two colours: whichever reads better on the worse of the two
        onAccent = ink(this.accent, this.accent2);

        switch (this.select) {
            case SELECT_ACCENT:
                selectA = this.accent;
                selectB = this.accent2;
                selectStroke = 0x40FFFFFF;
                selectBar = false;
                onSelect = onAccent;
                onSelectSoft = onAccent == INK ? 0xC70C0C10 : 0xD6FFFFFF;
                selectTile = onAccent == INK ? 0x47FFFFFF : 0x33FFFFFF;
                selectLight = onAccent == INK;
                break;
            case SELECT_GLASS:
                selectA = withAlpha(mix(this.accent, 0xFFFFFFFF, 0.2f), 0x38);
                selectB = withAlpha(this.accent2, 0x24);
                selectStroke = withAlpha(this.accent, 0xF0);
                selectBar = false;
                onSelect = 0xFFFFFFFF;
                onSelectSoft = 0xC7FFFFFF;
                selectTile = withAlpha(this.accent, 0x4D);
                selectLight = false;
                break;
            case SELECT_BAR:
                selectA = 0x21FFFFFF;
                selectB = 0x14FFFFFF;
                selectStroke = 0;
                selectBar = true;
                onSelect = 0xFFFFFFFF;
                onSelectSoft = 0xC7FFFFFF;
                selectTile = withAlpha(this.accent, 0x52);
                selectLight = false;
                break;
            default:
                selectA = 0xFFF7F7F9;
                selectB = 0xFFEDEDF2;
                selectStroke = 0;
                // A white face wears a short bar of the accent (none when the accent is white)
                selectBar = hueSat(this.accent)[1] > 0.12f;
                onSelect = 0xFF111114;
                onSelectSoft = 0xA8111114;
                selectTile = 0x17111114;
                selectLight = true;
                break;
        }
        onSelectDanger = SELECT_WHITE.equals(this.select) ? DANGER_INK
                : SELECT_ACCENT.equals(this.select) ? onSelect
                : lighter(DANGER, over(selectA, panelHi), over(selectB, panel));
        if (SELECT_WHITE.equals(this.select)) {
            primaryA = 0xFFFFFFFF;
            primaryB = 0xFFE9E9EF;
            onPrimary = 0xFF0C0C10;
        }
        else {
            primaryA = this.accent;
            primaryB = this.accent2;
            onPrimary = onAccent;
        }
    }

    private static String known(String[] values, String value, String fallback) {
        for (String v : values) {
            if (v.equals(value)) {
                return v;
            }
        }
        return fallback;
    }

    /** A look from plain values (previews and tests); accent2 0: one that goes with the accent. */
    public static Skin make(int accent, int accent2, String surface, String select, int glass, int corners) {
        return new Skin(accent, accent2, surface, select, glass, corners);
    }

    /** The look of a theme as it comes. */
    public static Skin of(PocketTheme.Preset t, int glass, int corners) {
        return new Skin(t.accent, t.accent2, t.surface, t.select, glass, corners);
    }

    /** The look that is on now. */
    public static Skin of(Context context) {
        return new Skin(PocketPrefs.accentColor(context), accent2Choice(context), surfaceChoice(context),
                selectChoice(context), glass(context), HorizonAppearance.corners(context));
    }

    // ---- The choices, each one's own or the theme's ----------------------------------------

    private static PocketTheme.Preset theme(Context context) {
        int i = PocketTheme.themeIndex(context);
        return i >= 0 ? PocketTheme.THEMES[i] : null;
    }

    public static String surfaceChoice(Context context) {
        String own = PocketPrefs.prefs(context).getString(KEY_SURFACE, null);
        if (own != null) {
            return known(SURFACES, own, SURFACE_GRAPHITE);
        }
        PocketTheme.Preset t = theme(context);
        return t != null ? t.surface : SURFACE_GRAPHITE;
    }

    public static String selectChoice(Context context) {
        String own = PocketPrefs.prefs(context).getString(KEY_SELECT, null);
        if (own != null) {
            return known(SELECTS, own, SELECT_WHITE);
        }
        PocketTheme.Preset t = theme(context);
        return t != null ? t.select : SELECT_WHITE;
    }

    /** The second colour picked (0: the one that goes with the accent). */
    public static int accent2Choice(Context context) {
        SharedPreferences p = PocketPrefs.prefs(context);
        if (p.contains(KEY_ACCENT2)) {
            return p.getInt(KEY_ACCENT2, 0);
        }
        PocketTheme.Preset t = theme(context);
        return t != null ? t.accent2 : 0;
    }

    /** How the panels are made now: solid, clear glass, frosted or deep frost. */
    public static int glass(Context context) {
        if (!PocketPrefs.liveGlass(context)) {
            return GLASS_SOLID;
        }
        if (!PocketPrefs.frost(context)) {
            return GLASS_CLEAR;
        }
        return PocketPrefs.prefs(context).getBoolean(KEY_GLASS_DEEP, false) ? GLASS_DEEP : GLASS_FROST;
    }

    public static void setGlass(Context context, int level) {
        keepLook(context);
        PocketPrefs.prefs(context).edit()
                .putBoolean(PocketPrefs.KEY_LIVE_GLASS, level != GLASS_SOLID)
                .putBoolean(KEY_GLASS_DEEP, level == GLASS_DEEP)
                .apply();
        if (level != GLASS_SOLID) {
            PocketPrefs.setFrost(context, level != GLASS_CLEAR);
        }
    }

    /**
     * Before one part of the look changes by hand: the theme's own surface, selection and second
     * colour are written down, so the rest of the look stays as it is when no theme matches any more.
     */
    public static void keepLook(Context context) {
        SharedPreferences p = PocketPrefs.prefs(context);
        SharedPreferences.Editor e = p.edit();
        if (!p.contains(KEY_SURFACE)) {
            e.putString(KEY_SURFACE, surfaceChoice(context));
        }
        if (!p.contains(KEY_SELECT)) {
            e.putString(KEY_SELECT, selectChoice(context));
        }
        if (!p.contains(KEY_ACCENT2)) {
            e.putInt(KEY_ACCENT2, accent2Choice(context));
        }
        e.apply();
    }

    /** Everything here that a screen was built with (it rebuilds when this changes). */
    public static String signature(Context context) {
        return surfaceChoice(context) + "|" + selectChoice(context) + "|" + accent2Choice(context) + "|"
                + glass(context) + "|" + HorizonAppearance.corners(context);
    }

    // ---- Colour arithmetic -----------------------------------------------------------------

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    /** a towards b (0 = a, 1 = b), opaque. */
    public static int mix(int a, int b, float k) {
        int r = Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * k);
        int g = Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * k);
        int bl = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * k);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** What a see-through colour looks like over an opaque one. */
    public static int over(int top, int under) {
        return mix(under, top, ((top >>> 24) & 0xFF) / 255f);
    }

    /** WCAG contrast of two opaque colours. */
    public static double contrast(int a, int b) {
        double la = HorizonLook.luminance(a);
        double lb = HorizonLook.luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    /** {hue 0..360, saturation 0..1} of a colour (HSV's saturation: 0 for greys and white). */
    static float[] hueSat(int color) {
        float r = ((color >> 16) & 0xFF) / 255f;
        float g = ((color >> 8) & 0xFF) / 255f;
        float b = (color & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float span = max - min;
        float h = 0f;
        if (span > 0f) {
            if (max == r) {
                h = ((g - b) / span) % 6f;
            }
            else if (max == g) {
                h = (b - r) / span + 2f;
            }
            else {
                h = (r - g) / span + 4f;
            }
            h *= 60f;
            if (h < 0f) {
                h += 360f;
            }
        }
        return new float[]{h, max <= 0f ? 0f : span / max};
    }

    static int hsl(float h, float s, float l) {
        h = ((h % 360f) + 360f) % 360f;
        float c = (1f - Math.abs(2f * l - 1f)) * s;
        float x = c * (1f - Math.abs((h / 60f) % 2f - 1f));
        float m = l - c / 2f;
        float r = 0f;
        float g = 0f;
        float b = 0f;
        if (h < 60f) {
            r = c;
            g = x;
        }
        else if (h < 120f) {
            r = x;
            g = c;
        }
        else if (h < 180f) {
            g = c;
            b = x;
        }
        else if (h < 240f) {
            g = x;
            b = c;
        }
        else if (h < 300f) {
            r = x;
            b = c;
        }
        else {
            r = c;
            b = x;
        }
        return 0xFF000000 | (channel(r + m) << 16) | (channel(g + m) << 8) | channel(b + m);
    }

    private static int channel(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255f)));
    }

    /** A colour for words, as much lighter as it takes to read on both of these dark ones. */
    private static int lighter(int words, int a, int b) {
        for (int i = 0; i < 8 && Math.min(contrast(words, a), contrast(words, b)) < 4.7; i++) {
            words = mix(words, 0xFFFFFFFF, 0.15f);
        }
        return words;
    }

    /** Dark or white words, whichever read better on the worse of two colours. */
    public static int ink(int a, int b) {
        double dark = Math.min(contrast(INK, a), contrast(INK, b));
        double white = Math.min(contrast(0xFFFFFFFF, a), contrast(0xFFFFFFFF, b));
        return dark >= white ? INK : 0xFFFFFFFF;
    }

    /**
     * The keyboard's Enter: the look's two colours, a shade down, so it stands out from the other
     * keys but never looks like the lit one (a white accent leaves it to the second colour).
     * {left, right, its words}; as much of a shade as its words stay readable on.
     */
    public static int[] enterFace(Skin s) {
        int first = hueSat(s.accent)[1] < 0.12f ? s.accent2 : s.accent;
        for (float k = 0.26f; ; k -= 0.05f) {
            int a = mix(first, s.special, Math.max(0f, k));
            int b = mix(s.accent2, s.special, Math.max(0f, k * 0.6f));
            int ink = ink(a, b);
            if (k <= 0f || Math.min(contrast(ink, a), contrast(ink, b)) >= 4.7) {
                return new int[]{a, b, ink};
            }
        }
    }

    /** A second colour that goes with an accent: a neighbour on the wheel (a cool grey for white). */
    public static int second(int accent) {
        float[] hs = hueSat(accent);
        if (hs[1] < 0.12f) {
            return 0xFF9DB4DC;
        }
        // Yellows go towards orange (the other way is a sickly green), everything else onwards
        float turn = hs[0] >= 32f && hs[0] <= 80f ? -28f : 42f;
        float max = Math.max((accent >> 16) & 0xFF, Math.max((accent >> 8) & 0xFF, accent & 0xFF)) / 255f;
        float sat = Math.min(0.72f, Math.max(0.42f, hs[1]));
        float light = Math.min(0.76f, Math.max(0.66f, max * (1f - sat / 2f)));
        int color = hsl(hs[0] + turn, Math.min(1f, sat * 1.15f), light);
        // Dark words must read on it as they do on the accent
        for (int i = 0; i < 12 && !HorizonLook.readableAccent(color); i++) {
            color = mix(color, 0xFFFFFFFF, 0.1f);
        }
        return color;
    }

    // ---- Faces ------------------------------------------------------------------------------

    /** A corner in dp, following the Corners choice (square-ish, as drawn, or rounder). */
    public float corner(float dp) {
        if (corners == 1) {
            return Math.min(dp, 5f);
        }
        return corners == 2 ? Math.min(dp * 1.4f, 28f) : dp;
    }

    /**
     * How much of a panel covers what's behind it (0..255). blurred: something blurred really is
     * behind it; without that a panel has to be nearly solid for its words to read.
     */
    public int veil(boolean blurred) {
        if (!blurred || glass == GLASS_SOLID) {
            return glass == GLASS_SOLID ? 0xFC : 0xF2;
        }
        return glass == GLASS_CLEAR ? 0x8F : glass == GLASS_DEEP ? 0xD9 : 0xB3;
    }

    /** How bright what's behind the glass stays (so white words read over a white picture). */
    public float dim() {
        return glass == GLASS_CLEAR ? 0.60f : glass == GLASS_DEEP ? 0.80f : 0.70f;
    }

    /** How far the blur reaches, in dp. */
    public float blurDp() {
        return glass == GLASS_CLEAR ? 16f : glass == GLASS_DEEP ? 40f : 30f;
    }

    private static float density(Context c) {
        return c.getResources().getDisplayMetrics().density;
    }

    private static GradientDrawable shape(int fill, float radius, int strokePx, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (strokePx > 0 && stroke != 0) {
            g.setStroke(strokePx, stroke);
        }
        return g;
    }

    /** A floating panel's glass. blurred: see {@link #veil(boolean)}; thread: the line of colour on top. */
    public Face panelFace(Context c, float radiusDp, boolean blurred, boolean thread) {
        float d = density(c);
        return new Face(this, d, corner(radiusDp) * d, veil(blurred), thread);
    }

    /** A group of rows: the surface over the background, a hairline around it. */
    public Face cardFace(Context c, float radiusDp) {
        float d = density(c);
        return new Face(this, d, corner(radiusDp) * d, glass == GLASS_SOLID ? 0xFF
                : glass == GLASS_CLEAR ? 0x70 : glass == GLASS_DEEP ? 0xD0 : 0xA3, false).asCard();
    }

    /** Off the selection, on the page that is open: a card with a bar of both colours at its end. */
    public Drawable openFace(Context c, float radiusDp) {
        return new Open(this, density(c), corner(radiusDp) * density(c),
                c.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL);
    }

    /** A category under a FocusGlider: the glider draws the focus, this the one that is open. */
    public Drawable railFace(Context c, float radiusDp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, shape(0x00000000, 0, 0, 0));
        s.addState(new int[]{android.R.attr.state_pressed}, shape(0x24FFFFFF, corner(radiusDp) * density(c), 0, 0));
        s.addState(new int[]{android.R.attr.state_selected}, openFace(c, radiusDp));
        s.addState(new int[]{}, shape(0x00000000, 0, 0, 0));
        s.setEnterFadeDuration(160);
        s.setExitFadeDuration(160);
        return s;
    }

    /** Words of a category: on the selection, open, and neither. */
    public android.content.res.ColorStateList railWords() {
        return new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_selected}, {}},
                new int[]{onSelect, 0xFFFFFFFF, 0xB8FFFFFF});
    }

    /** Its icon: the open one's in the accent. */
    public android.content.res.ColorStateList railIcons() {
        return new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_selected}, {}},
                new int[]{onSelect, accent, 0xA6FFFFFF});
    }

    /** A small raised box. */
    public GradientDrawable tileFace(Context c, float radiusDp) {
        float d = density(c);
        return shape(withAlpha(tile, glass == GLASS_SOLID ? 0xFF : 0xC2), corner(radiusDp) * d,
                Math.max(1, Math.round(0.75f * d)), line);
    }

    /** A sunk field. */
    public GradientDrawable wellFace(Context c, float radiusDp) {
        float d = density(c);
        return shape(withAlpha(well, glass == GLASS_SOLID ? 0xFF : 0xD9), corner(radiusDp) * d,
                Math.max(1, Math.round(0.75f * d)), 0x24FFFFFF);
    }

    /** The two colours as a face (a chosen chip, the main button when the theme is colourful). */
    public GradientDrawable accentFace(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{accent, accent2});
        g.setCornerRadius(corner(radiusDp) * density(c));
        return g;
    }

    public GradientDrawable primaryFace(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable(SELECT_WHITE.equals(select)
                ? GradientDrawable.Orientation.TOP_BOTTOM : GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{primaryA, primaryB});
        g.setCornerRadius(corner(radiusDp) * density(c));
        return g;
    }

    /** The selection as a drawable. */
    public Selection selection(Context c, float radiusDp) {
        float d = density(c);
        return new Selection(this, d, corner(radiusDp) * d,
                c.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL);
    }

    /** A button: a quiet box that wears the selection when focused. */
    public Drawable buttonFace(Context c, float radiusDp) {
        return buttonFace(c, radiusDp, tileFace(c, radiusDp));
    }

    /** The same with another face for when it isn't lit (a pill of glass). */
    public Drawable buttonFace(Context c, float radiusDp, Drawable idle) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, strongSelection(c, radiusDp));
        s.addState(new int[]{android.R.attr.state_pressed}, strongSelection(c, radiusDp));
        s.addState(new int[]{}, idle);
        s.setEnterFadeDuration(120);
        s.setExitFadeDuration(180);
        return s;
    }

    /** The selection where it must be plain which of two buttons is lit (a bar isn't enough). */
    private Drawable strongSelection(Context c, float radiusDp) {
        return SELECT_BAR.equals(select) ? primaryFace(c, radiusDp) : selection(c, radiusDp);
    }

    /** Words on {@link #buttonFace}: they follow its state. */
    public android.content.res.ColorStateList buttonText() {
        int lit = SELECT_BAR.equals(select) ? onPrimary : onSelect;
        return new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_focused}, {android.R.attr.state_pressed}, {}},
                new int[]{lit, lit, text});
    }

    /** Words of something focusable: on the selection, and off it. */
    public android.content.res.ColorStateList words(int off) {
        return new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{off == text || off == 0xFFFFFFFF ? onSelect : onSelectSoft, off});
    }

    /** A focusable thing that wears the selection when it has the focus, and nothing (or a tile) when not. */
    public Drawable rowFace(Context c, float radiusDp, boolean tiled) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, selection(c, radiusDp));
        s.addState(new int[]{android.R.attr.state_pressed}, shape(0x24FFFFFF, corner(radiusDp) * density(c), 0, 0));
        s.addState(new int[]{}, tiled ? tileFace(c, radiusDp)
                : shape(0x00000000, corner(radiusDp) * density(c), 0, 0));
        s.setEnterFadeDuration(120);
        s.setExitFadeDuration(160);
        return s;
    }

    /**
     * The lit line of a list Android draws itself (its words stay white whatever is under them):
     * tinted glass with an edge in the accent.
     */
    public Drawable listSelector(Context c, float radiusDp) {
        float d = density(c);
        GradientDrawable on = shape(withAlpha(mix(accent, 0xFFFFFFFF, 0.2f), 0x38), corner(radiusDp) * d,
                Math.max(1, Math.round(1.5f * d)), withAlpha(accent, 0xE6));
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, on);
        s.addState(new int[]{android.R.attr.state_focused}, on);
        s.addState(new int[]{android.R.attr.state_selected}, on);
        s.addState(new int[]{}, shape(0x00000000, 0, 0, 0));
        return s;
    }

    /** The ring round a focused card: both colours, and their light around it. */
    public Ring ring(Context c, float radiusDp) {
        float d = density(c);
        return new Ring(this, d, corner(radiusDp) * d);
    }

    /** What a focus ring runs between: a white accent stays white, a colour runs into the second one. */
    public int[] ringColors() {
        return new int[]{accent, hueSat(accent)[1] < 0.12f ? 0xFFDDE4F2 : accent2};
    }

    /** A card that stands by itself (a PC in the home row): a little lighter while it is the one. */
    public Drawable standFace(Context c, float radiusDp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_activated}, new android.graphics.drawable.LayerDrawable(new Drawable[]{
                cardFace(c, radiusDp), shape(0x14FFFFFF, corner(radiusDp) * density(c), 0, 0)}));
        s.addState(new int[]{}, cardFace(c, radiusDp));
        return s;
    }

    /** Shared by every canvas-drawn piece: the two colours across a width. */
    public LinearGradient across(float x0, float x1, int alpha) {
        return new LinearGradient(x0, 0, x1, 0, withAlpha(accent, alpha), withAlpha(accent2, alpha),
                Shader.TileMode.CLAMP);
    }

    /**
     * The glass of a panel: the surface (see-through over something blurred), a fine frost, light
     * falling on it from the top corner, a rim that catches light, and a thread of the theme's two
     * colours along the top edge.
     */
    public static final class Face extends Drawable {
        private final Skin skin;
        private final float d;
        private float radius;
        private int veil;
        private final boolean thread;
        private boolean card;
        private int alpha = 255;
        private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint grain = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint colour = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF rimRect = new RectF();
        private int edge;
        private int glow;
        private boolean glowRight;
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float sweep = -1f;
        private final Paint band = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Matrix bandAt = new android.graphics.Matrix();

        Face(Skin skin, float d, float radius, int veil, boolean thread) {
            this.skin = skin;
            this.d = d;
            this.radius = radius;
            this.veil = veil;
            this.thread = thread;
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(Math.max(1f, 0.8f * d));
            colour.setStrokeWidth(Math.max(1f, 1.2f * d));
            colour.setStrokeCap(Paint.Cap.ROUND);
        }

        Face asCard() {
            card = true;
            return this;
        }

        /** A rim in a colour of its own (a warning); 0: the usual light. */
        public Face setEdge(int color) {
            if (edge != color) {
                edge = color;
                shade();
                invalidateSelf();
            }
            return this;
        }

        /** Light of a colour falling in from the start side (what kind of notice it is); 0: none. */
        public Face setGlow(int color, boolean fromRight) {
            glow = color;
            glowRight = fromRight;
            shade();
            invalidateSelf();
            return this;
        }

        /**
         * A band of light crossing the glass (0: at one end, 1: gone past the other), once, as the
         * panel opens. Outside that range there is none.
         */
        public void setSweep(float at) {
            sweep = at;
            invalidateSelf();
        }

        /** See-through or not, after the fact (the glass behind it came or went). */
        public void setVeil(int veil) {
            if (this.veil != veil) {
                this.veil = veil;
                shade();
                invalidateSelf();
            }
        }

        public void setRadius(float px) {
            radius = px;
            invalidateSelf();
        }

        @Override
        protected void onBoundsChange(@NonNull Rect b) {
            rect.set(b);
            float in = rim.getStrokeWidth() / 2f;
            rimRect.set(b.left + in, b.top + in, b.right - in, b.bottom - in);
            shade();
        }

        private void shade() {
            if (rect.isEmpty()) {
                return;
            }
            int hi = card ? skin.card : skin.panelHi;
            int lo = card ? mix(skin.card, skin.panel, 0.55f) : skin.panel;
            body.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, withAlpha(hi, veil), withAlpha(lo, veil),
                    Shader.TileMode.CLAMP));
            boolean clear = skin.glass == GLASS_CLEAR;
            // Light from the top left corner, gone before the middle
            float reach = Math.min(rect.width(), rect.height() * 2.2f) * 0.75f;
            light.setShader(new LinearGradient(rect.left, rect.top, rect.left + reach, rect.top + reach * 0.62f,
                    new int[]{clear ? 0x2BFFFFFF : card ? 0x0DFFFFFF : 0x17FFFFFF, clear ? 0x0AFFFFFF : 0x05FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            rim.setShader(new LinearGradient(rect.left, rect.top, rect.left + rect.width() * 0.35f, rect.bottom,
                    clear ? new int[]{0x8CFFFFFF, 0x2EFFFFFF, 0x1CFFFFFF, 0x47FFFFFF}
                            : card ? new int[]{0x2BFFFFFF, 0x14FFFFFF, 0x0FFFFFFF, 0x17FFFFFF}
                            : new int[]{0x57FFFFFF, 0x24FFFFFF, 0x17FFFFFF, 0x2BFFFFFF},
                    new float[]{0f, 0.3f, 0.7f, 1f}, Shader.TileMode.CLAMP));
            if (edge != 0) {
                rim.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, withAlpha(edge, 0xCC), withAlpha(edge, 0x59),
                        Shader.TileMode.CLAMP));
            }
            if (glow != 0) {
                float far = Math.min(rect.width(), 190 * d);
                float from = glowRight ? rect.right : rect.left;
                glowPaint.setShader(new LinearGradient(from, 0, glowRight ? from - far : from + far, 0,
                        withAlpha(glow, 0x42), withAlpha(glow, 0), Shader.TileMode.CLAMP));
            }
            if (skin.glass != GLASS_SOLID) {
                grain.setShader(LiveGlass.grain());
            }
            else {
                grain.setShader(null);
            }
            float half = Math.max(1f, rect.width() * 0.28f);
            band.setShader(new LinearGradient(-half, 0, half, half * 0.7f,
                    new int[]{0x00FFFFFF, clear ? 0x3DFFFFFF : 0x26FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            if (thread) {
                float in = Math.max(radius, 14 * d);
                colour.setShader(new LinearGradient(rect.left + in, 0, rect.right - in, 0,
                        new int[]{withAlpha(skin.accent, 0), withAlpha(skin.accent, 0xE6), withAlpha(skin.accent2, 0xE6),
                                withAlpha(skin.accent2, 0)},
                        new float[]{0f, 0.3f, 0.7f, 1f}, Shader.TileMode.CLAMP));
            }
            applyAlpha();
        }

        private void applyAlpha() {
            body.setAlpha(alpha);
            light.setAlpha(alpha);
            rim.setAlpha(alpha);
            colour.setAlpha(alpha);
            glowPaint.setAlpha(alpha);
            int g = skin.glass == GLASS_DEEP ? 120 : skin.glass == GLASS_CLEAR ? 42 : 92;
            grain.setAlpha(Math.round(g * alpha / 255f));
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (rect.isEmpty()) {
                return;
            }
            float r = Math.min(radius, Math.min(rect.width(), rect.height()) / 2f);
            canvas.drawRoundRect(rect, r, r, body);
            if (grain.getShader() != null) {
                canvas.drawRoundRect(rect, r, r, grain);
            }
            if (glow != 0) {
                canvas.drawRoundRect(rect, r, r, glowPaint);
            }
            canvas.drawRoundRect(rect, r, r, light);
            canvas.drawRoundRect(rimRect, r, r, rim);
            if (sweep > 0f && sweep < 1f && band.getShader() != null) {
                float wide = rect.width() * 0.55f;
                bandAt.setTranslate(rect.left - wide + (rect.width() + 2 * wide) * sweep, rect.top);
                band.getShader().setLocalMatrix(bandAt);
                band.setAlpha(Math.round(alpha * (1f - sweep)));
                canvas.drawRoundRect(rect, r, r, band);
            }
            if (thread) {
                float in = Math.max(r, 14 * d);
                float y = rect.top + colour.getStrokeWidth() / 2f;
                canvas.drawLine(rect.left + in, y, rect.right - in, y, colour);
            }
        }

        @Override
        public void getOutline(@NonNull Outline outline) {
            Rect b = getBounds();
            outline.setRoundRect(b, Math.min(radius, Math.min(b.width(), b.height()) / 2f));
            outline.setAlpha(alpha / 255f);
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            applyAlpha();
            invalidateSelf();
        }

        @Override
        public int getAlpha() {
            return alpha;
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** See {@link #openFace(Context, float)}. */
    private static final class Open extends Drawable {
        private final Skin skin;
        private final float d;
        private final float radius;
        private final boolean rtl;
        private int alpha = 255;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF edgeRect = new RectF();
        private final RectF barRect = new RectF();

        Open(Skin skin, float d, float radius, boolean rtl) {
            this.skin = skin;
            this.d = d;
            this.radius = radius;
            this.rtl = rtl;
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(Math.max(1f, 0.75f * d));
        }

        @Override
        protected void onBoundsChange(@NonNull Rect b) {
            rect.set(b);
            float in = edge.getStrokeWidth() / 2f;
            edgeRect.set(b.left + in, b.top + in, b.right - in, b.bottom - in);
            float h = Math.min(15 * d, b.height() * 0.5f);
            float w = 3 * d;
            float left = rtl ? b.left + 9 * d : b.right - 9 * d - w;
            barRect.set(left, b.exactCenterY() - h / 2f, left + w, b.exactCenterY() + h / 2f);
            bar.setShader(new LinearGradient(0, barRect.top, 0, barRect.bottom, skin.accent, skin.accent2,
                    Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (rect.isEmpty()) {
                return;
            }
            float r = Math.min(radius, rect.height() / 2f);
            fill.setColor(withAlpha(skin.tile, Math.round((skin.glass == GLASS_SOLID ? 0xFF : 0x9E) * alpha / 255f)));
            edge.setColor(withAlpha(0xFFFFFFFF, Math.round(0x21 * alpha / 255f)));
            bar.setAlpha(alpha);
            canvas.drawRoundRect(rect, r, r, fill);
            canvas.drawRoundRect(edgeRect, r, r, edge);
            canvas.drawRoundRect(barRect, barRect.width() / 2f, barRect.width() / 2f, bar);
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            invalidateSelf();
        }

        @Override
        public int getAlpha() {
            return alpha;
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** See {@link #ring(Context, float)}. */
    public static final class Ring extends Drawable {
        private final Skin skin;
        private final float d;
        private final float radius;
        private int alpha = 255;
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        Ring(Skin skin, float d, float radius) {
            this.skin = skin;
            this.d = d;
            this.radius = radius;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(2.4f * d);
            light.setStyle(Paint.Style.STROKE);
            light.setStrokeWidth(5.5f * d);
        }

        @Override
        protected void onBoundsChange(@NonNull Rect b) {
            float in = line.getStrokeWidth() / 2f;
            rect.set(b.left + in, b.top + in, b.right - in, b.bottom - in);
            int far = skin.ringColors()[1];
            line.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, skin.accent, far, Shader.TileMode.CLAMP));
            light.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, withAlpha(skin.accent, 0x3D),
                    withAlpha(far, 0x3D), Shader.TileMode.CLAMP));
            setAlpha(alpha);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (alpha == 0 || rect.isEmpty()) {
                return;
            }
            canvas.drawRoundRect(rect, radius, radius, light);
            canvas.drawRoundRect(rect, radius, radius, line);
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            line.setAlpha(a);
            light.setAlpha(a);
            invalidateSelf();
        }

        @Override
        public int getAlpha() {
            return alpha;
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** The selected row, wherever it is: the same face in the menus, Settings and the dialogs. */
    public static final class Selection extends Drawable {
        private final Skin skin;
        private final float d;
        private final float radius;
        private final boolean rtl;
        private int alpha = 255;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF edgeRect = new RectF();
        private final RectF barRect = new RectF();

        Selection(Skin skin, float d, float radius, boolean rtl) {
            this.skin = skin;
            this.d = d;
            this.radius = radius;
            this.rtl = rtl;
            edge.setStyle(Paint.Style.STROKE);
            edge.setStrokeWidth(Math.max(1f, (SELECT_GLASS.equals(skin.select) ? 1.5f : 1f) * d));
        }

        @Override
        protected void onBoundsChange(@NonNull Rect b) {
            rect.set(b);
            float in = edge.getStrokeWidth() / 2f;
            edgeRect.set(b.left + in, b.top + in, b.right - in, b.bottom - in);
            int from = rtl ? skin.selectB : skin.selectA;
            int to = rtl ? skin.selectA : skin.selectB;
            boolean flat = SELECT_WHITE.equals(skin.select);
            fill.setShader(flat
                    ? new LinearGradient(0, b.top, 0, b.bottom, skin.selectA, skin.selectB, Shader.TileMode.CLAMP)
                    : new LinearGradient(b.left, 0, b.right, 0, from, to, Shader.TileMode.CLAMP));
            // A soft light on the upper half, like a lit key
            boolean solid = flat || SELECT_ACCENT.equals(skin.select);
            sheen.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                    new int[]{solid ? 0x3DFFFFFF : 0x1AFFFFFF, 0x00FFFFFF, solid ? 0x12000000 : 0x00000000},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            if (skin.selectStroke != 0) {
                if (SELECT_GLASS.equals(skin.select)) {
                    int a = withAlpha(skin.accent, 0xF0);
                    int c = withAlpha(skin.accent2, 0xF0);
                    edge.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, rtl ? c : a, rtl ? a : c,
                            Shader.TileMode.CLAMP));
                }
                else {
                    edge.setShader(new LinearGradient(0, b.top, 0, b.bottom, skin.selectStroke,
                            withAlpha(skin.selectStroke, 0x0A), Shader.TileMode.CLAMP));
                }
            }
            if (skin.selectBar) {
                float h = Math.min(20 * d, b.height() * 0.46f);
                float w = 3.5f * d;
                float inset = 5 * d;
                float top = b.exactCenterY() - h / 2f;
                float left = rtl ? b.right - inset - w : b.left + inset;
                barRect.set(left, top, left + w, top + h);
                bar.setShader(new LinearGradient(0, barRect.top, 0, barRect.bottom, skin.accent, skin.accent2,
                        Shader.TileMode.CLAMP));
            }
            applyAlpha();
        }

        private void applyAlpha() {
            fill.setAlpha(alpha);
            sheen.setAlpha(alpha);
            edge.setAlpha(alpha);
            bar.setAlpha(alpha);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (rect.isEmpty()) {
                return;
            }
            float r = Math.min(radius, rect.height() / 2f);
            canvas.drawRoundRect(rect, r, r, fill);
            canvas.drawRoundRect(rect, r, r, sheen);
            if (skin.selectStroke != 0) {
                canvas.drawRoundRect(edgeRect, r, r, edge);
            }
            if (skin.selectBar) {
                canvas.drawRoundRect(barRect, barRect.width() / 2f, barRect.width() / 2f, bar);
            }
        }

        @Override
        public void getOutline(@NonNull Outline outline) {
            Rect b = getBounds();
            outline.setRoundRect(b, Math.min(radius, b.height() / 2f));
            outline.setAlpha(skin.selectLight || SELECT_ACCENT.equals(skin.select) ? alpha / 255f : 0f);
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            applyAlpha();
            invalidateSelf();
        }

        @Override
        public int getAlpha() {
            return alpha;
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
