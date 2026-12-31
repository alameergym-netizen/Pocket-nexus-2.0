package com.limelight.pocket.keyboard;

import android.app.Application;
import android.content.SharedPreferences;
import android.view.View;

import com.limelight.pocket.ui.PocketFonts;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Every letter stands inside its key, near its middle, in both languages and all sizes. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 33, application = Application.class, qualifiers = "w711dp-h400dp-land-432dpi")
public class KeyboardLettersTest {
    private final Application app = RuntimeEnvironment.getApplication();

    private KeyboardView open(String language, int size) {
        SharedPreferences p = PocketKeyboardService.prefs(app);
        p.edit().putInt(PocketKeyboardService.KEY_SIZE, size).commit();
        KeyboardView v = new KeyboardView(app, new KeyboardView.Listener() {
            @Override
            public void onKey(KeyboardView.Key key) {
            }

            @Override
            public void onForm(String form) {
            }

            @Override
            public void onHeld(KeyboardView.Key key) {
            }
        });
        v.setLanguage(language);
        v.measure(View.MeasureSpec.makeMeasureSpec(app.getResources().getDisplayMetrics().widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(app.getResources().getDisplayMetrics().heightPixels, View.MeasureSpec.AT_MOST));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        v.layNow();
        return v;
    }

    private void inside(KeyboardView v, String what) {
        List<KeyboardView.Key> keys = v.letters();
        assertTrue(what + ": " + keys.size() + " letters", keys.size() >= 26);
        float middles = 0;
        for (KeyboardView.Key k : keys) {
            float[] ink = v.inkOf(k);
            String name = what + ", " + Integer.toHexString(k.text.codePointAt(0)) + ": " + ink[0] + ".." + ink[1];
            assertTrue(name, ink[0] >= 0.06f && ink[1] <= 0.94f && ink[1] > ink[0]);
            middles += (ink[0] + ink[1]) / 2f;
        }
        assertEquals(what + ", all in all", 0.53f, middles / keys.size(), 0.05f);
    }

    /** The signs of the emoji's groups can't be cut short like words: they were blank with little room. */
    @Test public void everyGroupOfEmojiShowsItsSign() {
        float d = app.getResources().getDisplayMetrics().density;
        for (int tv = 0; tv < 2; tv++) {
            for (int size = 0; size < 3; size++) {
                KeyboardView v = open("en", size);
                KeyboardPlace place = new KeyboardPlace(tv == 1, 24f);
                place.size(size);
                v.usePlace(place);
                v.toggleEmoji();
                v.measure(View.MeasureSpec.makeMeasureSpec(app.getResources().getDisplayMetrics().widthPixels, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(app.getResources().getDisplayMetrics().heightPixels, View.MeasureSpec.AT_MOST));
                v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
                v.layNow();
                List<KeyboardView.Key> signs = v.onStrip();
                assertEquals("recent, and every group", Emoji.groups(app).size() + 1, signs.size());
                for (KeyboardView.Key k : signs) {
                    String what = (tv == 1 ? "TV " : "") + size + ", " + Integer.toHexString(k.label.codePointAt(0));
                    assertEquals(what, k.label, v.shownOn(k, k.r.width(), 0f));
                    float wide = v.widthOn(k);
                    assertTrue(what + ": " + wide + " of " + k.r.width(), wide > 9 * d && wide < k.r.width());
                }
            }
        }
    }

    @Test public void lettersStandInsideTheirKeys() {
        PocketFonts.choose(app, PocketFonts.INTER);
        for (int size = 0; size < 3; size++) {
            for (String language : new String[]{"en", "ar"}) {
                KeyboardView v = open(language, size);
                inside(v, language + " " + size);
                v.toggleShift();
                v.layNow();
                inside(v, language + " " + size + " with shift");
            }
        }
    }
}
