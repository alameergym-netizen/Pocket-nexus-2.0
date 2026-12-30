package com.limelight.pocket.keyboard;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The controller keyboard's layouts and size. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class KeyboardLayoutTest {

    private static Set<String> keys(String[][] grid) {
        Set<String> all = new HashSet<>();
        for (String[] row : grid) {
            for (String k : row) {
                all.add(k);
            }
        }
        return all;
    }

    @Test
    public void everyArabicLetterIsOnTheArabicKeyboard() {
        Set<String> all = keys(KeyboardView.AR);
        String letters = "ابتثجحخدذرزسشصضطظعغفقكلمنهوي" + "ةىء";
        for (int i = 0; i < letters.length(); i++) {
            String letter = String.valueOf(letters.charAt(i));
            assertTrue("missing " + letter, all.contains(letter));
        }
        assertEquals(31, all.size());
        // The iPhone's order: ض first, ج last on the top row
        assertEquals("ض", KeyboardView.AR[0][0]);
        assertEquals("ج", KeyboardView.AR[0][KeyboardView.AR[0].length - 1]);
    }

    @Test
    public void theHamzaFormsAreOnArabicShift() {
        Set<String> all = keys(KeyboardView.AR_SHIFT);
        for (String form : new String[]{"أ", "إ", "آ", "ؤ", "ئ"}) {
            assertTrue("missing " + form, all.contains(form));
        }
    }

    @Test
    public void englishIsTheIphonesRows() {
        assertEquals(10, KeyboardView.EN[0].length);
        assertEquals(9, KeyboardView.EN[1].length);
        assertEquals(7, KeyboardView.EN[2].length);
        assertEquals(26, keys(KeyboardView.EN).size());
    }

    @Test
    public void theKeyboardNeverTakesMoreThanAboutHalfTheScreen() {
        float density = 2.625f;
        int screen = 1080;
        float fixed = 95 * density;
        float gap = 5 * density;
        for (int size : PocketKeyboardService.SIZES) {
            float key = KeyboardView.keyHeightPx(size, density, screen, 4, fixed, gap);
            float total = fixed + 4 * key + 3 * gap;
            assertTrue("size " + size + " takes " + total, total <= screen * 0.49f);
            assertTrue(key >= 22 * density);
        }
        // A tall screen keeps the size picked
        assertEquals(30 * density, KeyboardView.keyHeightPx(30, density, 2400, 4, fixed, gap), 0.01f);
    }

    @Test
    public void theRightStickHasADeadZoneAndKeepsItsDirection() {
        assertEquals(0f, PocketKeyboardService.stickCurve(0.15f), 0f);
        assertEquals(0f, PocketKeyboardService.stickCurve(-0.2f), 0f);
        assertEquals(1f, PocketKeyboardService.stickCurve(1f), 0.001f);
        assertEquals(-1f, PocketKeyboardService.stickCurve(-1f), 0.001f);
        float half = PocketKeyboardService.stickCurve(0.5f);
        assertTrue("fine near the middle: " + half, half > 0f && half < 0.5f);
    }

    @Test
    public void theKeyboardMovesAnywhereButNeverOffTheScreen() {
        android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication();
        KeyboardView v = new KeyboardView(c, k -> { });
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(2000, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(1000, android.view.View.MeasureSpec.AT_MOST));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        android.graphics.RectF home = v.panelRect();
        assertEquals("the app makes room for its usual spot", home.top, v.homeTop(), 0.5f);
        v.nudge(-100000f, -100000f);
        android.graphics.RectF far = v.panelRect();
        assertTrue("on the screen: " + far, far.left >= 0 && far.top >= 0);
        assertTrue("it went up", far.top < home.top);
        assertTrue("it went left", far.left < home.left);
        assertEquals("the app's room stays put while it moves", home.top, v.homeTop(), 0.5f);
        v.nudge(0f, 100000f);
        assertEquals("never lower than its usual spot", home.top, v.panelRect().top, 0.5f);
    }

    @Test
    public void aFingerOnTheTopDragsTheKeyboard() {
        android.content.Context c = org.robolectric.RuntimeEnvironment.getApplication();
        KeyboardView v = new KeyboardView(c, k -> { });
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(2000, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(1000, android.view.View.MeasureSpec.AT_MOST));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        android.graphics.RectF home = v.panelRect();
        float x = home.centerX();
        float y = home.top + 4;
        v.onTouchEvent(android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN, x, y, 0));
        v.onTouchEvent(android.view.MotionEvent.obtain(0, 10, android.view.MotionEvent.ACTION_MOVE, x - 50, y - 80, 0));
        v.onTouchEvent(android.view.MotionEvent.obtain(0, 20, android.view.MotionEvent.ACTION_UP, x - 50, y - 80, 0));
        android.graphics.RectF moved = v.panelRect();
        assertEquals(home.left - 50, moved.left, 0.5f);
        assertEquals(home.top - 80, moved.top, 0.5f);
    }
}
