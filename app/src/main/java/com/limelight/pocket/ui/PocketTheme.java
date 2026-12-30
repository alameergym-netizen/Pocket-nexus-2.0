package com.limelight.pocket.ui;

import android.content.Context;

import com.limelight.R;
import com.limelight.pocket.PocketPrefs;

/**
 * The themes: each a whole look in one choice (its colours, what its panels are made of, the
 * lights behind and its sounds), and the accents that can be picked by themselves. What a look is
 * drawn with is {@link Skin}.
 */
public final class PocketTheme {
    private PocketTheme() {}

    /** Accent presets: white, ice, mint, lilac, rose, amber. */
    public static final int[] ACCENTS = {0xFFFFFFFF, 0xFF9FD8FF, 0xFF86F0C8, 0xFFC3B2FF, 0xFFFF9EBE, 0xFFFFC978,
            0xFFFF8F7A, 0xFFC8F27A, 0xFF6FE6F0, 0xFF9E8CFF, 0xFF4CFF8F, 0xFF3D8BFF};

    /** A whole look in one choice: accent, background, material and sound set. */
    public static final class Preset {
        public final int name;
        public final int accent;
        public final String backdrop;
        public final boolean frost;
        public final String sounds;
        /** Home's layout that comes with it (null: leave it as it is). */
        public final String layout;
        /** How the focused card shows (null: leave it as it is). */
        public final String focus;
        /** What its panels are made of, how its selection shows and its second colour (see Skin). */
        public String surface = Skin.SURFACE_GRAPHITE;
        public String select = Skin.SELECT_WHITE;
        public int accent2;

        Preset dress(String surface, String select, int accent2) {
            this.surface = surface;
            this.select = select;
            this.accent2 = accent2;
            return this;
        }

        Preset(int name, int accent, String backdrop, boolean frost, String sounds) {
            this(name, accent, backdrop, frost, sounds, null, null);
        }

        Preset(int name, int accent, String backdrop, boolean frost, String sounds, String layout) {
            this(name, accent, backdrop, frost, sounds, layout, null);
        }

        Preset(int name, int accent, String backdrop, boolean frost, String sounds, String layout, String focus) {
            this.name = name;
            this.accent = accent;
            this.backdrop = backdrop;
            this.frost = frost;
            this.sounds = sounds;
            this.layout = layout;
            this.focus = focus;
        }
    }

    public static final Preset[] THEMES = {
            // Horizon presets are appended below to keep the legacy ordering stable.
            new Preset(R.string.pocket_theme_nexus, 0xFFFFFFFF, PocketPrefs.BACKDROP_AMBIENT, true, "aurora")
                    .dress(Skin.SURFACE_GRAPHITE, Skin.SELECT_WHITE, 0xFF9DB4DC),
            new Preset(R.string.pocket_theme_midnight, 0xFF9FD8FF, PocketPrefs.BACKDROP_BLACK, true, "crystal")
                    .dress(Skin.SURFACE_BLACK, Skin.SELECT_GLASS, 0xFF6F9BFF),
            new Preset(R.string.pocket_theme_aurora, 0xFF86F0C8, PocketPrefs.BACKDROP_GLOW, true, "aurora")
                    .dress(Skin.SURFACE_SLATE, Skin.SELECT_ACCENT, 0xFF5AB8FF),
            new Preset(R.string.pocket_theme_sakura, 0xFFFF9EBE, PocketPrefs.BACKDROP_AMBIENT, true, "soft")
                    .dress(Skin.SURFACE_PLUM, Skin.SELECT_ACCENT, 0xFFC79BFF),
            new Preset(R.string.pocket_theme_ember, 0xFFFFC978, PocketPrefs.BACKDROP_GLOW, true, "glass")
                    .dress(Skin.SURFACE_WARM, Skin.SELECT_ACCENT, 0xFFFF8A5C),
            new Preset(R.string.pocket_theme_neon, 0xFF4CFF8F, PocketPrefs.BACKDROP_BLACK, false, "tactile")
                    .dress(Skin.SURFACE_BLACK, Skin.SELECT_GLASS, 0xFF2BE0E6),
            new Preset(R.string.pocket_theme_arcade, 0xFF9E8CFF, PocketPrefs.BACKDROP_ART, false, "retro")
                    .dress(Skin.SURFACE_PLUM, Skin.SELECT_ACCENT, 0xFFFF7FBE),
            new Preset(R.string.pocket_theme_ocean, 0xFF6FE6F0, PocketPrefs.BACKDROP_ART, true, "crystal")
                    .dress(Skin.SURFACE_SLATE, Skin.SELECT_ACCENT, 0xFF5F9DFF),
            new Preset(R.string.pocket_theme_mono, 0xFFFFFFFF, PocketPrefs.BACKDROP_BLACK, false, "crisp")
                    .dress(Skin.SURFACE_BLACK, Skin.SELECT_WHITE, 0xFFBFBFC6),
            // PlayStation Portal: its blue, the game's art behind everything, and Home laid out
            // its way (the tiles at the top, the game at the bottom)
            new Preset(R.string.pocket_theme_portal, 0xFF3D8BFF, PocketPrefs.BACKDROP_ART, true, "crystal", "portal")
                    .dress(Skin.SURFACE_SLATE, Skin.SELECT_ACCENT, 0xFF62C2FF),
            // Glass, as Apple TV: wide cards under the game's own art, frosted glass, and a focus
            // that lifts the card (no ring around it)
            new Preset(R.string.pocket_theme_glass_tv, 0xFFF5F5F7, PocketPrefs.BACKDROP_ART, true, "glass", "wide",
                    PocketPrefs.FOCUS_ZOOM)
                    .dress(Skin.SURFACE_GRAPHITE, Skin.SELECT_WHITE, 0xFFC9D2E6),
            // Console, as a PS5: a row of small tiles, the game's art filling the screen
            new Preset(R.string.pocket_theme_console, 0xFFE6EEFA, PocketPrefs.BACKDROP_ART, false, "crystal", "tiles",
                    PocketPrefs.FOCUS_RING_ZOOM)
                    .dress(Skin.SURFACE_SLATE, Skin.SELECT_WHITE, 0xFF8FB4FF),
            // Grid, as an Xbox: covers in a grid, its green
            new Preset(R.string.pocket_theme_grid, 0xFF2ECC40, PocketPrefs.BACKDROP_AMBIENT, true, "tactile", "grid_covers",
                    PocketPrefs.FOCUS_RING_ZOOM)
                    .dress(Skin.SURFACE_GRAPHITE, Skin.SELECT_ACCENT, 0xFF9BE04E),
            // Minimal, as a Switch: plain black, round tiles, a thin ring
            new Preset(R.string.pocket_theme_minimal, 0xFFFF4D5A, PocketPrefs.BACKDROP_BLACK, false, "crisp", "tiles",
                    PocketPrefs.FOCUS_RING)
                    .dress(Skin.SURFACE_BLACK, Skin.SELECT_GLASS, 0xFFFF8A8F),
            // Deck, as a Steam Deck: covers on a shelf, its blue
            new Preset(R.string.pocket_theme_deck, 0xFF1A9FFF, PocketPrefs.BACKDROP_AMBIENT, true, "soft", "covers",
                    PocketPrefs.FOCUS_RING_ZOOM)
                    .dress(Skin.SURFACE_SLATE, Skin.SELECT_BAR, 0xFF66D4FF),
            // Horizon: complete, independently named looks using the existing rendering engine.
            new Preset(R.string.horizon_theme_signature, 0xFFF2F2F2, PocketPrefs.BACKDROP_ART,
                    false, "crisp", "tiles", PocketPrefs.FOCUS_RING_ZOOM)
                    .dress(Skin.SURFACE_BLACK, Skin.SELECT_WHITE, 0xFFB9C0CC),
            new Preset(R.string.horizon_theme_horizon, 0xFFA8C8E8, PocketPrefs.BACKDROP_ART,
                    true, "crystal", "portal", PocketPrefs.FOCUS_RING_ZOOM)
                    .dress(Skin.SURFACE_SLATE, Skin.SELECT_WHITE, 0xFF8FA8FF),
            new Preset(R.string.horizon_theme_atmosphere, 0xFFE8EBF0, PocketPrefs.BACKDROP_ART,
                    true, "glass", "wide", PocketPrefs.FOCUS_ZOOM)
                    .dress(Skin.SURFACE_GRAPHITE, Skin.SELECT_GLASS, 0xFFAFC4E8),
            new Preset(R.string.horizon_theme_cinema, 0xFFDCDDE1, PocketPrefs.BACKDROP_ART,
                    false, "soft", "wide", PocketPrefs.FOCUS_RING)
                    .dress(Skin.SURFACE_BLACK, Skin.SELECT_BAR, 0xFFC9A86A),
            new Preset(R.string.horizon_theme_pure, 0xFFFFFFFF, PocketPrefs.BACKDROP_BLACK,
                    false, "crisp", "grid_tiles", PocketPrefs.FOCUS_RING)
                    .dress(Skin.SURFACE_BLACK, Skin.SELECT_GLASS, 0xFFA8A8B0),
            new Preset(R.string.horizon_theme_legacy, 0xFFE0C98A, PocketPrefs.BACKDROP_BLACK,
                    false, "retro", "grid_covers", PocketPrefs.FOCUS_RING)
                    .dress(Skin.SURFACE_BLACK, Skin.SELECT_ACCENT, 0xFFE0C98A),
            new Preset(R.string.horizon_theme_titanium, 0xFFB8C4CE, PocketPrefs.BACKDROP_BLACK,
                    true, "tactile", "list", PocketPrefs.FOCUS_RING)
                    .dress(Skin.SURFACE_SLATE, Skin.SELECT_BAR, 0xFF8FA3B8),
            // Living looks: light that moves behind the library
            // Tide: cool blue ribbons of light, in the focused game's colours
            new Preset(R.string.pocket_theme_tide, 0xFF7FC8FF, PocketPrefs.BACKDROP_WAVES, true, "crystal")
                    .dress(Skin.SURFACE_SLATE, Skin.SELECT_ACCENT, 0xFF6FF0DC),
            // Nebula: violet, under a field of stars
            new Preset(R.string.pocket_theme_nebula, 0xFFB89CFF, PocketPrefs.BACKDROP_STARS, true, "aurora")
                    .dress(Skin.SURFACE_PLUM, Skin.SELECT_ACCENT, 0xFF7AA0FF),
            // Sunset: warm coral ribbons, soft sounds
            new Preset(R.string.pocket_theme_sunset, 0xFFFFA27A, PocketPrefs.BACKDROP_WAVES, true, "soft")
                    .dress(Skin.SURFACE_WARM, Skin.SELECT_ACCENT, 0xFFFF7FAE),
            // Two-colour looks: the panels, the keyboard, the menus and the boot all wear both
            // Nova: electric blue into violet, over a moving mesh of light
            new Preset(R.string.pocket_theme_nova, 0xFF6EA8FF, PocketPrefs.BACKDROP_MESH, true, "aurora")
                    .dress(Skin.SURFACE_SLATE, Skin.SELECT_ACCENT, 0xFFB57BFF),
            // Velvet: rose and violet in tinted glass
            new Preset(R.string.pocket_theme_velvet, 0xFFFF7EB6, PocketPrefs.BACKDROP_MESH, true, "soft")
                    .dress(Skin.SURFACE_PLUM, Skin.SELECT_GLASS, 0xFFA98BFF),
            // Glacier: ice, clear glass, snow drifting up
            new Preset(R.string.pocket_theme_glacier, 0xFF9BE7FF, PocketPrefs.BACKDROP_DUST, false, "crystal")
                    .dress(Skin.SURFACE_SLATE, Skin.SELECT_WHITE, 0xFF78A5FF),
            // Carbon: black, orange and amber, quiet rows with a bar of colour
            new Preset(R.string.pocket_theme_carbon, 0xFFFF8A4D, PocketPrefs.BACKDROP_BLACK, true, "tactile")
                    .dress(Skin.SURFACE_BLACK, Skin.SELECT_BAR, 0xFFFFC53D),
            // Phosphor: an old green terminal
            new Preset(R.string.pocket_theme_phosphor, 0xFF7CFF6B, PocketPrefs.BACKDROP_GRID, true, "retro")
                    .dress(Skin.SURFACE_BLACK, Skin.SELECT_GLASS, 0xFF3BE0A0),
            // Synthwave: pink and cyan over a grid that runs to the horizon
            new Preset(R.string.pocket_theme_synthwave, 0xFFFF6FD6, PocketPrefs.BACKDROP_GRID, true, "pop")
                    .dress(Skin.SURFACE_PLUM, Skin.SELECT_ACCENT, 0xFF46E0FF),
            // Emerald: its panels are a deep shade of its own green
            new Preset(R.string.pocket_theme_emerald, 0xFF4FE3A1, PocketPrefs.BACKDROP_MESH, true, "glass")
                    .dress(Skin.SURFACE_TINTED, Skin.SELECT_ACCENT, 0xFF38C6D9),
            // Royal: gold dust over a warm dark
            new Preset(R.string.pocket_theme_royal, 0xFFE8C46A, PocketPrefs.BACKDROP_DUST, true, "glass")
                    .dress(Skin.SURFACE_WARM, Skin.SELECT_BAR, 0xFFE08A5A),
    };

    /** Which theme the current settings match, or -1 when they've been mixed by hand. */
    public static int themeIndex(Context context) {
        return matchingPreset(PocketPrefs.accentColor(context), PocketPrefs.backdrop(context),
                PocketPrefs.frost(context),
                PocketPrefs.prefs(context).getString(PocketPrefs.KEY_SOUND_STYLE, PocketPrefs.DEFAULT_SOUND_STYLE),
                Layouts.home(context).id, PocketPrefs.focusStyle(context));
    }

    public static boolean pureOled(Context context) {
        int index = themeIndex(context);
        return index >= 0 && THEMES[index].name == R.string.horizon_theme_pure;
    }

    public static boolean titanium(Context context) {
        int index = themeIndex(context);
        return index >= 0 && THEMES[index].name == R.string.horizon_theme_titanium;
    }

    /** Nexus Signature: framed like a film (black bars, a widescreen still, a black slate). */
    public static boolean signature(Context context) {
        int index = themeIndex(context);
        return index >= 0 && THEMES[index].name == R.string.horizon_theme_signature;
    }

    /** Nexus Atmosphere: layered glass (a veil under the hero, a tray under the games) over the art. */
    public static boolean atmosphere(Context context) {
        int index = themeIndex(context);
        return index >= 0 && THEMES[index].name == R.string.horizon_theme_atmosphere;
    }

    /** Nexus Horizon: the streaming cards for the host, the session and the network (HorizonStreamDeck). */
    public static boolean horizon(Context context) {
        int index = themeIndex(context);
        return index >= 0 && THEMES[index].name == R.string.horizon_theme_horizon;
    }

    /** Nexus Legacy: pixel type, square cards and dialog boxes (see LegacyStyle). */
    public static boolean legacy(Context context) {
        int index = themeIndex(context);
        return index >= 0 && THEMES[index].name == R.string.horizon_theme_legacy;
    }

    // Exact presets win over legacy presets whose layout/focus are intentionally unspecified.
    // Pure OLED and Mono share their color/material/sound but not their layout and focus.
    static int matchingPreset(int accent, String backdrop, boolean frost, String sound,
                              String layout, String focus) {
        int match = -1;
        int best = -1;
        for (int i = 0; i < THEMES.length; i++) {
            Preset t = THEMES[i];
            if (t.accent != accent || !t.backdrop.equals(backdrop) || t.frost != frost
                    || !t.sounds.equals(sound)
                    || (t.layout != null && !t.layout.equals(layout))
                    || (t.focus != null && !t.focus.equals(focus))) {
                continue;
            }
            int specificity = (t.layout != null ? 1 : 0) + (t.focus != null ? 1 : 0);
            if (specificity > best) {
                best = specificity;
                match = i;
            }
        }
        return match;
    }

    /** How a theme would look here: its own colours, in the glass this handheld is set to. */
    public static Skin lookOf(Context context, Preset t) {
        int now = Skin.glass(context);
        int glass = now == Skin.GLASS_SOLID ? Skin.GLASS_SOLID
                : !t.frost ? Skin.GLASS_CLEAR : now == Skin.GLASS_DEEP ? Skin.GLASS_DEEP : Skin.GLASS_FROST;
        return Skin.of(t, glass, HorizonAppearance.corners(context));
    }

    /** What a backdrop is called. */
    public static int backdropName(String backdrop) {
        if (backdrop == null) {
            return R.string.pocket_backdrop_ambient;
        }
        switch (backdrop) {
            case PocketPrefs.BACKDROP_ART: return R.string.pocket_backdrop_art;
            case PocketPrefs.BACKDROP_GLOW: return R.string.pocket_backdrop_glow;
            case PocketPrefs.BACKDROP_BLACK: return R.string.pocket_backdrop_black;
            case PocketPrefs.BACKDROP_WAVES: return R.string.pocket_backdrop_waves;
            case PocketPrefs.BACKDROP_STARS: return R.string.pocket_backdrop_stars;
            case PocketPrefs.BACKDROP_MESH: return R.string.pocket_backdrop_mesh;
            case PocketPrefs.BACKDROP_GRID: return R.string.pocket_backdrop_grid;
            case PocketPrefs.BACKDROP_DUST: return R.string.pocket_backdrop_dust;
            default: return R.string.pocket_backdrop_ambient;
        }
    }

    /** What the panels' material is called, in {@link Skin#SURFACES}' order. */
    public static final int[] SURFACE_NAMES = {R.string.pocket_surface_graphite, R.string.pocket_surface_black,
            R.string.pocket_surface_slate, R.string.pocket_surface_warm, R.string.pocket_surface_plum,
            R.string.pocket_surface_tinted};
    /** What the selection is called, in {@link Skin#SELECTS}' order. */
    public static final int[] SELECT_NAMES = {R.string.pocket_select_white, R.string.pocket_select_accent,
            R.string.pocket_select_glass, R.string.pocket_select_bar};

    public static void applyTheme(Context context, int index) {
        if (index < 0 || index >= THEMES.length) { return; }
        Preset t = THEMES[index];
        PocketPrefs.prefs(context).edit()
                .putInt(PocketPrefs.KEY_ACCENT, t.accent)
                .putString(PocketPrefs.KEY_BACKDROP, t.backdrop)
                .putString(PocketPrefs.KEY_SOUND_STYLE, t.sounds)
                .putString(Skin.KEY_SURFACE, t.surface)
                .putString(Skin.KEY_SELECT, t.select)
                .putInt(Skin.KEY_ACCENT2, t.accent2)
                .apply();
        PocketPrefs.setFrost(context, t.frost);
        if (t.layout != null) {
            Layouts.setHome(context, t.layout);
        }
        if (t.focus != null) {
            PocketPrefs.prefs(context).edit().putString(PocketPrefs.KEY_FOCUS_STYLE, t.focus).apply();
        }
    }

    public static int accent(Context context) {
        return PocketPrefs.accentColor(context);
    }

    public static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
