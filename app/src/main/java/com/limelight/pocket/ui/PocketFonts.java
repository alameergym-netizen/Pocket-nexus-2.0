package com.limelight.pocket.ui;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.RequiresApi;
import androidx.core.content.res.ResourcesCompat;

import com.limelight.R;

import java.io.IOException;

/**
 * The interface's typeface: Inter (a clean, modern grotesque in the spirit of Apple's system
 * font), in the weights the console uses, with IBM Plex Sans Arabic for Arabic letters in the same
 * weights (both SIL Open Font License, see assets/licenses). Other scripts, and Arabic before
 * Android 10, come from the system's own fonts.
 */
public final class PocketFonts {
    private PocketFonts() {}

    private static Typeface regular;
    private static Typeface medium;
    private static Typeface semibold;
    private static Typeface bold;
    private static Typeface display;
    /** Bumped whenever the typeface changes, so open screens can rebuild with it. */
    private static int generation;

    /** T09: the interface typeface (Look tab): Inter, the device's own font, or its condensed cut. */
    public static final String KEY = "pocket_typeface";
    public static final String INTER = "inter";
    public static final String SYSTEM = "system";
    public static final String CONDENSED = "condensed";
    public static final String[] TYPEFACES = {INTER, SYSTEM, CONDENSED};

    /** The chosen typeface (Inter when unset or unknown). */
    public static String chosen(Context context) {
        String v = com.limelight.pocket.PocketPrefs.prefs(context).getString(KEY, INTER);
        for (String t : TYPEFACES) if (t.equals(v)) return t;
        return INTER;
    }

    /** Switches to a typeface: saved, loaded, and every screen opened from now uses it. */
    public static synchronized void choose(Context context, String typeface) {
        com.limelight.pocket.PocketPrefs.prefs(context).edit().putString(KEY, typeface).apply();
        regular = null;
        init(context, typeface);
        generation++;
    }

    public static synchronized int generation() {
        return generation;
    }

    /** Loads them once (the application calls this; anything else just gets the fallbacks). */
    public static synchronized void init(Context context) {
        if (regular != null) {
            return;
        }
        init(context, chosen(context));
    }

    private static void init(Context context, String typeface) {
        Context c = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        if (!INTER.equals(typeface)) {
            // The device's own font (it covers every script the device does), or its condensed cut
            String family = CONDENSED.equals(typeface) ? "sans-serif-condensed" : "sans-serif";
            regular = Typeface.create(family, Typeface.NORMAL);
            medium = CONDENSED.equals(typeface) ? regular : Typeface.create("sans-serif-medium", Typeface.NORMAL);
            semibold = Typeface.create(CONDENSED.equals(typeface) ? family : "sans-serif-medium", Typeface.BOLD);
            bold = Typeface.create(family, Typeface.BOLD);
            display = bold;
            return;
        }
        regular = load(c, R.font.inter_regular, R.font.plex_arabic_regular, Typeface.create("sans-serif", Typeface.NORMAL));
        medium = load(c, R.font.inter_medium, R.font.plex_arabic_medium, Typeface.create("sans-serif-medium", Typeface.NORMAL));
        semibold = load(c, R.font.inter_semibold, R.font.plex_arabic_semibold, Typeface.create("sans-serif-medium", Typeface.BOLD));
        bold = load(c, R.font.inter_bold, R.font.plex_arabic_bold, Typeface.create("sans-serif", Typeface.BOLD));
        display = load(c, R.font.inter_display, R.font.plex_arabic_semibold, bold);
    }

    private static Typeface load(Context c, int latin, int arabic, Typeface fallback) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return Pair.of(c.getResources(), latin, arabic);
            } catch (IOException | RuntimeException e) {
                // Inter alone, then: Arabic is the device's
            }
        }
        try {
            Typeface t = ResourcesCompat.getFont(c, latin);
            return t != null ? t : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    /** Two fonts as one: the second gives the letters the first doesn't have (Android 10 and up). */
    @RequiresApi(29)
    private static final class Pair {
        static Typeface of(Resources r, int latin, int arabic) throws IOException {
            Font first = new Font.Builder(r, latin).build();
            Font second = new Font.Builder(r, arabic).build();
            return new Typeface.CustomFallbackBuilder(new FontFamily.Builder(first).build())
                    .addCustomFallback(new FontFamily.Builder(second).build())
                    .setSystemFallback("sans-serif")
                    .setStyle(first.getStyle())
                    .build();
        }
    }

    /**
     * Puts every text in a view in the interface's typeface, each in the weight it has. What a
     * layout file or a style names is Inter alone: Arabic in it would be the device's own, and the
     * typeface chosen in the settings wouldn't reach it.
     */
    public static void dress(View v) {
        if (regular == null || v == null) {
            return;
        }
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            Typeface own = inOurs(t.getTypeface());
            if (own != null) {
                t.setTypeface(own);
            }
        }
        else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                dress(g.getChildAt(i));
            }
        }
    }

    /** The interface's typeface in this one's weight; null when it is one of ours, or not for reading. */
    private static Typeface inOurs(Typeface t) {
        if (t == null) {
            return regular;
        }
        if (t == regular || t == medium || t == semibold || t == bold || t == display
                || t.isItalic() || t.equals(Typeface.MONOSPACE)) {
            return null;
        }
        int weight = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? t.getWeight() : t.isBold() ? 600 : 400;
        return weight >= 650 ? bold : weight >= 550 ? semibold : weight >= 450 ? medium : regular;
    }

    public static Typeface regular() {
        return regular != null ? regular : Typeface.create("sans-serif", Typeface.NORMAL);
    }

    public static Typeface medium() {
        return medium != null ? medium : Typeface.create("sans-serif-medium", Typeface.NORMAL);
    }

    public static Typeface semibold() {
        return semibold != null ? semibold : Typeface.create("sans-serif-medium", Typeface.BOLD);
    }

    public static Typeface bold() {
        return bold != null ? bold : Typeface.create("sans-serif", Typeface.BOLD);
    }

    /** Big titles (Inter's display cut: tighter, made for large sizes). */
    public static Typeface display() {
        return display != null ? display : bold();
    }

    /** The old family names, mapped to Inter. */
    public static Typeface of(String family) {
        if (family == null) {
            return regular();
        }
        switch (family) {
            case "sans-serif-medium":
                return medium();
            case "sans-serif-black":
            case "sans-serif-condensed-bold":
                return bold();
            case "sans-serif-light":
            case "sans-serif-thin":
            case "sans-serif":
                return regular();
            default:
                return Typeface.create(family, Typeface.NORMAL);
        }
    }
}
