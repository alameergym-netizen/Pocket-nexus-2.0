package com.limelight.pocket;

import android.app.Application;
import android.os.Looper;
import java.util.concurrent.TimeUnit;
import static org.robolectric.Shadows.shadowOf;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.LooperMode;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 33, application = Application.class, qualifiers = "w960dp-h540dp-land")
public class HorizonSettingsFocusTest {
    // The categories, in order: Picture, In the game, Sound, Buttons, Keys & mouse, Connection, Look,
    // Library, System. Picture is the first, so the ones switched between here are two others: the
    // first must never take the selection.
    private static final int KEYS = 4;
    private static final int SYSTEM = 8;
    private static final int TABS = 9;

    @Test(timeout = 60000) public void rebuildingFocusedRowsKeepsTheExplicitTabSelected() {
        PocketPrefs.prefs(RuntimeEnvironment.getApplication()).edit()
                .putBoolean(PocketPrefs.KEY_FIRST_RUN_DONE, true)
                .putBoolean(PocketPrefs.KEY_ONBOARDING_PENDING, false)
                .putInt("pocket_defaults_version", 4)
                .putBoolean(PocketPrefs.KEY_ANIMATIONS, false)
                .putBoolean(PocketPrefs.KEY_UI_SOUNDS, false)
                .putBoolean(PocketPrefs.KEY_HAPTICS, false).commit();
        ActivityController<QuickSettingsActivity> controller = Robolectric.buildActivity(QuickSettingsActivity.class).create();
        try {
            QuickSettingsActivity activity = controller.get();
            // Exercise the real Settings view/focus tree; complete window lifecycle
            // and controller/touch behavior are covered by the Android emulator.
            View decor = activity.getWindow().getDecorView();
            decor.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
            decor.layout(0, 0, 1920, 1080);
            LinearLayout tabs = activity.findViewById(R.id.pocketTabs);
            LinearLayout rows = activity.findViewById(R.id.pocketRows);
            tabs.getChildAt(0).requestFocusFromTouch();
            // Repeated touch selections replace the currently focused row subtree.
            // Android may move that focus to the first tab while removing it.
            for (int i = 0; i < 3; i++) {
                tabs.getChildAt(KEYS).performClick();
                assertTrue(tabs.getChildAt(KEYS).isSelected());
                assertFalse(tabs.getChildAt(0).isSelected());
                assertTrue(contains(rows, activity.getString(R.string.pocket_header_keyboard)));
                assertTrue(contains(rows, activity.getString(R.string.pocket_set_mouse_speed)));
                tabs.getChildAt(SYSTEM).performClick();
                assertTrue(tabs.getChildAt(SYSTEM).isSelected());
                assertFalse(tabs.getChildAt(0).isSelected());
            }
        } finally { controller.destroy(); }
    }

    @Test(timeout = 60000) public void aRealWindowKeepsTheClickedTabUntilItsNewRowsCanTakeFocus() {
        PocketPrefs.prefs(RuntimeEnvironment.getApplication()).edit()
                .putBoolean(PocketPrefs.KEY_FIRST_RUN_DONE, true)
                .putBoolean(PocketPrefs.KEY_ONBOARDING_PENDING, false)
                .putInt("pocket_defaults_version", 4)
                .putBoolean(PocketPrefs.KEY_ANIMATIONS, false)
                .putBoolean(PocketPrefs.KEY_UI_SOUNDS, false)
                .putBoolean(PocketPrefs.KEY_HAPTICS, false).commit();
        ActivityController<QuickSettingsActivity> controller = Robolectric.buildActivity(QuickSettingsActivity.class).setup();
        try {
            QuickSettingsActivity activity = controller.get();
            LinearLayout tabs = activity.findViewById(R.id.pocketTabs);
            LinearLayout rows = activity.findViewById(R.id.pocketRows);
            for (int index : new int[] {KEYS, SYSTEM, KEYS}) {
                tabs.getChildAt(index).performClick();
                assertTrue(tabs.getChildAt(index).isSelected());
                shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS);
                assertTrue(tabs.getChildAt(index).isSelected());
                assertFalse(tabs.getChildAt(0).isSelected());
                if (index == KEYS) assertTrue(contains(rows, activity.getString(R.string.pocket_set_mouse_speed)));
            }
        } finally { controller.pause().stop().destroy(); }
    }

    @Test(timeout = 60000) public void everyTabBuildsAndEveryRowHasItsIcon() {
        quietPrefs();
        ActivityController<QuickSettingsActivity> controller = Robolectric.buildActivity(QuickSettingsActivity.class).setup();
        try {
            QuickSettingsActivity activity = controller.get();
            LinearLayout tabs = activity.findViewById(R.id.pocketTabs);
            LinearLayout rows = activity.findViewById(R.id.pocketRows);
            assertEquals(TABS, tabs.getChildCount());
            for (int t = 0; t < TABS; t++) {
                tabs.getChildAt(t).performClick();
                shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS);
                assertTrue(tabs.getChildAt(t).isSelected());
                int shown = 0;
                for (int i = 0; i < rows.getChildCount(); i++) {
                    View child = rows.getChildAt(i);
                    if (!"pocket_row".equals(child.getTag())) continue;
                    // Every row starts with its icon, then its words
                    View first = ((ViewGroup) child).getChildAt(0);
                    assertFalse("tab " + t + " row " + i + " has no icon", first instanceof TextView || first instanceof ViewGroup);
                    if (child.getVisibility() == View.VISIBLE) shown++;
                }
                assertTrue("tab " + t + " shows rows", shown > 3);
            }
        } finally { controller.pause().stop().destroy(); }
    }

    @Test(timeout = 60000) public void aFoldOpensToShowItsRowsAndClosesAgain() {
        quietPrefs();
        ActivityController<QuickSettingsActivity> controller = Robolectric.buildActivity(QuickSettingsActivity.class).setup();
        try {
            QuickSettingsActivity activity = controller.get();
            LinearLayout tabs = activity.findViewById(R.id.pocketTabs);
            LinearLayout rows = activity.findViewById(R.id.pocketRows);
            tabs.getChildAt(KEYS).performClick();
            shadowOf(Looper.getMainLooper()).idleFor(40, TimeUnit.MILLISECONDS);
            View fold = rowWith(rows, activity.getString(R.string.pocket_header_macros));
            View macro = rowWith(rows, activity.getString(R.string.pocket_macro_n, 1));
            assertNotNull(fold);
            assertNotNull(macro);
            assertEquals(View.GONE, macro.getVisibility());
            fold.performClick();
            assertEquals(View.VISIBLE, macro.getVisibility());
            fold.performClick();
            assertEquals(View.GONE, macro.getVisibility());
        } finally { controller.pause().stop().destroy(); }
    }

    private static void quietPrefs() {
        PocketPrefs.prefs(RuntimeEnvironment.getApplication()).edit()
                .putBoolean(PocketPrefs.KEY_FIRST_RUN_DONE, true)
                .putBoolean(PocketPrefs.KEY_ONBOARDING_PENDING, false)
                .putInt("pocket_defaults_version", 4)
                .putBoolean(PocketPrefs.KEY_ANIMATIONS, false)
                .putBoolean(PocketPrefs.KEY_UI_SOUNDS, false)
                .putBoolean(PocketPrefs.KEY_HAPTICS, false).commit();
    }

    private static View rowWith(LinearLayout rows, String title) {
        for (int i = 0; i < rows.getChildCount(); i++) {
            View child = rows.getChildAt(i);
            if ("pocket_row".equals(child.getTag()) && contains(child, title)) return child;
        }
        return null;
    }

    private static boolean contains(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (contains(group.getChildAt(i), text)) return true;
        }
        return false;
    }
}
