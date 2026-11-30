package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.List;

/** View pages (the Headphones Center) widen the card and give the width back afterwards. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, qualifiers = "w960dp-h540dp-land")
public class StreamMenuViewPageTest {
    private static int px(int dp) {
        return Math.round(dp * RuntimeEnvironment.getApplication().getResources().getDisplayMetrics().density);
    }

    private static int cardWidth(StreamMenuView menu) throws Exception {
        java.lang.reflect.Field f = StreamMenuView.class.getDeclaredField("card");
        f.setAccessible(true);
        return ((View) f.get(menu)).getLayoutParams().width;
    }

    private static void press(StreamMenuView menu, int code) {
        menu.handleKey(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        menu.handleKey(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    private static List<StreamMenuView.Item> rows() {
        return Collections.singletonList(StreamMenuView.Item.action("Row", () -> { }));
    }

    @Test
    public void aViewPageWidensTheCardAndBGivesTheWidthBack() throws Exception {
        StreamMenuView menu = new StreamMenuView(RuntimeEnvironment.getApplication());
        menu.setPlacement(true, 336);
        menu.show("Device", null, null, rows());
        assertEquals(px(336), cardWidth(menu));
        View content = new TextView(RuntimeEnvironment.getApplication());
        menu.pushView("Headphones", content);
        assertTrue(menu.isCurrentView(content));
        assertTrue(menu.holdsView(content));
        assertEquals(px(660), cardWidth(menu));
        press(menu, KeyEvent.KEYCODE_BUTTON_B);
        assertFalse(menu.holdsView(content));
        assertEquals(px(336), cardWidth(menu));
    }

    @Test
    public void aNewPlacementAfterAViewPageIsNotUndoneByTheOldWidth() throws Exception {
        StreamMenuView menu = new StreamMenuView(RuntimeEnvironment.getApplication());
        menu.setPlacement(true, 336);
        menu.show("Device", null, null, rows());
        menu.pushView("Headphones", new TextView(RuntimeEnvironment.getApplication()));
        menu.hide();
        menu.setPlacement(true, 400);
        menu.show("Device", null, null, rows());
        assertEquals("the remembered 336 dp must not override the new placement", px(400), cardWidth(menu));
    }

    @Test
    public void aPlacementWhileAViewPageShowsIsWhereBReturns() throws Exception {
        StreamMenuView menu = new StreamMenuView(RuntimeEnvironment.getApplication());
        menu.setPlacement(true, 336);
        menu.show("Device", null, null, rows());
        menu.pushView("Headphones", new TextView(RuntimeEnvironment.getApplication()));
        menu.setPlacement(true, 420);
        assertEquals("the view page keeps its width", px(660), cardWidth(menu));
        press(menu, KeyEvent.KEYCODE_BUTTON_B);
        assertEquals(px(420), cardWidth(menu));
    }
}
