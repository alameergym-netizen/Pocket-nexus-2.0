package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import com.limelight.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A menu's options under headings: the same order whoever brought them, and none lost. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class MenuSectionsTest {

    private static final int[][] SECTIONS = {
            {R.string.pocket_menu_start, R.string.pocket_hero_play, R.string.pocket_quick_play, R.string.pocket_pclib_button},
            {R.string.pocket_menu_this_pc, R.string.pocket_sm_power, R.string.pcview_menu_delete_pc}
    };

    private final Context c = RuntimeEnvironment.getApplication();

    private static List<StreamMenuView.Item> rows(String... titles) {
        List<StreamMenuView.Item> rows = new ArrayList<>();
        for (String title : titles) {
            rows.add(StreamMenuView.Item.action(title, () -> { }));
        }
        return rows;
    }

    private static List<String> words(List<StreamMenuView.Item> rows) {
        List<String> words = new ArrayList<>();
        for (StreamMenuView.Item each : rows) {
            words.add(each.header ? "# " + each.title : each.title);
        }
        return words;
    }

    @Test
    public void whatBelongsTogetherStandsTogether() {
        List<StreamMenuView.Item> out = MenuSections.arrange(c, rows(c.getString(R.string.pcview_menu_delete_pc),
                "Something new", c.getString(R.string.pocket_pclib_button), c.getString(R.string.pocket_sm_power),
                c.getString(R.string.pocket_quick_play, "Neon Harbor"), c.getString(R.string.pocket_hero_play)), SECTIONS);
        assertEquals(Arrays.asList("# Start", "Play", "Play Neon Harbor", "PC games",
                "# This PC", "PC power", "Delete this PC", "Something new"), words(out));
    }

    /** One heading over everything would say nothing. */
    @Test
    public void aShortMenuHasNoHeading() {
        List<StreamMenuView.Item> out = MenuSections.arrange(c, rows("PC games", "Play"), SECTIONS);
        assertEquals(Arrays.asList("Play", "PC games"), words(out));
        assertFalse(out.get(0).header);
    }

    @Test
    public void aScreenWithoutSectionsKeepsItsOrder() {
        List<StreamMenuView.Item> in = rows("B", "A");
        assertSame(in, MenuSections.arrange(c, in));
        assertTrue(MenuSections.arrange(c, new ArrayList<>(), SECTIONS).isEmpty());
    }
}
