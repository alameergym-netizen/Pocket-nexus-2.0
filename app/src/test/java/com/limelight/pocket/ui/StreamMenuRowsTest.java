package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ConsoleActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** The in-stream menu's rows: A and left / right can do different things; the tiles stay live. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, qualifiers = "w731dp-h411dp-land")
public class StreamMenuRowsTest {

    private static void press(StreamMenuView menu, int code) {
        menu.handleKey(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        menu.handleKey(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    private static TextView find(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())
                && view.getVisibility() == View.VISIBLE) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = find(group.getChildAt(i), text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Test
    public void aTogglesWhileLeftAndRightStepTheValue() {
        StreamMenuView menu = new StreamMenuView(RuntimeEnvironment.getApplication());
        AtomicInteger speed = new AtomicInteger(60);
        AtomicInteger toggles = new AtomicInteger();
        List<StreamMenuView.Item> rows = Collections.singletonList(
                StreamMenuView.Item.value("Mouse mode", "Off · speed 60%", direction -> {
                    speed.addAndGet(10 * direction);
                    return (toggles.get() % 2 == 1 ? "On" : "Off") + " · speed " + speed.get() + "%";
                }).withPress(direction -> {
                    toggles.incrementAndGet();
                    return (toggles.get() % 2 == 1 ? "On" : "Off") + " · speed " + speed.get() + "%";
                }));
        menu.show("Skyline Drift", "GAMING-PC", null, rows);

        press(menu, KeyEvent.KEYCODE_DPAD_LEFT);
        press(menu, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(40, speed.get());
        assertEquals(0, toggles.get());

        press(menu, KeyEvent.KEYCODE_BUTTON_A);
        assertEquals(1, toggles.get());
        assertEquals(40, speed.get());
        // It stays open: the change shows in the row
        assertTrue(menu.isShowing());
        assertNotNull(find(menu, "‹  On · speed 40%  ›"));
    }

    @Test
    public void aDangerRowStillAsksBeforeItQuits() {
        StreamMenuView menu = new StreamMenuView(RuntimeEnvironment.getApplication());
        AtomicInteger quit = new AtomicInteger();
        menu.show("Skyline Drift", null, null, Collections.singletonList(
                StreamMenuView.Item.confirm("Quit game", quit::incrementAndGet).withDanger()));
        press(menu, KeyEvent.KEYCODE_BUTTON_A);
        assertEquals(0, quit.get());
        press(menu, KeyEvent.KEYCODE_BUTTON_A);
        assertEquals(1, quit.get());
    }

    @Test
    public void statTilesChangeTheirWordsInPlace() {
        StreamMenuView menu = new StreamMenuView(RuntimeEnvironment.getApplication());
        menu.setStatTiles(Arrays.asList(new String[]{"2 ms", "Ping"}, new String[]{"120", "FPS"}));
        TextView ping = find(menu, "2 ms");
        assertNotNull(ping);
        menu.setStatTiles(Arrays.asList(new String[]{"3 ms", "Ping"}, new String[]{"118", "FPS"}));
        assertSame(ping, find(menu, "3 ms"));
        assertNotNull(find(menu, "118"));
        menu.setStatTiles(null);
        assertNull(find(menu, "3 ms"));
    }

    @Test
    public void theNoteBesideTheCardShowsOnlyWhenGiven() {
        StreamMenuView menu = new StreamMenuView(RuntimeEnvironment.getApplication());
        menu.setPlacement(true, 384);
        menu.setAsideNote("The game keeps running behind the menu");
        assertNotNull(find(menu, "The game keeps running behind the menu"));
        menu.setAsideNote(null);
        assertNull(find(menu, "The game keeps running behind the menu"));
    }

    /** "Change" stands at the foot only while left and right change something. */
    @Test
    public void theFootSaysChangeOnlyWhereSomethingChanges() {
        Application app = RuntimeEnvironment.getApplication();
        StreamMenuView menu = new StreamMenuView(app);
        ConsoleActivity.Hint change = ConsoleActivity.hintSides(app, R.string.pocket_hint_change);
        String word = app.getString(R.string.pocket_hint_change);
        menu.show("Skyline Drift", null, null, Collections.singletonList(
                StreamMenuView.Item.value("Volume", "70%", direction -> "75%")), change);
        assertTrue(((View) find(menu, word).getParent()).getVisibility() == View.VISIBLE);
        menu.push("Shortcuts", Collections.singletonList(StreamMenuView.Item.action("Alt + F4", () -> { })));
        assertEquals(View.GONE, ((View) find(menu, word).getParent()).getVisibility());
    }
}
