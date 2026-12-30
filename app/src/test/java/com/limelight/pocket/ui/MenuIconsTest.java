package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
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
import java.util.List;

/** Every option gets its picture by what it is called, wherever its menu was made. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class MenuIconsTest {

    private final Context c = RuntimeEnvironment.getApplication();

    private static StreamMenuView.Item row(String title) {
        return StreamMenuView.Item.action(title, () -> { });
    }

    @Test
    public void theOptionsOfAGameAndOfAPcHaveTheirPictures() {
        List<StreamMenuView.Item> rows = new ArrayList<>();
        for (int title : new int[]{R.string.pocket_hero_play, R.string.pocket_pclib_start_on_pc, R.string.pocket_pclib_hide,
                R.string.pocket_home_shortcut, R.string.pocket_art_change, R.string.pocket_rename, R.string.pocket_gs_title,
                R.string.pocket_fav_add, R.string.pocket_pin_add, R.string.pocket_set_sort, R.string.pocket_layout,
                R.string.pocket_nettest, R.string.pocket_companion_port, R.string.horizon_secure_status,
                R.string.pcview_menu_app_list, R.string.pcview_menu_delete_pc, R.string.pcview_menu_details}) {
            rows.add(row(c.getString(title)));
        }
        rows.add(row(c.getString(R.string.pocket_pclib_install_on, "DESKTOP")));
        rows.add(StreamMenuView.Item.header("More"));
        rows.add(StreamMenuView.Item.note("A word about it"));
        assertTrue(MenuIcons.dress(c, rows));
        for (StreamMenuView.Item each : rows) {
            if (each.header || each.isNote()) {
                assertNull(each.title, each.icon);
            }
            else {
                assertNotNull(each.title, each.icon);
                assertTrue(each.icon, PocketIcons.has(each.icon));
            }
        }
        assertEquals("DOWNLOAD", MenuIcons.of(c, c.getString(R.string.pocket_pclib_install_on, "DESKTOP")));
    }

    /** A page of plain choices stays plain: one picture among bare rows would look like a mistake. */
    @Test
    public void aPageOfPlainChoicesStaysPlain() {
        List<StreamMenuView.Item> rows = new ArrayList<>();
        rows.add(row("20 Mbps"));
        rows.add(row("40 Mbps"));
        rows.add(row(c.getString(R.string.pocket_nettest)));
        assertFalse(MenuIcons.dress(c, rows));
        for (StreamMenuView.Item each : rows) {
            assertNull(each.title, each.icon);
        }
    }
}
