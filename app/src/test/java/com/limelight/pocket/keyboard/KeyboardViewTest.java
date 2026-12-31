package com.limelight.pocket.keyboard;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowLooper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** Getting round the controller keyboard, on a screen like the Retroid's. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, qualifiers = "w711dp-h400dp-land-432dpi")
public class KeyboardViewTest {

    private final Application app = RuntimeEnvironment.getApplication();
    private final List<String> typed = new ArrayList<>();
    private KeyboardView v;

    @Before
    public void open() {
        v = new KeyboardView(app, new KeyboardView.Listener() {
            @Override
            public void onKey(KeyboardView.Key key) {
                typed.add(key.type + key.text);
            }

            @Override
            public void onForm(String form) {
                typed.add("form " + form);
            }

            @Override
            public void onHeld(KeyboardView.Key key) {
                typed.add("held " + key.text);
            }
        });
        v.setOffers(true);
        lay();
    }

    private void lay() {
        int w = app.getResources().getDisplayMetrics().widthPixels;
        int h = app.getResources().getDisplayMetrics().heightPixels;
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.AT_MOST));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        v.layNow();
    }

    private static List<Suggestion> three() {
        return Arrays.asList(Suggestion.word("want", "wa"), Suggestion.word("water", "wa"), Suggestion.word("was", "wa"));
    }

    private void toTheTopRow() {
        for (int i = 0; i < 6 && !onTop(); i++) {
            v.moveV(-1);
        }
        assertTrue(v.selected().text, onTop());
    }

    private boolean onTop() {
        return v.selected().type == KeyboardView.CHAR && "qwertyuiop".contains(v.selected().text);
    }

    @Test
    public void theKeysHaveANaturalShape() {
        float d = app.getResources().getDisplayMetrics().density;
        float screen = app.getResources().getDisplayMetrics().heightPixels;
        for (int tv = 0; tv < 2; tv++) {
            for (int size = KeyboardPlace.SMALL; size <= KeyboardPlace.LARGE; size++) {
                for (String language : new String[]{"en", "ar"}) {
                    KeyboardPlace place = new KeyboardPlace(tv == 1, 24f);
                    place.size(size);
                    v.setLanguage(language);
                    v.usePlace(place);
                    lay();
                    String what = (tv == 1 ? "TV " : "") + size + " " + language;
                    RectF key = v.letters().get(4).r;
                    float shape = key.width() / key.height();
                    assertTrue(what + ": " + shape + " times as wide as tall", shape > 0.95f && shape < 1.4f);
                    assertTrue(what + ": " + key.height() / d + " dp tall", key.height() >= 25 * d);
                    assertTrue(what + " takes " + v.panelRect().height() / screen, v.panelRect().height() < screen * 0.6f);
                }
            }
        }
    }

    @Test
    public void itsEdgesAreDraggedToAnySize() {
        float d = app.getResources().getDisplayMetrics().density;
        RectF was = v.panelRect();
        v.dragEdges(KeyboardPlace.LEFT | KeyboardPlace.TOP, -40 * d, -30 * d);
        RectF now = v.panelRect();
        assertEquals("the side across stays", was.right, now.right, 1f);
        assertEquals("and the foot", was.bottom, now.bottom, 1f);
        assertEquals(was.left - 40 * d, now.left, 1f);
        assertEquals(was.top - 30 * d, now.top, 1f);
        v.dragEdges(KeyboardPlace.RIGHT, 100000, 0);
        lay();
        now = v.panelRect();
        assertTrue("on the screen: " + now, now.right <= app.getResources().getDisplayMetrics().widthPixels);
        for (KeyboardView.Key k : v.letters()) {
            assertTrue("every key is on the panel", k.r.left >= 0 && k.r.width() > 10 * d && k.r.height() > 10 * d
                    && k.r.bottom <= now.height());
        }
        v.dragEdges(KeyboardPlace.LEFT | KeyboardPlace.BOTTOM, 100000, -100000);
        now = v.panelRect();
        assertTrue("never too small to read: " + now, now.width() >= 295 * d && now.height() >= 139 * d);
    }

    @Test
    public void aTvKeepsASizeOfItsOwn() {
        android.content.SharedPreferences p = PocketKeyboardService.prefs(app);
        KeyboardPlace tv = KeyboardPlace.read(p, true, 24f);
        tv.drag(KeyboardPlace.TOP, 0, -50, 711, 400);
        android.content.SharedPreferences.Editor e = p.edit();
        tv.save(e);
        e.commit();
        assertEquals(KeyboardPlace.OWN, KeyboardPlace.read(p, true, 24f).size());
        assertEquals("the handheld's stays", KeyboardPlace.MEDIUM, KeyboardPlace.read(p, false, 24f).size());
        assertEquals(tv.height(711, 400), KeyboardPlace.read(p, true, 24f).height(711, 400), 0.01f);
        KeyboardPlace again = KeyboardPlace.read(p, true, 24f);
        again.reset();
        e = p.edit();
        again.save(e);
        e.commit();
        assertEquals(KeyboardPlace.MEDIUM, KeyboardPlace.read(p, true, 24f).size());
        com.limelight.pocket.DockMode.setMode(app, com.limelight.pocket.DockMode.DOCKED);
        assertTrue("docked, the TV's counts", KeyboardPlace.now(app).tv);
        com.limelight.pocket.DockMode.setMode(app, com.limelight.pocket.DockMode.HANDHELD);
        assertFalse(KeyboardPlace.now(app).tv);
        com.limelight.pocket.DockMode.setMode(app, com.limelight.pocket.DockMode.AUTO);
    }

    @Test
    public void onAPhoneHeldUprightItStillFits() {
        KeyboardPlace place = new KeyboardPlace(false, 0f);
        assertTrue(place.width(360, 800) <= 348f);
        assertTrue("a TV with more room gets more of it", place.width(1280, 720) > 800f);
    }

    @Test
    public void aFingerFindsTheEdges() {
        RectF p = new RectF(100, 200, 600, 400);
        assertEquals(KeyboardPlace.LEFT | KeyboardPlace.TOP, KeyboardSizeActivity.edgesAt(p, 95, 195, 30, 22));
        assertEquals(KeyboardPlace.RIGHT, KeyboardSizeActivity.edgesAt(p, 610, 300, 30, 22));
        assertEquals(KeyboardPlace.BOTTOM, KeyboardSizeActivity.edgesAt(p, 350, 390, 30, 22));
        assertEquals("inside, it is moved", 0, KeyboardSizeActivity.edgesAt(p, 350, 300, 30, 22));
        assertEquals("far away, nothing", 0, KeyboardSizeActivity.edgesAt(p, 350, 100, 30, 22));
    }

    @Test
    public void upFromTheLettersIsWhatIsOffered() {
        v.setSuggestions(three());
        toTheTopRow();
        String left = v.selected().text;
        v.moveV(-1);
        assertEquals(KeyboardView.CHIP, v.selected().type);
        assertNotNull(v.suggestion(v.selected().index));
        v.moveV(1);
        assertEquals("back where the letters were left", left, v.selected().text);
        v.moveV(-1);
        v.moveV(-1);
        assertTrue("round to the bottom row", v.selected().type != KeyboardView.CHIP && v.selected().type != KeyboardView.CHAR);
        assertEquals("want", v.best().text);
    }

    @Test
    public void anEmptyStripIsPassedOver() {
        v.setSuggestions(Collections.emptyList());
        toTheTopRow();
        v.moveV(-1);
        assertTrue(v.selected().type != KeyboardView.CHAR && v.selected().type != KeyboardView.CHIP);
        assertNull(v.best());
        // The light is on one of them as they go
        v.setSuggestions(three());
        toTheTopRow();
        v.moveV(-1);
        assertEquals(KeyboardView.CHIP, v.selected().type);
        v.setSuggestions(Collections.emptyList());
        assertEquals(KeyboardView.CHAR, v.selected().type);
    }

    @Test
    public void theFirstTimesItSaysWhatTheButtonsDo() {
        v.setGreeting(true);
        v.setSuggestions(three());
        assertNull("L3 takes nothing that isn't seen", v.best());
        v.setSuggestions(Collections.singletonList(Suggestion.clip("copied", false)));
        assertNotNull("what was copied is worth more", v.best());
        v.typed();
        v.setSuggestions(three());
        assertEquals("want", v.best().text);
    }

    @Test
    public void whatWasCopiedIsOnAPageOfItsOwn() {
        v.toggleClips();
        lay();
        assertTrue(v.onClips());
        assertEquals("nothing yet: the bottom row", false, v.selected().type == KeyboardView.CLIP);
        Clips clips = new Clips();
        for (int i = 0; i < 8; i++) {
            clips.copied("text " + i, false, false, 5000L * (i + 1));
        }
        v.setClips(clips.shown(50000));
        lay();
        v.toggleClips();
        v.toggleClips();
        lay();
        assertEquals("the newest is chosen", "text 7", v.selected().text);
        assertEquals(KeyboardView.CLIP, v.selected().type);
        v.moveH(1);
        assertEquals("text 6", v.selected().text);
        for (int i = 0; i < 6; i++) {
            v.moveH(1);
        }
        assertEquals("on to the next lines", "text 0", v.selected().text);
        v.moveV(1);
        assertTrue("then the bottom row", v.selected().type != KeyboardView.CLIP);
        v.toggleClips();
        assertTrue(v.onLetters());
        assertEquals(KeyboardView.CHAR, v.selected().type);
    }

    @Test
    public void copyAndPasteStandOverIt() {
        v.toggleClips();
        lay();
        for (int i = 0; i < 6 && v.selected().type != KeyboardView.EDIT; i++) {
            v.moveV(-1);
        }
        assertEquals(KeyboardView.EDIT, v.selected().type);
        List<Integer> does = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            does.add(v.selected().index);
            v.moveH(1);
        }
        assertTrue(does.containsAll(Arrays.asList(android.R.id.selectAll, android.R.id.copy, android.R.id.cut, android.R.id.paste)));
    }

    @Test
    public void theEmojiGoByGroups() {
        v.toggleEmoji();
        lay();
        assertTrue(v.onEmoji());
        assertEquals(KeyboardView.CHAR, v.selected().type);
        String recent = v.selected().text;
        assertEquals(Emoji.recent(app).get(0), recent);
        List<Emoji.Group> groups = Emoji.groups(app);
        v.jumpGroup(1);
        assertEquals(groups.get(0).all.get(0), v.selected().text);
        v.jumpGroup(1);
        assertEquals(groups.get(1).all.get(0), v.selected().text);
        v.jumpGroup(-1);
        v.jumpGroup(-1);
        v.jumpGroup(-1);
        assertEquals(recent, v.selected().text);
        v.openGroup(groups.size());
        assertEquals(groups.get(groups.size() - 1).all.get(0), v.selected().text);
        Emoji.used(app, groups.get(3).all.get(5));
        assertEquals("the one used last leads", groups.get(3).all.get(5), Emoji.recent(app).get(0));
    }

    @Test
    public void aHeldLetterHasOtherForms() {
        v.selectType(KeyboardView.CHAR);
        KeyboardView.Key e = key("e");
        assertTrue(v.hasForms(e));
        assertTrue(v.openForms(e));
        v.moveV(1);
        assertTrue("up and down do nothing meanwhile", v.formsOpen());
        String first = v.takeForm();
        assertEquals("its number first", "3", first);
        assertFalse(v.formsOpen());
        v.openForms(e);
        v.moveH(1);
        assertEquals("\u00e9", v.takeForm());
        KeyboardView.Key p = key("p");
        v.openForms(p);
        assertEquals("0", v.takeForm());
        assertNull(v.takeForm());
        assertFalse("nothing else to give", v.openForms(key("g")));
    }

    @Test
    public void theFormsOnTheRightSideGoTheOtherWay() {
        KeyboardView.Key o = key("o");
        v.openForms(o);
        v.moveH(-1);
        assertEquals("9 first, then to the left", "\u00f3", v.takeForm());
    }

    @Test
    public void aFingerHoldsATapTypes() {
        // (on a screen, where what is put off for a moment does happen; a frame every 16 ms of its clock)
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        Robolectric.buildActivity(Activity.class).setup().get().setContentView(v);
        ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS);
        v.layNow();
        KeyboardView.Key a = key("g");
        tap(a, 40);
        assertEquals(Arrays.asList("0g"), typed);
        typed.clear();
        tap(key("a"), 600);
        assertEquals(1, typed.size());
        assertEquals("form \u00e0", typed.get(0));
    }

    private void tap(KeyboardView.Key k, int ms) {
        RectF panel = v.panelRect();
        float x = k.r.centerX();
        float y = panel.top + k.r.centerY();
        long now = SystemClock.uptimeMillis();
        v.onTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0));
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
        v.onTouchEvent(MotionEvent.obtain(now, now + ms, MotionEvent.ACTION_UP, x, y, 0));
    }

    /** The key that says this, found the way a thumb does: with the D-pad. */
    private KeyboardView.Key key(String text) {
        for (int line = 0; line < 6; line++) {
            for (int i = 0; i < 12; i++) {
                if (v.selected().text.equals(text)) {
                    return v.selected();
                }
                v.moveH(1);
            }
            v.moveV(1);
        }
        throw new AssertionError("no " + text);
    }

    @Test
    public void theLightComesBackToTheLetters() {
        v.toggleEmoji();
        lay();
        v.showLetters();
        assertEquals(KeyboardView.CHAR, v.selected().type);
        v.toggleSymbols();
        assertFalse(v.onLetters());
        v.toggleSymbols();
        assertTrue(v.onLetters());
    }

    @Test
    public void anAddressHasItsSignsAtHand() {
        v.setKind(Field.EMAIL);
        lay();
        assertNotNull(key("@"));
        v.setKind(Field.SITE);
        lay();
        assertNotNull(key("/"));
    }

    @Test
    public void shiftGoesOnByItselfAndOffAgain() {
        v.setShift(true);
        assertTrue(v.shifted());
        v.setShift(false);
        assertFalse(v.shifted());
        // Put on by hand it stays for the next letter
        v.toggleShift();
        v.setShift(false);
        assertTrue(v.shifted());
        v.typed();
        assertFalse(v.shifted());
        // Put on by itself, one press takes it off
        v.setShift(true);
        v.toggleShift();
        assertFalse(v.shifted());
        v.toggleShift();
        v.toggleShift();
        v.typed();
        assertTrue("twice: it stays", v.shifted());
        v.setLanguage("ar");
        v.setShift(true);
        assertFalse("Arabic has no capitals", v.shifted());
    }
}
