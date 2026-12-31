package com.limelight.pocket.mouse;

import android.app.Application;
import android.content.SharedPreferences;

import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.ui.PocketIcons;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Every button can be given anything the mouse can do, and starts with something sensible. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class MouseButtonsTest {

    private final Application app = RuntimeEnvironment.getApplication();
    private final SharedPreferences prefs = PocketPrefs.prefs(app);

    @Test
    public void aRealMouseStartsWithItsTwoButtonsOnAAndB() {
        assertEquals(MouseAction.CLICK, MouseButtons.get(prefs, true, MouseButton.A, false));
        assertEquals(MouseAction.MENU, MouseButtons.get(prefs, true, MouseButton.B, false));
        Set<MouseAction> all = new HashSet<>();
        for (MouseButton b : MouseButton.values()) {
            all.add(MouseButtons.get(prefs, true, b, false));
            all.add(MouseButtons.get(prefs, true, b, true));
        }
        // What the screen is otherwise touched for has a button from the start
        for (MouseAction a : new MouseAction[]{MouseAction.BACK, MouseAction.HOME, MouseAction.RECENTS, MouseAction.KEYBOARD,
                MouseAction.WHEEL_UP, MouseAction.WHEEL_DOWN, MouseAction.WHEEL_LEFT, MouseAction.WHEEL_RIGHT,
                MouseAction.NOTIFICATIONS, MouseAction.QUICK_PANEL, MouseAction.MIDDLE, MouseAction.GRIP, MouseAction.COPY,
                MouseAction.PASTE, MouseAction.HELP}) {
            assertTrue(a.name(), all.contains(a));
        }
    }

    @Test
    public void whatTheyStartWithIsPossible() {
        for (boolean real : new boolean[]{true, false}) {
            for (MouseButton b : MouseButton.values()) {
                MouseAction does = MouseButtons.usual(real, b, false);
                MouseAction held = MouseButtons.usual(real, b, true);
                assertTrue(b + " " + does, does.can(real));
                assertTrue(b + " held " + held, held.can(real) && !held.whileDown());
                assertTrue(b + " has nothing left for holding it", !does.whileDown() || held == MouseAction.NONE);
            }
        }
    }

    @Test
    public void eachKindOfMouseKeepsItsOwnButtons() {
        MouseButtons.set(prefs, true, MouseButton.X, false, MouseAction.LOCK);
        MouseButtons.set(prefs, true, MouseButton.X, true, MouseAction.UNDO);
        assertEquals(MouseAction.LOCK, MouseButtons.get(prefs, true, MouseButton.X, false));
        assertEquals(MouseAction.UNDO, MouseButtons.get(prefs, true, MouseButton.X, true));
        assertEquals("the finger's are as they were", MouseAction.MENU, MouseButtons.get(prefs, false, MouseButton.X, false));
        assertEquals(2, MouseButtons.changed(prefs, true));
        assertEquals(0, MouseButtons.changed(prefs, false));
        MouseButtons.set(prefs, true, MouseButton.X, false, MouseAction.BACK);
        assertEquals("back to what it was is no change", 1, MouseButtons.changed(prefs, true));
        MouseButtons.set(prefs, false, MouseButton.L1, false, MouseAction.NONE);
        assertEquals("a button can be left alone", MouseAction.NONE, MouseButtons.get(prefs, false, MouseButton.L1, false));
        MouseButtons.reset(prefs, true);
        assertEquals(0, MouseButtons.changed(prefs, true));
        assertEquals(1, MouseButtons.changed(prefs, false));
    }

    @Test
    public void somethingUnknownIsLeftOut() {
        prefs.edit().putString("pocket_amouse_do_real_a", "FROM_A_NEWER_VERSION")
                .putString("pocket_amouse_do_touch_m1", MouseAction.COPY.name()).commit();
        assertEquals(MouseAction.CLICK, MouseButtons.get(prefs, true, MouseButton.A, false));
        assertEquals("a finger has no keys", MouseAction.RECENTS, MouseButtons.get(prefs, false, MouseButton.M1, false));
    }

    @Test
    public void onlyWhatItCanDoIsOffered() {
        List<MouseAction> finger = MouseAction.choices(false, false);
        for (MouseAction a : new MouseAction[]{MouseAction.COPY, MouseAction.MIDDLE, MouseAction.FORWARD, MouseAction.PAGE_UP}) {
            assertFalse(a.name(), finger.contains(a));
            assertTrue(a.name(), MouseAction.choices(true, false).contains(a));
        }
        for (MouseAction a : MouseAction.choices(true, true)) {
            assertFalse(a + " lasts while a button is down", a.whileDown());
        }
        for (boolean real : new boolean[]{true, false}) {
            Set<String> names = new HashSet<>();
            int group = 0;
            for (MouseAction a : MouseAction.choices(real, false)) {
                assertTrue(a + " has no picture", PocketIcons.has(a.icon));
                assertTrue(a + " is called like another", names.add(app.getString(a.label(real))));
                assertTrue("the groups are in order", a.group >= group && a.group < MouseAction.GROUPS.length);
                group = a.group;
            }
        }
    }

    @Test
    public void everyKeyAButtonCanPressIsOnTheKeyboard() {
        Set<Integer> has = new HashSet<>();
        for (int key : Uhid.KEYS) {
            has.add(key);
        }
        for (MouseAction a : MouseAction.values()) {
            assertTrue(a.name(), a.key == 0 || has.contains(a.key));
            assertTrue("a finger has no keys: " + a, a.key == 0 || !a.can(false));
        }
    }

    @Test
    public void theNoteAtTheFootNamesEachThing() {
        String[] some = AndroidMouse.hints(app, true, "L3+R3", false);
        String[] all = AndroidMouse.hints(app, true, "L3+R3", true);
        assertEquals(0, some.length % 2);
        assertEquals("A", some[0]);
        assertEquals(app.getString(MouseAction.CLICK.label), some[1]);
        assertEquals("B", some[2]);
        assertEquals(app.getString(MouseAction.MENU.label), some[3]);
        assertTrue(Arrays.asList(some).contains("L3+R3"));
        assertTrue("all of them: " + all.length, all.length / 2 >= MouseButton.values().length);
        assertFalse("no shortcut, no word of it", Arrays.asList(AndroidMouse.hints(app, false, null, false)).contains(null));
    }

    /** The maker's service cuts off what is longer, and the helper would never start. */
    @Test
    public void whatStartsTheHelperIsShortEnough() {
        for (String name : new String[]{"com.artemispocket", "com.artemispocket.debug", "com.pocketnexus.console",
                "com.pocketnexus.console.debug"}) {
            String apk = "/data/app/~~0123456789abcdefghijkl==/" + name + "-0123456789abcdefghijkl==/base.apk";
            String command = MakerService.command(apk, "pn0123456789", 10234);
            int length = command.getBytes(StandardCharsets.UTF_8).length;
            assertTrue(name + ": " + length, length <= MakerService.LONGEST);
            assertTrue(command, command.contains(MouseHelper.class.getName()));
        }
    }
}
