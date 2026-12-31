package com.limelight.pocket.ui;

import android.app.Application;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.res.ResourcesCompat;

import com.limelight.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** Arabic letters come from the font that is made for them, in every weight; the others stay Inter's. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 33, application = Application.class)
public class ArabicFontTest {
    /** (without a space: that one is Inter's) */
    private static final String[] WORDS = {"\u0645\u0631\u062d\u0628\u0627", "\u0627\u0644\u0639\u0631\u0628\u064a\u0629",
            "\u0643\u064a\u0641", "\u0627\u0644\u0623\u0644\u0639\u0627\u0628", "\u0634", "\u0644\u0627"};
    private final Application app = RuntimeEnvironment.getApplication();

    @Before public void load() {
        PocketFonts.choose(app, PocketFonts.INTER);
    }

    @After public void back() {
        PocketFonts.choose(app, PocketFonts.INTER);
    }

    private static float width(Typeface t, String s) {
        Paint p = new Paint();
        p.setTypeface(t);
        p.setTextSize(200f);
        return p.measureText(s);
    }

    private Typeface alone(int font) {
        return ResourcesCompat.getFont(app, font);
    }

    @Test public void everyWeightHasItsArabicLetters() {
        Typeface[] ours = {PocketFonts.regular(), PocketFonts.medium(), PocketFonts.semibold(), PocketFonts.bold(), PocketFonts.display()};
        int[] latin = {R.font.inter_regular, R.font.inter_medium, R.font.inter_semibold, R.font.inter_bold, R.font.inter_display};
        int[] arabic = {R.font.plex_arabic_regular, R.font.plex_arabic_medium, R.font.plex_arabic_semibold,
                R.font.plex_arabic_bold, R.font.plex_arabic_semibold};
        for (int i = 0; i < ours.length; i++) {
            float apart = 0;
            for (String word : WORDS) {
                assertEquals("Arabic, weight " + i, width(alone(arabic[i]), word), width(ours[i], word), 0.5f);
                apart += Math.abs(width(alone(latin[i]), word) - width(ours[i], word));
            }
            // (one word alone can be as wide in both)
            assertTrue("not the device's, weight " + i + ": " + apart, apart > 5f);
            assertEquals("English, weight " + i, width(alone(latin[i]), "Settings 1920"), width(ours[i], "Settings 1920"), 0.5f);
        }
    }

    @Test public void whatALayoutNamesIsDressedInTheSameWeight() {
        LayoutInflater in = LayoutInflater.from(new ContextThemeWrapper(app, R.style.AppTheme));
        View card = in.inflate(R.layout.app_grid_item, new FrameLayout(in.getContext()), false);
        TextView name = card.findViewById(R.id.grid_text);
        assertNotEquals(PocketFonts.medium(), name.getTypeface());
        PocketFonts.dress(card);
        assertSame(PocketFonts.medium(), name.getTypeface());
        PocketFonts.dress(card);
        assertSame("once is enough", PocketFonts.medium(), name.getTypeface());
    }

    @Test public void aTitleInOneOfOursIsLeftAsItIs() {
        LinearLayout box = new LinearLayout(app);
        TextView title = new TextView(app);
        title.setTypeface(PocketFonts.display());
        TextView code = new TextView(app);
        code.setTypeface(Typeface.MONOSPACE);
        TextView plain = new TextView(app);
        plain.setTypeface(null);
        box.addView(title);
        box.addView(code);
        box.addView(plain);
        PocketFonts.dress(box);
        assertSame(PocketFonts.display(), title.getTypeface());
        assertSame(Typeface.MONOSPACE, code.getTypeface());
        assertSame(PocketFonts.regular(), plain.getTypeface());
    }

    @Test public void theChosenTypefaceReachesTheLayoutsToo() {
        PocketFonts.choose(app, PocketFonts.SYSTEM);
        LayoutInflater in = LayoutInflater.from(new ContextThemeWrapper(app, R.style.AppTheme));
        View card = in.inflate(R.layout.app_grid_item, new FrameLayout(in.getContext()), false);
        PocketFonts.dress(card);
        assertSame(PocketFonts.medium(), ((TextView) card.findViewById(R.id.grid_text)).getTypeface());
    }
}
