package com.limelight.pocket;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.BuildConfig;
import com.limelight.KeyboardAccessibilityService;
import com.limelight.ProfilesActivity;
import com.limelight.R;
import com.limelight.pocket.mouse.AndroidMouseService;
import com.limelight.pocket.mouse.MouseAction;
import com.limelight.pocket.mouse.MouseButton;
import com.limelight.pocket.mouse.MouseButtons;
import com.limelight.pocket.mouse.MouseShortcut;
import com.limelight.pocket.mouse.RealMouse;
import com.limelight.preferences.AddComputerManually;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.StreamSettings;
import com.limelight.pocket.ui.FocusGlider;
import com.limelight.pocket.ui.IconTile;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketIcons;
import com.limelight.pocket.ui.PocketSlider;
import com.limelight.pocket.ui.PocketUi;
import com.limelight.pocket.ui.RowCards;
import com.limelight.pocket.ui.SettingDetails;
import com.limelight.pocket.ui.Skin;
import com.limelight.pocket.ui.SkinSwitch;
import com.limelight.pocket.ui.StreamMenuView;

import java.util.ArrayList;
import java.util.List;

/**
 * The console settings screen, laid out for a controller: nine categories down the side (L1 and
 * R1), their settings in sections on cards of glass (L2 and R2 jump between sections, left and
 * right change a value), and beside them a pane that says what the setting you are on is for and
 * shows everything it can be. X finds a setting by name, in English or Arabic. What is changed
 * less often sits in folds; the full Artemis settings are one row away.
 */
public class QuickSettingsActivity extends ConsoleActivity {

    @Override
    protected boolean allowsAutoResume() {
        return false;
    }


    private interface IndexGetter { int get(); }
    private interface IndexSetter { void set(int index); }
    private interface BoolGetter { boolean get(); }
    private interface BoolSetter { void set(boolean value); }
    private interface TextGetter { String get(); }

    // What you see and hear, what you hold and are connected with, and Pocket Nexus itself
    private static final int TAB_PICTURE = 0;
    private static final int TAB_PLAYING = 1;
    private static final int TAB_SOUND = 2;
    private static final int TAB_BUTTONS = 3;
    private static final int TAB_KEYS = 4;
    private static final int TAB_CONNECTION = 5;
    private static final int TAB_LOOK = 6;
    private static final int TAB_LIBRARY = 7;
    private static final int TAB_SYSTEM = 8;
    private static final int[] TAB_NAMES = {R.string.pocket_cat_picture, R.string.pocket_cat_playing,
            R.string.pocket_cat_sound, R.string.pocket_tab_buttons, R.string.pocket_cat_keys,
            R.string.pocket_tab_connection, R.string.pocket_tab_look, R.string.pocket_cat_library,
            R.string.pocket_tab_system};
    private static final int[] TAB_ABOUT = {R.string.pocket_cat_picture_about, R.string.pocket_cat_playing_about,
            R.string.pocket_cat_sound_about, R.string.pocket_cat_buttons_about, R.string.pocket_cat_keys_about,
            R.string.pocket_cat_connection_about, R.string.pocket_cat_look_about, R.string.pocket_cat_library_about,
            R.string.pocket_cat_system_about};
    private static final String[] TAB_ICONS = {"TV", "PLAY", "VOLUME_UP", "GAMEPAD", "KEYBOARD", "WIFI", "PALETTE",
            "GAME_BAR", "GEAR"};
    /** The pane beside the rows needs this much room (dp); without it a line at the foot does. */
    private static final int PANE_FROM_DP = 690;

    private static final int[] BITRATES_MBPS = {5, 10, 15, 20, 25, 30, 40, 50, 60, 80, 100, 120, 150};
    private static final int[] DEADZONES = {0, 2, 3, 4, 5, 6, 8, 10, 15, 20};
    private static final int[] MOUSE_SPEEDS = PreferenceConfiguration.MOUSE_EMULATION_SPEEDS;

    private final List<TextView> tabs = new ArrayList<>();
    private List<Runnable> rowRefreshers = new ArrayList<>();
    private Skin skin;
    private SettingDetails details;
    private boolean paneShown;
    private RowCards cards;
    private FocusGlider railGlider;
    private FocusGlider rowGlider;
    private String lastSearch = "";
    private View panelReturnFocus;
    private boolean movingFocus;
    private CancellationSignal panelRead;
    private LinearLayout rowsContainer;
    private ScrollView rowsScroll;
    private int currentTab = TAB_PICTURE;
    private boolean capturingHotkey;
    // What the capture panel is assigning: the menu button, or which key is Back / Home
    private static final int CAPTURE_MENU = 0;
    private static final int CAPTURE_BACK = 1;
    private static final int CAPTURE_HOME = 2;
    private static final int CAPTURE_M2 = 3;
    private int captureTarget = CAPTURE_MENU;
    private int swallowKeyUp = -1;
    private long lastCaptureEventTime = -1;
    private int lastCaptureKeyCode = -1;
    private final KeyboardAccessibilityService.KeyTestListener serviceCapture = event ->
            runOnUiThread(() -> {
                if (capturingHotkey) {
                    handleCaptureKey(event);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_quick_settings);

        skin = Skin.of(this);
        rowsContainer = findViewById(R.id.pocketRows);
        rowsScroll = findViewById(R.id.pocketRowsScroll);
        rowHelp = findViewById(R.id.pocketRowHelp);
        details = findViewById(R.id.pocketDetails);
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        paneShown = metrics.widthPixels / metrics.density >= PANE_FROM_DP;
        details.setVisibility(paneShown ? View.VISIBLE : View.GONE);

        com.limelight.pocket.ui.RailLayout rail = findViewById(R.id.pocketTabs);
        for (int i = 0; i < TAB_NAMES.length; i++) {
            final int index = i;
            TextView tab = new TextView(this);
            // They share the height there is, so all of them show; a little air between the groups
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            lp.topMargin = i == 0 ? 0 : i % 3 == 0 ? dp(9) : dp(2);
            tab.setLayoutParams(lp);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPaddingRelative(dp(12), 0, dp(16), 0);
            tab.setText(TAB_NAMES[i]);
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tab.setSingleLine(true);
            tab.setEllipsize(TextUtils.TruncateAt.END);
            tab.setCompoundDrawablePadding(dp(11));
            tab.setTypeface(PocketFonts.medium());
            tab.setFocusable(true);
            tab.setClickable(true);
            tab.setOnFocusChangeListener((v, hasFocus) -> {
                if (!hasFocus) {
                    return;
                }
                PocketUi.tick(this);
                if (!movingFocus && currentTab != index) {
                    selectTab(index, true);
                }
                showCategory();
            });
            tab.setOnClickListener(v -> {
                // The tab is already laid out. Give it focus before removing the
                // old rows, so Android cannot restore the first tab while
                // the new row subtree still has no measured focus targets.
                focusInSelectedTab(v);
                selectTab(index, false);
                rowsContainer.post(() -> {
                    if (currentTab == index && getCurrentFocus() == v
                            && !isFinishing() && !isConsolePanelShowing()) focusFirstRow();
                });
            });
            tab.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode != sideKey(v, true)) {
                    return false;
                }
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    focusFirstRow();
                }
                return true;
            });
            rail.addView(tab);
            tabs.add(tab);
        }
        rail.setMost(dp(TAB_NAMES.length * 40 + 30) + rail.getPaddingTop() + rail.getPaddingBottom());

        // Each section's rows on a card of glass, and one light that glides between the rows (and
        // one between the categories) as focus moves
        cards = new RowCards(rowsContainer, ROW_TAG);
        rowsContainer.setBackground(cards);
        railGlider = FocusGlider.install(rail, 12);
        rowGlider = FocusGlider.install(rowsContainer, 12);
        findViewById(R.id.pocketSearch).setOnClickListener(v -> askSearch());
        dress();

        int startTab = Math.max(0, Math.min(TAB_NAMES.length - 1, getIntent().getIntExtra("tab", TAB_PICTURE)));
        final int startRow = getIntent().getIntExtra("row", -1);
        getIntent().removeExtra("row");
        selectTab(startTab, true);
        startFocusOn(tabs.get(startTab));
        if (startRow >= 0) {
            // Built again for a new size or typeface: back on the row that did it
            rowsContainer.post(() -> focusRow(startRow));
        }
        ConsoleActivity.reveal(findViewById(R.id.pocketSettingsBody), 0);
    }

    // ---- The look, put on and changed in place ------------------------------------------------

    /** Everything on this screen in the look that is on now. */
    private void dress() {
        cards.wear(skin, glassBackdrop() != null
                ? new com.limelight.pocket.ui.LiveGlass.Lens(rowsContainer, glassBackdrop()) : null);
        railGlider.wear(skin);
        rowGlider.wear(skin);
        for (int i = 0; i < tabs.size(); i++) {
            TextView tab = tabs.get(i);
            tab.setTextColor(skin.railWords());
            tab.setBackground(skin.railFace(this, 12));
            android.graphics.drawable.Drawable icon = PocketIcons.drawable(TAB_ICONS[i], dp(17), skin.railIcons());
            icon.setBounds(0, 0, dp(17), dp(17));
            tab.setCompoundDrawablesRelative(icon, null, null, null);
        }
        ViewGroup search = findViewById(R.id.pocketSearch);
        fillHintBar(this, search, hintX(this, R.string.pocket_find_setting));
        hintsFor = -1;
        rowsContainer.invalidate();
    }

    /**
     * The look was changed on this very screen: it puts the new one on where it is (the backdrop's
     * colours flow in), and the row you are on keeps the focus.
     */
    private void wearLook() {
        skin = Skin.of(this);
        com.limelight.pocket.ui.AuroraView aurora = findViewById(R.id.pocketAurora);
        if (aurora != null) {
            aurora.preview(PocketPrefs.backdrop(this), skin);
        }
        installLiveGlass();
        dress();
        for (Row row : rows.values()) {
            row.wear();
        }
        details.wear(skin);
        showDetails();
        lookWorn();
    }

    /** This screen again, on the same row: for what can't be changed in place (sizes, typefaces). */
    private void buildAgain(long delay) {
        getIntent().putExtra("tab", currentTab);
        getIntent().putExtra("row", current != null ? rowsContainer.indexOfChild(current.view) : -1);
        rowsContainer.removeCallbacks(again);
        rowsContainer.postDelayed(again, delay);
    }

    private final Runnable again = this::recreate;

    @Override
    protected void onResume() {
        if (skin != null && lookChanged()) {
            // Back from the themes with another one on: it goes on in place
            wearLook();
        }
        super.onResume();
        // Values may have changed in the advanced screen or system settings
        refreshRows();
    }

    @Override
    protected void onMenuButton() {
        finish();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (capturingHotkey) {
            endHotkeyCapture();
        }
    }

    @Override
    protected void onStop() {
        if (cancelPanelRead()) hideConsolePanel();
        super.onStop();
    }

    private boolean cancelPanelRead() {
        if (panelRead == null) return false;
        panelRead.cancel();
        panelRead = null;
        return true;
    }

    @Override
    public void showConsolePanel(String title, String subtitle, String stats, List<StreamMenuView.Item> items) {
        cancelPanelRead();
        if (!isConsolePanelShowing()) panelReturnFocus = getCurrentFocus();
        boolean previous = movingFocus;
        movingFocus = true;
        try {
            super.showConsolePanel(title, subtitle, stats, items);
            focusConsolePanel();
        } finally { movingFocus = previous; }
    }

    @Override
    protected void onConsolePanelClosed() {
        cancelPanelRead();
        View previous = panelReturnFocus;
        panelReturnFocus = null;
        if (!isFinishing() && !tabs.isEmpty()) {
            if (previous == null || !previous.isAttachedToWindow() || !focusInSelectedTab(previous)) {
                focusInSelectedTab(tabs.get(currentTab));
            }
        }
        super.onConsolePanelClosed();
    }

    @Override
    protected boolean onShoulder(int direction) {
        int next = Math.max(0, Math.min(tabs.size() - 1, currentTab + direction));
        if (next != currentTab) {
            selectTab(next, true);
            tabs.get(next).requestFocus();
        }
        return true;
    }

    /** L2 / R2: the section before, the section after. */
    @Override
    protected boolean onTrigger(int direction) {
        List<View> firsts = new ArrayList<>();
        boolean fresh = true;
        for (int i = 0; i < rowsContainer.getChildCount(); i++) {
            View v = rowsContainer.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) {
                continue;
            }
            boolean isRow = ROW_TAG.equals(v.getTag());
            if (isRow && fresh) {
                firsts.add(v);
            }
            fresh = !isRow;
        }
        int at = current != null ? rowsContainer.indexOfChild(current.view) : -1;
        int here = -1;
        for (int i = 0; i < firsts.size(); i++) {
            if (rowsContainer.indexOfChild(firsts.get(i)) <= at) {
                here = i;
            }
        }
        // Back goes to the top of this section first
        int to = direction > 0 ? here + 1
                : here >= 0 && rowsContainer.indexOfChild(firsts.get(here)) < at ? here : here - 1;
        if (to >= 0 && to < firsts.size()) {
            focusRow(rowsContainer.indexOfChild(firsts.get(to)));
        }
        else if (to < 0) {
            tabs.get(currentTab).requestFocus();
        }
        return true;
    }

    @Override
    protected boolean onButtonX() {
        askSearch();
        return true;
    }

    @Override
    protected void onStatusTick() {
        if (currentTab == TAB_CONNECTION) {
            refreshRows();
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (capturingHotkey) {
            handleCaptureKey(event);
            return true;
        }
        lookOnly = false;
        if (isBooting()) {
            // Watching the boot: any button ends it (B would close Settings otherwise)
            return super.dispatchKeyEvent(event);
        }
        if (dispatchConsolePanelKey(event)) return true;
        if (swallowKeyUp >= 0 && event.getKeyCode() == swallowKeyUp) {
            // The release (and duplicate press) of the key that was just captured
            if (event.getAction() == KeyEvent.ACTION_UP) {
                swallowKeyUp = -1;
                return true;
            }
            if (event.getEventTime() == lastCaptureEventTime || event.getRepeatCount() > 0) {
                return true;
            }
            swallowKeyUp = -1; // a fresh press: handle it normally
        }
        int keyCode = event.getKeyCode();
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                PocketSounds.play(this, PocketSounds.BACK);
                View focus = getCurrentFocus();
                if (focus != null && focus.getParent() == rowsContainer) {
                    tabs.get(currentTab).requestFocus();
                }
                else {
                    finish();
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    // ---- Tabs ---------------------------------------------------------------------------

    private void selectTab(int index, boolean animate) {
        // Removing a focused row can synchronously focus the first tab. Keep the
        // explicit selection authoritative throughout the entire row rebuild.
        boolean previous = movingFocus;
        movingFocus = true;
        try { buildSelectedTab(index, animate); }
        finally { movingFocus = previous; }
    }

    private void buildSelectedTab(int index, boolean animate) {
        int from = currentTab;
        currentTab = index;
        for (int i = 0; i < tabs.size(); i++) {
            tabs.get(i).setSelected(i == index);
        }
        rowsContainer.removeAllViews();
        rowRefreshers.clear();
        rules.clear();
        hiddenBy.clear();
        rows.clear();
        touched(null);
        current = null;
        showHelp(null);
        build(index);
        rowsScroll.scrollTo(0, 0);
        showDetails();
        if (animate && PocketPrefs.animationsEnabled(this) && from != index) {
            // The new rows come in from the side of the tab you moved to
            float dy = index > from ? 16 : -16;
            com.limelight.pocket.ui.PocketMotion.cascade(rowsContainer, 0, 22, 0, dy, 10);
        }
    }

    /** Fills rowsContainer with a category's rows. */
    private void build(int index) {
        nextIcon = null;
        nextPress = 0;
        sectionIcon = "SLIDERS";
        section = null;
        foldStart = -1;
        foldKey = null;
        switch (index) {
            case TAB_PICTURE:
                buildPictureTab();
                break;
            case TAB_PLAYING:
                buildPlayingTab();
                break;
            case TAB_SOUND:
                buildSoundTab();
                break;
            case TAB_BUTTONS:
                buildButtonsTab();
                break;
            case TAB_KEYS:
                buildKeysTab();
                break;
            case TAB_CONNECTION:
                buildConnectionTab();
                break;
            case TAB_LOOK:
                buildLookTab();
                break;
            case TAB_LIBRARY:
                buildLibraryTab();
                break;
            case TAB_SYSTEM:
            default:
                buildSystemTab();
                break;
        }
    }

    /** Android restores a default focus while leaving touch mode. Keep the selected tab
     * during that transition, then allow normal tab navigation again. */
    private boolean focusInSelectedTab(View target) {
        boolean previous = movingFocus;
        movingFocus = true;
        try { return target.requestFocusFromTouch(); }
        finally { movingFocus = previous; }
    }

    private void focusFirstRow() {
        for (int i = 0; i < rowsContainer.getChildCount(); i++) {
            View child = rowsContainer.getChildAt(i);
            if (child.isFocusable() && child.getVisibility() == View.VISIBLE) {
                focusInSelectedTab(child);
                return;
            }
        }
    }

    private void refreshRows() {
        for (Runnable r : rowRefreshers) {
            r.run();
        }
        applyRules();
        showDetails();
    }

    /** Puts the focus on a row by its place, in the middle of the screen if there is room. */
    private void focusRow(int index) {
        final View row = rowsContainer.getChildAt(index);
        if (row == null || row.getVisibility() != View.VISIBLE || isFinishing()) {
            return;
        }
        focusInSelectedTab(row);
        rowsContainer.post(() -> rowsScroll.smoothScrollTo(0,
                Math.max(0, row.getTop() - (rowsScroll.getHeight() - row.getHeight()) / 3)));
    }

    // ---- Finding a setting ---------------------------------------------------------------------

    /** X: type what you are looking for. */
    private void askSearch() {
        PocketSounds.play(this, PocketSounds.OPEN);
        com.limelight.pocket.ui.TextPrompt.show(this, getString(R.string.pocket_find_setting),
                getString(R.string.pocket_find_help), lastSearch, "", text -> {
                    lastSearch = text.trim();
                    if (!lastSearch.isEmpty()) {
                        rowsContainer.postDelayed(this::showFound, 160);
                    }
                });
    }

    private void showFound() {
        if (isFinishing()) {
            return;
        }
        List<SettingsSearch.Entry> found = SettingsSearch.find(lastSearch, everySetting());
        List<StreamMenuView.Item> items = new ArrayList<>();
        for (int i = 0; i < found.size() && i < 24; i++) {
            final SettingsSearch.Entry e = found.get(i);
            items.add(StreamMenuView.Item.action(e.title, () -> goTo(e)).withIcon(e.icon)
                    .withValue(e.fold != null ? e.fold : getString(TAB_NAMES[e.tab])));
        }
        if (items.isEmpty()) {
            items.add(StreamMenuView.Item.note(getString(R.string.pocket_find_none)));
        }
        items.add(StreamMenuView.Item.action(getString(R.string.pocket_find_again), () -> {
            hideConsolePanel();
            askSearch();
        }).withIcon("SEARCH"));
        PocketSounds.play(this, found.isEmpty() ? PocketSounds.ERROR : PocketSounds.OPEN);
        showConsolePanel(getString(R.string.pocket_find_results, lastSearch),
                getResources().getQuantityString(R.plurals.pocket_find_count, found.size(), found.size()), null, items);
    }

    /** Every setting there is: each category is built once out of sight and read. */
    private List<SettingsSearch.Entry> everySetting() {
        List<SettingsSearch.Entry> out = new ArrayList<>();
        LinearLayout shownRows = rowsContainer;
        List<Runnable> shownRefreshers = rowRefreshers;
        List<Runnable> shownRules = rules;
        java.util.Map<View, Integer> shownHidden = hiddenBy;
        java.util.Map<View, Row> shownMap = rows;
        try {
            for (int tab = 0; tab < TAB_NAMES.length; tab++) {
                rowsContainer = new LinearLayout(this);
                rowRefreshers = new ArrayList<>();
                rules = new ArrayList<>();
                hiddenBy = new java.util.HashMap<>();
                rows = new java.util.LinkedHashMap<>();
                build(tab);
                for (Row r : rows.values()) {
                    Integer hidden = hiddenBy.get(r.view);
                    if (hidden != null && (hidden & HIDDEN_BY_RULE) != 0) {
                        continue; // it doesn't apply now (Lossless Scaling's options without it...)
                    }
                    out.add(new SettingsSearch.Entry(tab, rowsContainer.indexOfChild(r.view), r.title, r.help,
                            r.section, r.fold, r.icon));
                }
            }
        } finally {
            rowsContainer = shownRows;
            rowRefreshers = shownRefreshers;
            rules = shownRules;
            hiddenBy = shownHidden;
            rows = shownMap;
        }
        return out;
    }

    /** Opens a setting that was found: its category, its fold, and the row itself. */
    private void goTo(SettingsSearch.Entry e) {
        if (e.fold != null) {
            openFolds.put(e.fold, true);
        }
        selectTab(e.tab, false);
        // The panel gives the focus back when it closes: to that row
        panelReturnFocus = rowsContainer.getChildAt(e.row);
        hideConsolePanel();
        rowsContainer.post(() -> focusRow(e.row));
    }

    private SharedPreferences prefs() {
        return PocketPrefs.prefs(this);
    }

    // ---- The picture ----------------------------------------------------------------------

    /** What the stream looks like, and what it costs. */
    private void buildPictureTab() {
        addHeader(R.string.pocket_header_quality, "STAR");
        final String[] presetKeys = {PocketSetup.PRESET_BATTERY, PocketSetup.PRESET_BALANCED, PocketSetup.PRESET_QUALITY};
        final String[] presetLabels = {getString(R.string.pocket_preset_battery), getString(R.string.pocket_preset_balanced),
                getString(R.string.pocket_preset_quality)};
        addChoice(getString(R.string.pocket_set_preset), getString(R.string.pocket_set_preset_sub), presetLabels,
                () -> indexOf(presetKeys, prefs().getString(PocketPrefs.KEY_PRESET, PocketSetup.PRESET_CUSTOM)),
                index -> {
                    SharedPreferences.Editor e = prefs().edit();
                    PocketSetup.applyPresetValues(e, presetKeys[index]);
                    e.apply();
                    refreshRows();
                },
                getString(R.string.pocket_preset_custom));
        final String[] resValues = {"1280x720", "1920x1080", "2560x1440", "3840x2160"};
        final String[] resLabels = {"720p", "1080p", "1440p", "4K"};
        addChoice(getString(R.string.pocket_set_resolution), getString(R.string.pocket_set_resolution_sub), resLabels,
                () -> indexOf(resValues, prefs().getString("list_resolution", "1920x1080")),
                index -> {
                    prefs().edit().putString("list_resolution", resValues[index])
                            .putString(PocketPrefs.KEY_PRESET, PocketSetup.PRESET_CUSTOM).apply();
                    refreshRows();
                },
                getString(R.string.pocket_value_custom));
        final String[] fpsValues = {"30", "60", "90", "120"};
        final String[] fpsLabels = {"30 FPS", "60 FPS", "90 FPS", "120 FPS"};
        addChoice(getString(R.string.pocket_set_fps), null, fpsLabels,
                () -> indexOf(fpsValues, prefs().getString("list_fps", "60")),
                index -> {
                    prefs().edit().putString("list_fps", fpsValues[index])
                            .putString(PocketPrefs.KEY_PRESET, PocketSetup.PRESET_CUSTOM).apply();
                    refreshRows();
                },
                getString(R.string.pocket_value_custom));
        final String[] bitrateLabels = new String[BITRATES_MBPS.length];
        for (int i = 0; i < BITRATES_MBPS.length; i++) {
            bitrateLabels[i] = BITRATES_MBPS[i] + " Mbps";
        }
        addChoice(getString(R.string.pocket_set_bitrate_wifi), getString(R.string.pocket_set_bitrate_wifi_sub), bitrateLabels,
                () -> nearestBitrate(prefs().getInt("seekbar_bitrate_kbps", 30000)),
                index -> {
                    prefs().edit().putInt("seekbar_bitrate_kbps", BITRATES_MBPS[index] * 1000)
                            .putString(PocketPrefs.KEY_PRESET, PocketSetup.PRESET_CUSTOM).apply();
                    refreshRows();
                }, null);
        addChoice(getString(R.string.pocket_set_bitrate_usb), getString(R.string.pocket_set_bitrate_usb_sub), bitrateLabels,
                () -> nearestBitrate(PocketPrefs.usbBitrateKbps(this)),
                index -> {
                    prefs().edit().putInt(PocketPrefs.KEY_USB_BITRATE, BITRATES_MBPS[index] * 1000)
                            .putString(PocketPrefs.KEY_PRESET, PocketSetup.PRESET_CUSTOM).apply();
                    refreshRows();
                }, null);
        final String[] codecValues = {"forceh265", "forceav1", "neverh265", "auto"};
        final String[] codecLabels = {"HEVC (H.265)", "AV1", "H.264", getString(R.string.pocket_value_auto)};
        addChoice(getString(R.string.pocket_set_codec), getString(R.string.pocket_set_codec_sub), codecLabels,
                () -> indexOf(codecValues, prefs().getString("video_format", "auto")),
                index -> prefs().edit().putString("video_format", codecValues[index]).apply(), null);
        addToggle(getString(R.string.pocket_set_hdr), null,
                () -> prefs().getBoolean("checkbox_enable_hdr", false),
                value -> prefs().edit().putBoolean("checkbox_enable_hdr", value).apply());
        final String[] pictureLabels = new String[com.limelight.pocket.video.Picture.PRESET_NAMES.length];
        for (int i = 0; i < pictureLabels.length; i++) {
            pictureLabels[i] = getString(com.limelight.pocket.video.Picture.PRESET_NAMES[i]);
        }
        addChoice(getString(R.string.pocket_set_picture), getString(R.string.pocket_set_picture_sub), pictureLabels,
                () -> com.limelight.pocket.video.Picture.load(this, null, 0).presetIndex(),
                index -> com.limelight.pocket.video.Picture.preset(index).save(this, null, 0, false),
                getString(R.string.pocket_value_custom));

        addHeader(R.string.pocket_s2_smooth, "SPARKLE");
        // Stream mode: Competitive (least delay), Balanced, Cinematic (smoothest picture)
        final String[] modeLabels = {getString(R.string.pocket_mode_competitive), getString(R.string.pocket_mode_balanced),
                getString(R.string.pocket_mode_cinematic)};
        addChoice(getString(R.string.pocket_set_stream_mode), getString(R.string.pocket_set_stream_mode_sub), modeLabels,
                () -> {
                    String pacing = prefs().getString("frame_pacing", "balanced");
                    boolean ultra = prefs().getBoolean("checkbox_ultra_low_latency", false);
                    if (ultra && "latency".equals(pacing)) {
                        return 0;
                    }
                    if (!ultra && "balanced".equals(pacing)) {
                        return 1;
                    }
                    if (!ultra && "smoothness".equals(pacing)) {
                        return 2;
                    }
                    return -1;
                },
                index -> prefs().edit()
                        .putBoolean("checkbox_ultra_low_latency", index == 0)
                        .putBoolean("pref_low_latency_frame_balance", index == 0)
                        .putString("frame_pacing", index == 0 ? "latency" : index == 1 ? "balanced" : "smoothness")
                        .apply(),
                getString(R.string.pocket_value_custom));
        final String[] fgValues = {PocketPrefs.FRAME_GEN_OFF, PocketPrefs.FRAME_GEN_2X, PocketPrefs.FRAME_GEN_LSFG};
        final String[] fgLabels = {getString(R.string.pocket_off), getString(R.string.pocket_framegen_2x),
                getString(R.string.pocket_framegen_lsfg)};
        addChoice(getString(R.string.pocket_set_framegen), getString(R.string.pocket_set_framegen_sub), fgLabels,
                () -> indexOf(fgValues, PocketPrefs.frameGen(this)),
                index -> {
                    prefs().edit().putString(PocketPrefs.KEY_FRAME_GEN, fgValues[index]).apply();
                    refreshRows();
                }, null);
        // Lossless Scaling's own options only while it is the frame generation
        int lsfgRows = mark();
        // Lossless Scaling, built in: the user's own Lossless.dll, loaded once
        addAction(getString(R.string.pocket_lsfgb_title), getString(R.string.pocket_lsfgb_sub),
                () -> com.limelight.pocket.video.LsfgSetup.status(this),
                () -> {
                    if (!com.limelight.pocket.video.LsfgSetup.supported()) {
                        Toast.makeText(this, R.string.pocket_lsfgb_unsupported, Toast.LENGTH_LONG).show();
                        return;
                    }
                    try {
                        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST_LSFG_DLL);
                    } catch (RuntimeException e) {
                        Toast.makeText(this, R.string.pocket_apps_cant_open, Toast.LENGTH_SHORT).show();
                    }
                });
        {
            final int[] mults = com.limelight.pocket.video.LsfgSetup.MULTIPLIERS;
            String[] labels = new String[mults.length];
            for (int i = 0; i < mults.length; i++) {
                labels[i] = getString(R.string.pocket_lsfgb_times, mults[i]);
            }
            addChoice(getString(R.string.pocket_lsfgb_multiplier), getString(R.string.pocket_lsfgb_multiplier_sub), labels,
                    () -> indexOfInt(mults, com.limelight.pocket.video.LsfgSetup.multiplier(this)),
                    index -> prefs().edit().putInt(com.limelight.pocket.video.LsfgSetup.KEY_MULTIPLIER, mults[index]).apply(),
                    null);
            final float[] flows = com.limelight.pocket.video.LsfgSetup.FLOWS;
            String[] flowLabels = new String[flows.length];
            for (int i = 0; i < flows.length; i++) {
                flowLabels[i] = Math.round(flows[i] * 100) + "%";
            }
            addChoice(getString(R.string.pocket_lsfgb_flow), getString(R.string.pocket_lsfgb_flow_sub), flowLabels,
                    () -> {
                        float now = com.limelight.pocket.video.LsfgSetup.flowScale(this);
                        for (int i = 0; i < flows.length; i++) {
                            if (Math.abs(flows[i] - now) < 0.01f) {
                                return i;
                            }
                        }
                        return flows.length - 1;
                    },
                    index -> prefs().edit().putFloat(com.limelight.pocket.video.LsfgSetup.KEY_FLOW, flows[index]).apply(),
                    null);
            addToggle(getString(R.string.pocket_lsfgb_performance), getString(R.string.pocket_lsfgb_performance_sub),
                    () -> com.limelight.pocket.video.LsfgSetup.performance(this),
                    value -> prefs().edit().putBoolean(com.limelight.pocket.video.LsfgSetup.KEY_PERFORMANCE, value).apply());
        }
        if (LsfgApp.isInstalled(this)) {
            addAction(getString(R.string.pocket_set_lsfg_open), getString(R.string.pocket_set_lsfg_open_sub),
                    () -> getString(R.string.pocket_lsfg_installed),
                    () -> LsfgApp.open(this));
        }
        showWhen(lsfgRows, () -> PocketPrefs.frameGenLsfg(this));
        addToggle(getString(R.string.pocket_set_adaptive), getString(R.string.pocket_set_adaptive_sub),
                () -> PocketPrefs.adaptiveStream(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_ADAPTIVE, value).apply());

        // Everything else, folded away until it is wanted
        addHeader(R.string.pocket_header_advanced, "SLIDERS");
        beginFold(getString(R.string.pocket_section_all_stream), "SLIDERS");
        final String[] pacingValues = {"latency", "balanced", "smoothness"};
        final String[] pacingLabels = {getString(R.string.pocket_pacing_latency), getString(R.string.pocket_pacing_balanced),
                getString(R.string.pocket_pacing_smooth)};
        addChoice(getString(R.string.pocket_set_pacing), null, pacingLabels,
                () -> indexOf(pacingValues, prefs().getString("frame_pacing", "balanced")),
                index -> prefs().edit().putString("frame_pacing", pacingValues[index]).apply(),
                getString(R.string.pocket_value_custom));
        // Horizon connection profiles are opt-in and never alter codec, controls or FrameGen.
        final com.limelight.pocket.streaming.HorizonStreamProfiles.Profile[] horizonProfiles =
                com.limelight.pocket.streaming.HorizonStreamProfiles.Profile.values();
        final String[] horizonLabels = new String[horizonProfiles.length];
        for (int i = 0; i < horizonProfiles.length; i++) {
            horizonLabels[i] = horizonProfiles[i].description();
        }
        addChoice(getString(R.string.horizon_stream_profiles), getString(R.string.horizon_stream_profiles_sub),
                horizonLabels,
                () -> com.limelight.pocket.streaming.HorizonStreamProfiles.current(prefs()),
                index -> {
                    if (index >= 0 && index < horizonProfiles.length) {
                        horizonProfiles[index].apply(prefs());
                        refreshRows();
                    }
                }, getString(R.string.pocket_value_custom));
        addToggle(getString(R.string.pocket_set_vdisplay), getString(R.string.pocket_set_vdisplay_sub),
                () -> prefs().getBoolean("checkbox_use_virtual_display", false),
                value -> prefs().edit().putBoolean("checkbox_use_virtual_display", value).apply());
        addToggle(getString(R.string.pocket_set_signin_helper), getString(R.string.pocket_set_signin_helper_sub),
                () -> prefs().getBoolean(PocketPrefs.KEY_SIGNIN_HELPER, false),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_SIGNIN_HELPER, value).apply());
        addAdvanced("category_video_settings", "category_advanced_settings", "checkbox_enable_sops");
        endFold();
        icon("GEAR");
        addAction(getString(R.string.pocket_set_advanced), getString(R.string.pocket_set_advanced_sub), null,
                () -> startActivity(new Intent(this, StreamSettings.class)));
    }

    private static int nearestBitrate(int kbps) {
        int best = 0;
        int bestDiff = Integer.MAX_VALUE;
        for (int i = 0; i < BITRATES_MBPS.length; i++) {
            int diff = Math.abs(BITRATES_MBPS[i] * 1000 - kbps);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = i;
            }
        }
        return best;
    }

    // ---- In the game ----------------------------------------------------------------------

    /** What shows over the game, and how the handheld looks after itself meanwhile. */
    private void buildPlayingTab() {
        addHeader(R.string.pocket_s2_playing, "PLAY");
        final String[] perfLabels = {getString(R.string.pocket_off), getString(R.string.pocket_perf_lite),
                getString(R.string.pocket_perf_full)};
        addChoice(getString(R.string.pocket_set_perf), null, perfLabels,
                () -> {
                    if (!prefs().getBoolean("checkbox_enable_perf_overlay", false)) {
                        return 0;
                    }
                    return prefs().getBoolean("checkbox_enable_perf_overlay_lite", false) ? 1 : 2;
                },
                index -> prefs().edit()
                        .putBoolean("checkbox_enable_perf_overlay", index != 0)
                        .putBoolean("checkbox_enable_perf_overlay_lite", index == 1)
                        .apply(), null);
        int hudRow = mark();
        addToggle(getString(R.string.pocket_set_modern_hud), getString(R.string.pocket_set_modern_hud_sub),
                () -> PocketPrefs.modernHud(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_MODERN_HUD, value).apply());
        showWhen(hudRow, () -> prefs().getBoolean("checkbox_enable_perf_overlay", false));
        addToggle(getString(R.string.pocket_set_resume), getString(R.string.pocket_set_resume_sub),
                () -> PocketPrefs.seamlessResume(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_SEAMLESS_RESUME, value).apply());

        addHeader(R.string.pocket_header_notifs, "BELL");
        addToggle(getString(R.string.pocket_notif_show), getString(R.string.pocket_notif_show_sub),
                () -> StreamNotifications.enabled(this), value -> {
                    StreamNotifications.setEnabled(this, value);
                    if (value && !StreamNotifications.hasAccess(this)) {
                        // Android asks the user itself: the system page for notification access
                        try {
                            startActivity(StreamNotifications.accessSettings(this));
                        } catch (RuntimeException e) {
                            startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
                        }
                    }
                });
        int notifRows = mark();
        addAction(getString(R.string.pocket_notif_access), getString(R.string.pocket_notif_access_sub),
                () -> getString(StreamNotifications.hasAccess(this) ? R.string.pocket_notif_access_on
                        : R.string.pocket_notif_access_off),
                () -> {
                    try {
                        startActivity(StreamNotifications.accessSettings(this));
                    } catch (RuntimeException e) {
                        startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
                    }
                });
        addToggle(getString(R.string.pocket_notif_text), getString(R.string.pocket_notif_text_sub),
                () -> StreamNotifications.showText(this), value -> StreamNotifications.setShowText(this, value));
        showWhen(notifRows, () -> StreamNotifications.enabled(this));
        addToggle(getString(R.string.pocket_set_battery_alerts), getString(R.string.pocket_set_battery_alerts_sub),
                () -> PocketPrefs.batteryAlerts(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_BATTERY_ALERTS, value).apply());
        final int[] breakValues = {0, 30, 60, 90, 120};
        final String[] breakLabels = new String[breakValues.length];
        breakLabels[0] = getString(R.string.pocket_break_off);
        for (int i = 1; i < breakValues.length; i++) {
            breakLabels[i] = SessionSummary.duration(this, breakValues[i] * 60L);
        }
        addChoice(getString(R.string.pocket_set_break), getString(R.string.pocket_set_break_sub), breakLabels,
                () -> {
                    int current = PocketPrefs.breakReminderMinutes(this);
                    for (int i = 0; i < breakValues.length; i++) {
                        if (breakValues[i] == current) {
                            return i;
                        }
                    }
                    return 0;
                },
                index -> prefs().edit().putInt(PocketPrefs.KEY_BREAK_REMINDER, breakValues[index]).apply(), null);

        addHeader(R.string.pocket_s2_power, "BATTERY");
        addToggle(getString(R.string.pocket_set_auto_battery), getString(R.string.pocket_set_auto_battery_sub),
                () -> PocketPrefs.autoBatterySaver(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_AUTO_BATTERY, value).apply());
        addToggle(getString(R.string.horizon_power_stream_limit), getString(R.string.horizon_power_stream_limit_sub),
                () -> PocketPrefs.powerLimitsStream(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_POWER_STREAM_LIMIT, value).apply());
        int[] sceneLimits = com.limelight.pocket.device.HorizonDisplayScene.LIMITS;
        String[] sceneSteps = new String[sceneLimits.length];
        sceneSteps[0] = getString(R.string.pocket_off);
        for (int i = 1; i < sceneLimits.length; i++) sceneSteps[i] = sceneLimits[i] + "%";
        addChoice(getString(R.string.horizon_scene_display_cap), getString(R.string.horizon_scene_display_cap_sub),
                sceneSteps, () -> com.limelight.pocket.device.HorizonDisplayScene.limitIndex(PocketPrefs.streamBrightnessCap(this)),
                index -> prefs().edit().putInt(PocketPrefs.KEY_SCENE_DISPLAY_CAP, sceneLimits[index]).apply(), null);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && pm.isSustainedPerformanceModeSupported()) {
                addToggle(getString(R.string.pocket_set_sustained), getString(R.string.pocket_set_sustained_sub),
                        () -> PocketPrefs.sustainedPerformance(this),
                        value -> prefs().edit().putBoolean(PocketPrefs.KEY_SUSTAINED, value).apply());
            }
        }

        addHeader(R.string.pocket_header_advanced, "SLIDERS");
        beginFold(getString(R.string.pocket_section_all_playing), "SLIDERS");
        addAdvanced("category_perf_monitor_settings", "category_ui_settings", "checkbox_smart_clipboard_sync");
        endFold();
    }

    // ---- Sound ------------------------------------------------------------------------------

    /** The game's sound, and Pocket Nexus's own. */
    private void buildSoundTab() {
        addHeader(R.string.pocket_cat_game_sound, "VOLUME_UP");
        String[] dspKeys = {"off", "bass_restraint", "dialogue", "soft_treble",
                com.limelight.binding.audio.HorizonStreamEqSettings.CUSTOM};
        String[] dspLabels = {getString(R.string.pocket_off),getString(R.string.horizon_dsp_bass),
                getString(R.string.horizon_dsp_dialogue), getString(R.string.horizon_dsp_treble), getString(R.string.horizon_eq_custom)};
        addChoice(getString(R.string.horizon_dsp_title),getString(R.string.horizon_dsp_sub),dspLabels,
                () -> indexOf(dspKeys,prefs().getString(com.limelight.binding.audio.HorizonStreamDsp.KEY_PROFILE,"off")),
                index -> prefs().edit().putString(com.limelight.binding.audio.HorizonStreamDsp.KEY_PROFILE,dspKeys[index]).apply(),
                getString(R.string.pocket_off));
        int eqRow = mark();
        addAction(getString(R.string.horizon_eq_title), getString(R.string.horizon_eq_sub), null,
                () -> com.limelight.pocket.device.HorizonStreamEqPanel.show(this));
        showWhen(eqRow, () -> com.limelight.binding.audio.HorizonStreamEqSettings.CUSTOM.equals(
                prefs().getString(com.limelight.binding.audio.HorizonStreamDsp.KEY_PROFILE, "off")));
        addAction(getString(R.string.horizon_audio_title), getString(R.string.horizon_audio_sub), null,
                () -> com.limelight.pocket.device.HorizonAudio.show(this));
        addToggle(getString(R.string.horizon_audio_fx_title), getString(R.string.horizon_audio_fx_sub),
                () -> prefs().getBoolean("checkbox_enable_audiofx", false),
                value -> prefs().edit().putBoolean("checkbox_enable_audiofx",value).apply());
        addOne("list_audio_config");
        addOne("checkbox_host_audio");
        addToggle(getString(R.string.pocket_set_mic), getString(R.string.pocket_set_mic_sub),
                () -> PocketPrefs.micPassthrough(this),
                value -> {
                    prefs().edit().putBoolean(PocketPrefs.KEY_MIC, value).apply();
                    if (value && !PocketMic.hasPermission(this)) {
                        androidx.core.app.ActivityCompat.requestPermissions(this,
                                new String[]{android.Manifest.permission.RECORD_AUDIO}, 4712);
                    }
                });

        addHeader(R.string.pocket_header_sounds, "VOLUME_UP");
        addToggle(getString(R.string.pocket_set_sounds), getString(R.string.pocket_set_sounds_sub),
                () -> PocketPrefs.uiSounds(this),
                value -> {
                    prefs().edit().putBoolean(PocketPrefs.KEY_UI_SOUNDS, value).apply();
                    if (value) {
                        PocketSounds.preload(this);
                    }
                });
        int soundRows = mark();
        final String[] styleLabels = {getString(R.string.pocket_sound_glass), getString(R.string.pocket_sound_soft),
                getString(R.string.pocket_sound_crisp), getString(R.string.pocket_sound_retro),
                getString(R.string.pocket_sound_pop), getString(R.string.pocket_sound_aurora),
                getString(R.string.pocket_sound_crystal), getString(R.string.pocket_sound_tactile)};
        addChoice(getString(R.string.pocket_set_sound_style), getString(R.string.pocket_set_sound_style_sub), styleLabels,
                () -> PocketPrefs.soundStyleIndex(this),
                index -> {
                    prefs().edit().putString(PocketPrefs.KEY_SOUND_STYLE, PocketPrefs.SOUND_STYLES[index]).apply();
                    PocketSounds.reload(this);
                    // Let the new set load, then play a sample of it
                    rowsContainer.postDelayed(() -> PocketSounds.preview(this, PocketSounds.CATEGORY_MENU), 260);
                }, null);
        addSlider(getString(R.string.pocket_set_vol_master), getString(R.string.pocket_set_vol_master_sub),
                PocketPrefs.KEY_VOL_MASTER, PocketSounds.CATEGORY_MENU);
        beginFold(getString(R.string.pocket_s2_levels), "SLIDERS");
        addSlider(getString(R.string.pocket_set_vol_nav), getString(R.string.pocket_set_vol_nav_sub),
                PocketPrefs.KEY_VOL_NAV, PocketSounds.CATEGORY_NAV);
        addSlider(getString(R.string.pocket_set_vol_menu), getString(R.string.pocket_set_vol_menu_sub),
                PocketPrefs.KEY_VOL_MENU, PocketSounds.CATEGORY_MENU);
        addSlider(getString(R.string.pocket_set_vol_boot), getString(R.string.pocket_set_vol_boot_sub),
                PocketPrefs.KEY_VOL_BOOT, PocketSounds.CATEGORY_BOOT);
        endFold();
        showWhen(soundRows, () -> PocketPrefs.uiSounds(this));

        addHeader(R.string.pocket_s2_music, "MUSIC");
        final String[] musicLabels = {getString(R.string.pocket_off), getString(R.string.pocket_music_ambient),
                getString(R.string.pocket_music_file)};
        addChoice(getString(R.string.pocket_set_music), getString(R.string.pocket_set_music_sub), musicLabels,
                () -> java.util.Arrays.asList(PocketMusic.MODES).indexOf(PocketMusic.mode(this)),
                index -> {
                    PocketMusic.setMode(this, PocketMusic.MODES[index]);
                    if (PocketMusic.MODE_FILE.equals(PocketMusic.MODES[index])
                            && !prefs().contains(PocketMusic.KEY_URI)) {
                        pickMusic();
                    }
                }, null);
        int musicVolume = mark();
        final String[] volumeLabels = new String[11];
        for (int i = 0; i <= 10; i++) {
            volumeLabels[i] = (i * 10) + "%";
        }
        addChoice(getString(R.string.pocket_set_music_volume), getString(R.string.pocket_set_music_volume_sub), volumeLabels,
                () -> Math.round(PocketMusic.volume(this) / 10f),
                index -> PocketMusic.setVolume(this, index * 10), null);
        showWhen(musicVolume, () -> !PocketMusic.MODE_OFF.equals(PocketMusic.mode(this)));
        int musicFile = mark();
        press(R.string.pocket_det_choose);
        addAction(getString(R.string.pocket_set_music_pick), getString(R.string.pocket_set_music_pick_sub), null,
                this::pickMusic);
        showWhen(musicFile, () -> PocketMusic.MODE_FILE.equals(PocketMusic.mode(this)));
    }

    // ---- What the buttons' rows share ---------------------------------------------------

    /** What M1 / M2 do on the home screen and in the library. */
    private void addLauncherRow(final int button) {
        addAction(getString(R.string.pocket_set_launcher), getString(R.string.pocket_set_launcher_sub),
                () -> getString(ButtonActions.launcherLabel(ButtonActions.getLauncher(this, button))),
                () -> {
                    String current = ButtonActions.getLauncher(this, button);
                    List<com.limelight.pocket.ui.StreamMenuView.Item> items = new ArrayList<>();
                    for (final String a : ButtonActions.LAUNCHER_ACTIONS) {
                        items.add(com.limelight.pocket.ui.StreamMenuView.Item.action(
                                (a.equals(current) ? "\u2713  " : "") + getString(ButtonActions.launcherLabel(a)), () -> {
                                    ButtonActions.setLauncher(this, button, a);
                                    hideConsolePanel();
                                    PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                                    refreshRows();
                                }));
                    }
                    PocketSounds.play(this, PocketSounds.OPEN);
                    showConsolePanel(getString(ButtonActions.buttonLabel(button)) + " \u00b7 "
                            + getString(R.string.pocket_set_launcher), getString(R.string.pocket_pick_action_sub), null, items);
                });
    }

    /** Record a macro (or record it again / delete it). */
    private void macroOptions(final int slot) {
        if (ButtonActions.getMacro(this, slot) == null) {
            recordMacro(slot);
            return;
        }
        com.limelight.pocket.ConsoleActivity.showImmersive(new AlertDialog.Builder(this)
                .setTitle(getString(R.string.pocket_macro_n, slot + 1))
                .setItems(new String[]{getString(R.string.pocket_macro_record_again), getString(R.string.pocket_macro_delete)},
                        (d, which) -> {
                            if (which == 0) {
                                recordMacro(slot);
                            }
                            else {
                                ButtonActions.setMacro(this, slot, null);
                                refreshRows();
                            }
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .create());
    }

    private static final int REQUEST_MUSIC = 7501;
    private static final int REQUEST_BACKUP = 7502;
    private static final int REQUEST_RESTORE = 7503;
    private static final int REQUEST_LSFG_DLL = 7504;
    private static final int REQUEST_OBTAINIUM = 7505;

    private static int indexOfInt(int[] values, int v) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == v) {
                return i;
            }
        }
        return 0;
    }

    private void backup() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, SettingsBackup.fileName()), REQUEST_BACKUP);
        } catch (RuntimeException e) {
            PocketSounds.play(this, PocketSounds.ERROR);
        }
    }

    private void restore() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*"), REQUEST_RESTORE);
        } catch (RuntimeException e) {
            PocketSounds.play(this, PocketSounds.ERROR);
        }
    }

    private void pickMusic() {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*");
            startActivityForResult(pick, REQUEST_MUSIC);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.pocket_set_music_cant_pick, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CocoonLink.REQUEST_PICK_FOLDER) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                boolean kept = CocoonLink.onFolderPicked(this, data.getData(), games -> {
                    if (isFinishing()) return;
                    PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                    Toast.makeText(this, getResources().getQuantityString(R.plurals.pocket_cocoon_synced,
                            games, games), Toast.LENGTH_LONG).show();
                    buildSelectedTab(currentTab, false);
                });
                if (!kept) {
                    Toast.makeText(this, R.string.pocket_cocoon_failed, Toast.LENGTH_LONG).show();
                }
            }
            return;
        }
        if (requestCode == REQUEST_LSFG_DLL && resultCode == RESULT_OK && data != null && data.getData() != null) {
            // The user's Lossless.dll: copied in, its shaders made for this GPU (a few seconds)
            Toast.makeText(this, R.string.pocket_lsfgb_working, Toast.LENGTH_LONG).show();
            com.limelight.pocket.video.LsfgSetup.importDll(this, data.getData(), (ok, message) -> {
                if (isFinishing()) {
                    return;
                }
                PocketSounds.play(this, ok ? PocketSounds.TOGGLE_ON : PocketSounds.ERROR);
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                if (ok && !PocketPrefs.frameGenLsfg(this)) {
                    // Loaded to be used: Lossless Scaling becomes the frame generation
                    prefs().edit().putString(PocketPrefs.KEY_FRAME_GEN, PocketPrefs.FRAME_GEN_LSFG).apply();
                }
                refreshRows();
            });
            return;
        }
        if ((requestCode == REQUEST_BACKUP || requestCode == REQUEST_RESTORE) && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            final android.net.Uri uri = data.getData();
            final boolean saving = requestCode == REQUEST_BACKUP;
            new Thread(() -> {
                final int n = saving ? SettingsBackup.write(getApplicationContext(), uri)
                        : SettingsBackup.read(getApplicationContext(), uri);
                runOnUiThread(() -> {
                    if (n < 0) {
                        PocketSounds.play(this, PocketSounds.ERROR);
                        Toast.makeText(this, saving ? R.string.pocket_backup_failed : R.string.pocket_restore_failed,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                    Toast.makeText(this, getString(saving ? R.string.pocket_backup_done : R.string.pocket_restore_done, n),
                            Toast.LENGTH_LONG).show();
                    if (!saving) {
                        // Everything starts again with the settings that came back
                        getWindow().getDecorView().postDelayed(() -> {
                            Intent home = new Intent(this, com.limelight.PcView.class)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(home);
                            android.os.Process.killProcess(android.os.Process.myPid());
                        }, 1200);
                    }
                });
            }, "pocket-backup").start();
            return;
        }
        if (requestCode == REQUEST_MUSIC && resultCode == RESULT_OK && data != null && data.getData() != null) {
            android.net.Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (RuntimeException ignored) {
            }
            prefs().edit().putString(PocketMusic.KEY_MODE, PocketMusic.MODE_FILE).apply();
            PocketMusic.setTrack(this, uri);
            refreshRows();
        }
    }

    private void recordMacro(int slot) {
        Intent record = new Intent(this, MacroRecordActivity.class);
        record.putExtra(MacroRecordActivity.EXTRA_SLOT, slot);
        startActivity(record);
    }

    private void addButtonSection(int button, int header) {
        addHeader(header);
        addGestureRows(button);
    }

    private void addGestureRows(final int button) {
        for (int g = 0; g < 3; g++) {
            final int gesture = g;
            String sub = null;
            if (gesture == ButtonActions.GESTURE_TAP && ButtonGestures.isLive(
                    ButtonActions.get(this, button, ButtonActions.GESTURE_TAP),
                    ButtonActions.get(this, button, ButtonActions.GESTURE_DOUBLE),
                    ButtonActions.get(this, button, ButtonActions.GESTURE_HOLD))) {
                sub = getString(R.string.pocket_gesture_live_sub);
            }
            else if (gesture == ButtonActions.GESTURE_HOLD) {
                sub = getString(R.string.pocket_gesture_hold_sub);
            }
            addAction(getString(ButtonActions.gestureLabel(gesture)), sub,
                    () -> getString(ButtonActions.get(this, button, gesture).label),
                    () -> pickAction(getString(ButtonActions.buttonLabel(button)) + " · " + getString(ButtonActions.gestureLabel(gesture)),
                            PocketAction.forButtons(), ButtonActions.get(this, button, gesture),
                            action -> {
                                ButtonActions.set(this, button, gesture, action);
                                if (button == ButtonActions.BUTTON_HOME && ButtonActions.homeIsUsed(this)
                                        && !isAccessibilityServiceEnabled(this)) {
                                    showAccessibilityPrompt();
                                }
                            }));
        }
    }

    /** "6 of 8 slices": how full a ring is. */
    private String radialSummary(boolean global) {
        int used = 0;
        int n = ButtonActions.RADIAL_SLOTS * ButtonActions.RADIAL_PAGES;
        for (int i = 0; i < n; i++) {
            used += ButtonActions.getRadial(this, i) != PocketAction.NONE ? 1 : 0;
        }
        return getString(R.string.pocket_radial_summary, used, n);
    }

    /** The controller keyboard: switching it on, using it, its language and key size. */
    private void addKeyboardRows() {
        addAction(getString(R.string.pocket_kb_turn_on), getString(R.string.pocket_kb_turn_on_sub),
                () -> getString(com.limelight.pocket.keyboard.PocketKeyboardService.enabled(this)
                        ? R.string.pocket_service_on : R.string.pocket_service_off),
                () -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS));
                    } catch (RuntimeException ignored) {
                    }
                });
        addAction(getString(R.string.pocket_kb_use), getString(R.string.pocket_kb_use_sub), null, () -> {
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showInputMethodPicker();
            }
        });
        addChoice(getString(R.string.pocket_kb_language), null,
                new String[]{getString(R.string.pocket_kb_english), getString(R.string.pocket_kb_arabic)},
                () -> "ar".equals(com.limelight.pocket.keyboard.PocketKeyboardService.language(this)) ? 1 : 0,
                index -> prefs().edit().putString(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_LANG,
                        index == 1 ? "ar" : "en").apply(), null);
        addChoice(getString(R.string.pocket_kb_suggest), getString(R.string.pocket_kb_suggest_sub),
                new String[]{getString(R.string.pocket_kb_suggest_off), getString(R.string.pocket_kb_suggest_on),
                        getString(R.string.pocket_kb_suggest_learn)},
                () -> Math.max(0, Math.min(2, prefs().getInt(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_SUGGEST,
                        com.limelight.pocket.keyboard.PocketKeyboardService.SUGGEST_LEARN))),
                index -> prefs().edit().putInt(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_SUGGEST, index).apply(),
                null);
        addAction(getString(R.string.pocket_kb_forget), getString(R.string.pocket_kb_forget_sub), null, () -> {
            com.limelight.pocket.keyboard.PocketKeyboardService.forgetWords(this);
            Toast.makeText(this, R.string.pocket_kb_forget_done, Toast.LENGTH_SHORT).show();
        });
        addToggle(getString(R.string.pocket_kb_clips), getString(R.string.pocket_kb_clips_sub),
                () -> prefs().getBoolean(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_CLIPS, true),
                on -> prefs().edit().putBoolean(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_CLIPS, on).apply());
        addAction(getString(R.string.pocket_kb_place), getString(R.string.pocket_kb_place_sub),
                () -> com.limelight.pocket.keyboard.KeyboardSizeActivity.says(this),
                () -> startActivity(new Intent(this, com.limelight.pocket.keyboard.KeyboardSizeActivity.class)));
    }

    private interface ActionPicked { void picked(PocketAction action); }

    private void pickAction(String title, final java.util.List<PocketAction> actions, PocketAction current,
                            final ActionPicked picked) {
        List<com.limelight.pocket.ui.StreamMenuView.Item> items = new ArrayList<>();
        for (final PocketAction a : actions) {
            items.add(com.limelight.pocket.ui.StreamMenuView.Item.action((a == current ? "\u2713  " : "") + a.listLabel(this), () -> {
                picked.picked(a);
                hideConsolePanel();
                PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                refreshRows();
            }).withIcon(a.name()));
        }
        PocketSounds.play(this, PocketSounds.OPEN);
        showConsolePanel(title, getString(R.string.pocket_pick_action_sub), null, items);
    }

    // ---- Buttons --------------------------------------------------------------------------

    private void buildButtonsTab() {
        // Each button folds open to its key and what press, double press and hold do
        addHeader(R.string.pocket_header_buttons, "GAMEPAD");
        press(R.string.pocket_det_apply);
        addAction(getString(R.string.horizon_console_buttons),getString(R.string.horizon_console_buttons_sub),
                () -> getString(HorizonConsoleButtons.matches(prefs())
                        ? R.string.horizon_console_buttons_active : R.string.horizon_console_buttons_custom),
                () -> ConsoleActivity.showImmersive(new AlertDialog.Builder(this)
                        .setTitle(R.string.horizon_console_buttons)
                        .setMessage(R.string.horizon_console_buttons_confirm)
                        .setNegativeButton(android.R.string.cancel,null)
                        .setPositiveButton(R.string.horizon_console_buttons_apply,(dialog,which) -> {
                            HorizonConsoleButtons.apply(prefs());
                            refreshRows();
                            if (!isAccessibilityServiceEnabled(this)) { showAccessibilityPrompt(); }
                        }).create()));
        addToggle(getString(R.string.pocket_set_flip), getString(R.string.pocket_set_flip_sub),
                () -> prefs().getBoolean("checkbox_flip_face_buttons", false),
                value -> prefs().edit().putBoolean("checkbox_flip_face_buttons", value).apply());
        beginFold(getString(R.string.pocket_header_back), "UNDO");
        addAction(getString(R.string.pocket_set_which_back), getString(R.string.pocket_set_which_sub),
                () -> PocketPrefs.describeButtonKey(this, PocketPrefs.getBackKey(this), R.string.pocket_key_auto_back),
                () -> startCapture(CAPTURE_BACK));
        addGestureRows(ButtonActions.BUTTON_BACK);
        endFold(() -> whatItDoes(ButtonActions.BUTTON_BACK));
        beginFold(getString(R.string.pocket_header_home), "HOME");
        addAction(getString(R.string.pocket_set_which_home), getString(R.string.pocket_set_which_sub),
                () -> PocketPrefs.describeButtonKey(this, PocketPrefs.getHomeKey(this), R.string.pocket_key_auto_home),
                () -> startCapture(CAPTURE_HOME));
        addAction(getString(R.string.pocket_set_home_service), getString(R.string.pocket_set_home_service_sub),
                () -> getString(isAccessibilityServiceEnabled(this) ? R.string.pocket_service_on : R.string.pocket_service_off),
                this::showAccessibilityPrompt);
        addGestureRows(ButtonActions.BUTTON_HOME);
        endFold(() -> whatItDoes(ButtonActions.BUTTON_HOME));
        beginFold(getString(R.string.pocket_s2_m1), "QUICK_MENU");
        addAction(getString(R.string.pocket_set_hotkey), getString(R.string.pocket_set_hotkey_sub),
                () -> {
                    String name = PocketPrefs.describeHotkey(PocketPrefs.getMenuHotkey(this));
                    return name != null ? name : getString(R.string.pocket_not_set);
                },
                () -> startCapture(CAPTURE_MENU));
        addGestureRows(ButtonActions.BUTTON_MENU);
        addLauncherRow(ButtonActions.BUTTON_MENU);
        endFold(() -> whatItDoes(ButtonActions.BUTTON_MENU));
        beginFold(getString(R.string.pocket_header_m2), "STAR");
        addAction(getString(R.string.pocket_set_m2_key), getString(R.string.pocket_set_m2_key_sub),
                () -> {
                    String name = PocketPrefs.describeHotkey(PocketPrefs.getM2Hotkey(this));
                    return name != null ? name : getString(R.string.pocket_not_set);
                },
                () -> startCapture(CAPTURE_M2));
        addGestureRows(ButtonActions.BUTTON_M2);
        addLauncherRow(ButtonActions.BUTTON_M2);
        endFold(() -> whatItDoes(ButtonActions.BUTTON_M2));

        addHeader(R.string.pocket_header_radial, "RADIAL");
        // The ring itself, edited on screen (point at a slice, A picks what it does)
        addAction(getString(R.string.pocket_radial_edit), getString(R.string.pocket_radial_edit_stream_sub),
                () -> radialSummary(false), () -> RadialEditorActivity.open(this, false));
        final String[] holdLabels = {getString(R.string.pocket_radial_hold_quick),
                getString(R.string.pocket_radial_hold_normal), getString(R.string.pocket_radial_hold_relaxed)};
        addChoice(getString(R.string.pocket_radial_hold), getString(R.string.pocket_radial_hold_sub), holdLabels,
                () -> ButtonActions.holdChoice(this), index -> ButtonActions.setHoldChoice(this, index), null);
        final String[] sizeLabels = {getString(R.string.pocket_radial_size_small),
                getString(R.string.pocket_radial_size_normal), getString(R.string.pocket_radial_size_large)};
        addChoice(getString(R.string.pocket_radial_size), getString(R.string.pocket_radial_size_sub), sizeLabels,
                () -> ButtonActions.ringSizeChoice(this), index -> ButtonActions.setRingSizeChoice(this, index), null);
        final String[] spinLabels = {getString(R.string.pocket_radial_spin_wheel), getString(R.string.pocket_radial_spin_quick)};
        addChoice(getString(R.string.pocket_radial_spin), getString(R.string.pocket_radial_spin_sub), spinLabels,
                () -> ButtonActions.radialSpinChoice(this), index -> ButtonActions.setRadialSpinChoice(this, index), null);
        addToggle(getString(R.string.pocket_radial_last_page), getString(R.string.pocket_radial_last_page_sub),
                () -> ButtonActions.radialOpensOnLastPage(this),
                value -> ButtonActions.setRadialOpensOnLastPage(this, value));

        addHeader(R.string.pocket_header_gyro, "GYRO");
        final String[] gyroModes = {getString(R.string.pocket_gyro_off), getString(R.string.pocket_gyro_mouse),
                getString(R.string.pocket_gyro_stick), getString(R.string.pocket_gyro_motion)};
        addChoice(getString(R.string.pocket_gyro_mode), getString(GyroAim.hasGyro(this)
                        ? R.string.pocket_gyro_mode_sub : R.string.pocket_gyro_none), gyroModes,
                () -> GyroAim.mode(this), index -> GyroAim.setMode(this, index), null);
        // When, how fast and which way only matter while the gyro aims
        int aimRows = mark();
        final String[] gyroWhen = {getString(R.string.pocket_gyro_always), getString(R.string.pocket_gyro_hold_l2)};
        addChoice(getString(R.string.pocket_gyro_when), getString(R.string.pocket_gyro_when_sub), gyroWhen,
                () -> GyroAim.when(this), index -> GyroAim.setWhen(this, index), null);
        final String[] gyroSpeed = {getString(R.string.pocket_gyro_speed_low), getString(R.string.pocket_gyro_speed_normal),
                getString(R.string.pocket_gyro_speed_high), getString(R.string.pocket_gyro_speed_max)};
        addChoice(getString(R.string.pocket_gyro_speed), getString(R.string.pocket_gyro_speed_sub), gyroSpeed,
                () -> GyroAim.speedChoice(this), index -> GyroAim.setSpeedChoice(this, index), null);
        addToggle(getString(R.string.pocket_gyro_invert), getString(R.string.pocket_gyro_invert_sub),
                () -> GyroAim.invertY(this), value -> GyroAim.setInvertY(this, value));
        showWhen(aimRows, () -> GyroAim.mode(this) == GyroAim.MOUSE || GyroAim.mode(this) == GyroAim.STICK);

        addHeader(R.string.pocket_header_feel, "VIBRATE");
        addToggle(getString(R.string.pocket_set_rumble), getString(R.string.pocket_set_rumble_sub),
                () -> prefs().getBoolean("checkbox_enable_rumble", true),
                value -> prefs().edit()
                        .putBoolean("checkbox_enable_rumble", value)
                        .putBoolean("checkbox_vibrate_fallback", value)
                        .apply());
        final String[] deadzoneLabels = new String[DEADZONES.length];
        for (int i = 0; i < DEADZONES.length; i++) {
            deadzoneLabels[i] = DEADZONES[i] + "%";
        }
        addChoice(getString(R.string.pocket_set_deadzone), null, deadzoneLabels,
                () -> {
                    int current = prefs().getInt("seekbar_deadzone", 5);
                    for (int i = 0; i < DEADZONES.length; i++) {
                        if (DEADZONES[i] >= current) {
                            return i;
                        }
                    }
                    return DEADZONES.length - 1;
                },
                index -> prefs().edit().putInt("seekbar_deadzone", DEADZONES[index]).apply(), null);

        addHeader(R.string.pocket_s2_help, "INFO");
        addAction(getString(R.string.pocket_set_button_test), getString(R.string.pocket_set_button_test_sub), null,
                () -> startActivity(new Intent(this, ButtonTestActivity.class)));
        addToggle(getString(R.string.pocket_set_feedback), getString(R.string.pocket_set_feedback_sub),
                () -> PocketPrefs.actionFeedback(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_ACTION_FEEDBACK, value).apply());
        addAction(getString(R.string.pocket_set_guide_help), getString(R.string.pocket_set_guide_help_sub), null,
                () -> ConsoleActivity.showImmersive(new AlertDialog.Builder(this)
                        .setTitle(R.string.pocket_set_guide_help)
                        .setMessage(R.string.pocket_guide_help_body)
                        .setPositiveButton(android.R.string.ok, null)
                        .create()));
        press(R.string.pocket_det_reset);
        addAction(getString(R.string.pocket_set_buttons_reset), null, null, () -> {
            SharedPreferences.Editor e = prefs().edit();
            for (String key : prefs().getAll().keySet()) {
                if (key.startsWith("pocket_btn_") || key.startsWith("pocket_radial_")) {
                    e.remove(key);
                }
            }
            e.apply();
            refreshRows();
            Toast.makeText(this, R.string.pocket_buttons_reset_done, Toast.LENGTH_SHORT).show();
        });

        addHeader(R.string.pocket_header_advanced, "SLIDERS");
        beginFold(getString(R.string.pocket_section_all_buttons), "SLIDERS");
        addAdvanced("category_gamepad_settings", "category_onscreen_controls", "category_special_key_layout");
        endFold();
    }

    // ---- Keys and mouse ---------------------------------------------------------------------

    /** This screen, open where the mouse for Android is set up. */
    public static Intent mousePage(Context context) {
        return new Intent(context, QuickSettingsActivity.class).putExtra("tab", TAB_KEYS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    }

    /** A mouse for Android itself: allowing it, switching it, what it is and what each button does. */
    private void addAndroidMouseRows() {
        addHeader(R.string.pocket_am_header, "POINTER");
        addAction(getString(R.string.pocket_am_allow), getString(R.string.pocket_am_allow_sub),
                () -> getString(AndroidMouseService.allowed(this) ? R.string.pocket_service_on : R.string.pocket_service_off),
                this::askForMouse);
        addToggle(getString(R.string.pocket_am_now), getString(R.string.pocket_am_now_sub),
                AndroidMouseService::isOn,
                on -> {
                    if (on != AndroidMouseService.isOn() && !AndroidMouseService.toggle()) {
                        askForMouse();
                    }
                });
        addChoice(getString(R.string.pocket_am_kind), getString(R.string.pocket_am_kind_sub),
                new String[]{getString(R.string.pocket_am_kind_real), getString(R.string.pocket_am_kind_touch)},
                () -> prefs().getInt(AndroidMouseService.KEY_KIND, AndroidMouseService.KIND_REAL),
                index -> {
                    prefs().edit().putInt(AndroidMouseService.KEY_KIND, index).apply();
                    AndroidMouseService.settingsChanged();
                    rowsContainer.post(this::refreshRows); // (each has its own buttons)
                }, null);
        int from = mark();
        addAction(getString(R.string.pocket_am_from), getString(R.string.pocket_am_from_sub),
                () -> RealMouse.says(this), this::aboutRealMouse);
        showWhen(from, this::realMouse);
        addMouseButtonRows();
        addChoice(getString(R.string.pocket_am_shortcut), getString(R.string.pocket_am_shortcut_sub),
                new String[]{getString(R.string.pocket_off), getString(R.string.pocket_am_sticks),
                        getString(R.string.pocket_am_start), getString(R.string.pocket_am_select)},
                () -> prefs().getInt(AndroidMouseService.KEY_SHORTCUT, MouseShortcut.STICKS),
                index -> {
                    prefs().edit().putInt(AndroidMouseService.KEY_SHORTCUT, index).apply();
                    AndroidMouseService.settingsChanged();
                }, null);
        final String[] speeds = new String[AndroidMouseService.SPEEDS.length];
        for (int i = 0; i < speeds.length; i++) {
            speeds[i] = AndroidMouseService.SPEEDS[i] + "%";
        }
        addChoice(getString(R.string.pocket_am_speed), getString(R.string.pocket_am_speed_sub), speeds,
                () -> {
                    int now = prefs().getInt(AndroidMouseService.KEY_SPEED, 100);
                    for (int i = 0; i < AndroidMouseService.SPEEDS.length; i++) {
                        if (AndroidMouseService.SPEEDS[i] >= now) {
                            return i;
                        }
                    }
                    return AndroidMouseService.SPEEDS.length - 1;
                },
                index -> {
                    prefs().edit().putInt(AndroidMouseService.KEY_SPEED, AndroidMouseService.SPEEDS[index]).apply();
                    AndroidMouseService.settingsChanged();
                }, null);
        addChoice(getString(R.string.pocket_am_stick), getString(R.string.pocket_am_stick_sub),
                new String[]{getString(R.string.pocket_am_stick_left), getString(R.string.pocket_am_stick_right)},
                () -> prefs().getInt(AndroidMouseService.KEY_STICK, 0),
                index -> {
                    prefs().edit().putInt(AndroidMouseService.KEY_STICK, index).apply();
                    AndroidMouseService.settingsChanged();
                }, null);
        int ours = mark();
        addChoice(getString(R.string.pocket_am_size), null,
                new String[]{getString(R.string.pocket_kb_size_small), getString(R.string.pocket_kb_size_medium),
                        getString(R.string.pocket_kb_size_large)},
                () -> prefs().getInt(AndroidMouseService.KEY_SIZE, 1),
                index -> {
                    prefs().edit().putInt(AndroidMouseService.KEY_SIZE, index).apply();
                    AndroidMouseService.settingsChanged();
                }, null);
        showWhen(ours, () -> !realMouse());
        int androids = mark();
        icon("EXPAND");
        addAction(getString(R.string.pocket_am_size_android), getString(R.string.pocket_am_size_android_sub), null,
                () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        showWhen(androids, this::realMouse);
        addAction(getString(R.string.pocket_am_home), getString(R.string.pocket_am_home_sub), null, () ->
                Toast.makeText(this, HomeShortcut.addMouse(this) ? R.string.pocket_home_shortcut_asked
                        : R.string.pocket_home_shortcut_unsupported, Toast.LENGTH_LONG).show());
    }

    private boolean realMouse() {
        return AndroidMouseService.wantsReal(this);
    }

    private void open(Intent page) {
        try {
            startActivity(page);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.pocket_am_no_page, Toast.LENGTH_LONG).show();
        }
    }

    /** Every button of the handheld and what it does with the mouse on: pressed, and held a moment. */
    private void addMouseButtonRows() {
        beginFold(getString(R.string.pocket_am_buttons), "GAMEPAD");
        for (MouseButton b : MouseButton.values()) {
            addMouseButtonRow(b, false);
        }
        endFold(() -> {
            int n = MouseButtons.changed(prefs(), realMouse());
            return n == 0 ? getString(R.string.pocket_am_buttons_usual) : getString(R.string.pocket_am_buttons_changed, n);
        });
        beginFold(getString(R.string.pocket_am_held), "TIMER");
        for (MouseButton b : MouseButton.values()) {
            addMouseButtonRow(b, true);
        }
        endFold();
        int changed = mark();
        icon("RESTART");
        press(R.string.pocket_det_reset);
        addAction(getString(R.string.pocket_am_reset), getString(R.string.pocket_am_reset_sub), null, () -> {
            MouseButtons.reset(prefs(), realMouse());
            AndroidMouseService.settingsChanged();
            PocketSounds.play(this, PocketSounds.TOGGLE_ON);
            refreshRows();
        });
        showWhen(changed, () -> MouseButtons.changed(prefs(), realMouse()) > 0);
    }

    private void addMouseButtonRow(final MouseButton b, final boolean whenHeld) {
        final String name = getString(b.onPad() ? R.string.pocket_am_dpad : R.string.pocket_am_button, b.cap);
        int from = mark();
        final Row r = addAction(whenHeld ? getString(R.string.pocket_am_hold_button, name) : name,
                getString(whenHeld ? R.string.pocket_am_held_sub : R.string.pocket_am_button_sub),
                () -> getString(MouseButtons.get(prefs(), realMouse(), b, whenHeld).label(realMouse())),
                () -> pickMouseAction(name, b, whenHeld));
        // Its icon is that of what it does
        final Runnable tile = () -> r.tile.setIcon(MouseButtons.get(prefs(), realMouse(), b, whenHeld).icon);
        tile.run();
        rowRefreshers.add(tile);
        if (whenHeld) {
            // One that clicks for as long as it is down has nothing left to do when it is held
            showWhen(from, () -> !MouseButtons.get(prefs(), realMouse(), b, false).whileDown());
        }
    }

    private void pickMouseAction(String name, final MouseButton b, final boolean whenHeld) {
        final boolean real = realMouse();
        MouseAction now = MouseButtons.get(prefs(), real, b, whenHeld);
        List<StreamMenuView.Item> items = new ArrayList<>();
        int group = 0;
        for (final MouseAction a : MouseAction.choices(real, whenHeld)) {
            if (a.group != group) {
                group = a.group;
                items.add(StreamMenuView.Item.header(getString(MouseAction.GROUPS[group])));
            }
            items.add(StreamMenuView.Item.action((a == now ? "\u2713  " : "") + getString(a.label(real)), () -> {
                MouseButtons.set(prefs(), real, b, whenHeld, a);
                AndroidMouseService.settingsChanged();
                hideConsolePanel();
                PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                refreshRows();
            }).withIcon(a.icon));
        }
        PocketSounds.play(this, PocketSounds.OPEN);
        showConsolePanel(name, getString(whenHeld ? R.string.pocket_am_pick_held : R.string.pocket_am_pick), null, items);
    }

    // What a real mouse needs on this handheld, step by step

    private void aboutRealMouse() {
        switch (RealMouse.source(this)) {
            case RealMouse.MAKER:
                aboutRealMouse(R.string.pocket_am_maker_text, R.string.pocket_am_try, this::tryRealMouse, true);
                break;
            case RealMouse.SHIZUKU:
                aboutRealMouse(R.string.pocket_am_shizuku_text, R.string.pocket_am_try, this::tryRealMouse, false);
                break;
            case RealMouse.SHIZUKU_ASK:
                aboutRealMouse(R.string.pocket_am_ask_text, R.string.pocket_am_ask, () -> RealMouse.ask(() -> {
                    if (!isFinishing()) {
                        refreshRows();
                        AndroidMouseService.tryAgain();
                    }
                }), false);
                break;
            case RealMouse.SHIZUKU_ASLEEP:
                aboutRealMouse(R.string.pocket_am_asleep_text, R.string.pocket_am_open_shizuku,
                        () -> open(RealMouse.shizuku(this)), false);
                break;
            default:
                aboutRealMouse(R.string.pocket_am_nothing_text, R.string.pocket_am_get_shizuku,
                        () -> open(RealMouse.shizuku(this)), false);
                break;
        }
    }

    /** otherWay: Shizuku is offered beside it. */
    private void aboutRealMouse(int text, int button, final Runnable next, boolean otherWay) {
        AlertDialog.Builder box = new AlertDialog.Builder(this)
                .setTitle(R.string.pocket_am_from)
                .setMessage(text)
                .setPositiveButton(button, (d, w) -> next.run())
                .setNegativeButton(android.R.string.cancel, null);
        if (otherWay) {
            box.setNeutralButton(R.string.pocket_am_shizuku, (d, w) -> open(RealMouse.shizuku(this)));
        }
        ConsoleActivity.showImmersive(box.create());
    }

    private void tryRealMouse() {
        Toast.makeText(this, R.string.pocket_am_trying, Toast.LENGTH_SHORT).show();
        RealMouse.test(this, wrong -> {
            if (isFinishing()) {
                return;
            }
            refreshRows();
            boolean well = wrong.isEmpty();
            if (well) {
                AndroidMouseService.tryAgain();
            }
            ConsoleActivity.showImmersive(new AlertDialog.Builder(this)
                    .setTitle(well ? R.string.pocket_am_try_good : R.string.pocket_am_try_bad)
                    .setMessage(well ? getString(R.string.pocket_am_try_good_text) : getString(R.string.pocket_am_try_bad_text, wrong))
                    .setPositiveButton(android.R.string.ok, null)
                    .create());
        });
    }

    private void askForMouse() {
        com.limelight.pocket.ConsoleActivity.showImmersive(new AlertDialog.Builder(this)
                .setTitle(R.string.pocket_am_title)
                .setMessage(R.string.pocket_am_message)
                .setPositiveButton(R.string.pocket_a11y_open, (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (RuntimeException ignored) {
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create());
    }

    /** Typing, the mouse, and keys pressed together. */
    private void buildKeysTab() {
        addHeader(R.string.pocket_header_keyboard, "KEYBOARD");
        addKeyboardRows();

        addHeader(R.string.pocket_cat_mouse, "MOUSE");
        addToggle(getString(R.string.pocket_set_mouse), getString(R.string.pocket_set_mouse_sub),
                () -> prefs().getBoolean("checkbox_mouse_emulation", true),
                value -> prefs().edit().putBoolean("checkbox_mouse_emulation", value).apply());
        int mouseRow = mark();
        final String[] speedLabels = new String[MOUSE_SPEEDS.length];
        for (int i = 0; i < MOUSE_SPEEDS.length; i++) {
            speedLabels[i] = MOUSE_SPEEDS[i] + "%";
        }
        addChoice(getString(R.string.pocket_set_mouse_speed), getString(R.string.pocket_set_mouse_speed_sub),
                speedLabels,
                () -> {
                    int current = prefs().getInt(PreferenceConfiguration.MOUSE_EMULATION_SPEED_STRING,
                            PreferenceConfiguration.DEFAULT_MOUSE_EMULATION_SPEED);
                    for (int i = 0; i < MOUSE_SPEEDS.length; i++) {
                        if (MOUSE_SPEEDS[i] >= current) {
                            return i;
                        }
                    }
                    return MOUSE_SPEEDS.length - 1;
                },
                index -> prefs().edit().putInt(PreferenceConfiguration.MOUSE_EMULATION_SPEED_STRING,
                        MOUSE_SPEEDS[index]).apply(), null);
        showWhen(mouseRow, () -> prefs().getBoolean("checkbox_mouse_emulation", true));

        if (AndroidMouseService.supported()) {
            addAndroidMouseRows();
        }

        addHeader(R.string.pocket_cat_combos, "ALT_TAB");
        beginFold(getString(R.string.pocket_header_macros), "RECORD");
        for (int i = 0; i < ButtonActions.MACRO_SLOTS; i++) {
            final int slot = i;
            addAction(getString(R.string.pocket_macro_n, slot + 1), getString(R.string.pocket_macro_sub),
                    () -> {
                        Macro m = ButtonActions.getMacro(this, slot);
                        return m != null ? m.describe() : getString(R.string.pocket_macro_empty);
                    },
                    () -> macroOptions(slot));
        }
        endFold(() -> {
            int set = 0;
            for (int i = 0; i < ButtonActions.MACRO_SLOTS; i++) {
                set += ButtonActions.getMacro(this, i) != null ? 1 : 0;
            }
            return getString(R.string.pocket_fold_set, set, ButtonActions.MACRO_SLOTS);
        });
        beginFold(getString(R.string.pocket_header_shortcuts), "ALT_TAB");
        for (int i = 0; i < CustomShortcuts.COUNT; i++) {
            final int n = i;
            addAction(getString(R.string.pocket_shortcut_n, n + 1), getString(R.string.pocket_shortcut_sub),
                    () -> {
                        String keys = CustomShortcuts.describe(CustomShortcuts.keys(this, n));
                        return keys.isEmpty() ? getString(R.string.pocket_shortcut_empty) : keys;
                    },
                    () -> CustomShortcuts.build(this, n, this::refreshRows));
        }
        endFold(() -> {
            int set = 0;
            for (int i = 0; i < CustomShortcuts.COUNT; i++) {
                set += CustomShortcuts.describe(CustomShortcuts.keys(this, i)).isEmpty() ? 0 : 1;
            }
            return getString(R.string.pocket_fold_set, set, CustomShortcuts.COUNT);
        });

        addHeader(R.string.pocket_header_advanced, "SLIDERS");
        beginFold(getString(R.string.pocket_section_all_keys), "SLIDERS");
        addAdvanced("category_input_settings", "category_virtual_trackpad_settings");
        endFold();
    }

    // ---- Connection ---------------------------------------------------------------------

    private void buildConnectionTab() {
        addHeader(R.string.pocket_header_pcs, "DESKTOP");
        press(R.string.pocket_det_start);
        addAction(getString(R.string.pocket_cc_title), getString(R.string.pocket_cc_sub), null, this::connectionCheck);
        addAction(getString(R.string.pocket_set_add_pc), getString(R.string.pocket_set_add_pc_sub), null,
                () -> startActivity(new Intent(this, AddComputerManually.class)));

        addHeader(R.string.pocket_s2_away, "GLOBE");
        {
            // Home and away: what a stream starts with away from home (VPN, mobile data)
            final int[] steps = PocketAdaptive.AWAY_STEPS;
            String[] labels = new String[steps.length];
            for (int i = 0; i < steps.length; i++) {
                labels[i] = steps[i] == 0 ? getString(R.string.pocket_away_same) : (steps[i] / 1000) + " Mbps";
            }
            addChoice(getString(R.string.pocket_away_title), getString(R.string.pocket_away_sub), labels,
                    () -> {
                        int now = PocketAdaptive.awayKbps(this);
                        for (int i = 0; i < steps.length; i++) {
                            if (steps[i] == now) {
                                return i;
                            }
                        }
                        return 3;
                    },
                    index -> prefs().edit().putInt(PocketAdaptive.KEY_AWAY_KBPS, steps[index]).apply(), null);
        }
        addToggle(getString(R.string.pocket_set_auto_recover), getString(R.string.pocket_set_auto_recover_sub),
                () -> PocketPrefs.autoRecover(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_AUTO_RECOVER, value).apply());
        addAction(getString(R.string.horizon_compatibility_start), getString(R.string.horizon_compatibility_start_sub),
                () -> getString(com.limelight.pocket.streaming.HorizonStreamCompatibility.isArmed()
                        ? R.string.horizon_compatibility_armed : R.string.pocket_off), () -> {
                    boolean armed = !com.limelight.pocket.streaming.HorizonStreamCompatibility.isArmed();
                    com.limelight.pocket.streaming.HorizonStreamCompatibility.setArmed(armed);
                    refreshRows();
                });

        addHeader(R.string.pocket_header_usb, "USB");
        addAction(getString(R.string.pocket_set_usb_status), null,
                () -> {
                    if (UsbBridge.isConnected()) {
                        return getString(R.string.pocket_usb_status_bridge);
                    }
                    UsbLink.TetherInfo info = UsbLink.findTetherInterface();
                    if (info == null) {
                        return getString(R.string.pocket_usb_status_off);
                    }
                    return getString(R.string.pocket_usb_status_on, info.describe());
                },
                () -> showUsbHelp(this));
        addToggle(getString(R.string.pocket_set_usb_auto), getString(R.string.pocket_set_usb_auto_sub),
                () -> PocketPrefs.usbAutoConnect(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_USB_AUTO_CONNECT, value).apply());
        final String[] actionValues = {PocketPrefs.ON_CONNECT_LIBRARY, PocketPrefs.ON_CONNECT_LAST_GAME, PocketPrefs.ON_CONNECT_NOTHING};
        final String[] actionLabels = {getString(R.string.pocket_usb_action_library), getString(R.string.pocket_usb_action_last),
                getString(R.string.pocket_usb_action_nothing)};
        addChoice(getString(R.string.pocket_set_usb_action), null, actionLabels,
                () -> indexOf(actionValues, PocketPrefs.usbOnConnect(this)),
                index -> prefs().edit().putString(PocketPrefs.KEY_USB_ON_CONNECT, actionValues[index]).apply(), null);
        beginFold(getString(R.string.pocket_s2_usb_setup), "USB");
        addAction(getString(R.string.pocket_usb_help_title), getString(R.string.pocket_usb_help_sub), null,
                () -> showUsbHelp(this));
        addAction(getString(R.string.pocket_set_tether_support), getString(R.string.pocket_set_tether_support_sub),
                () -> {
                    switch (UsbLink.getTetheringSupport(this)) {
                        case UsbLink.TETHER_CHECKING:
                            return getString(R.string.horizon_tether_checking);
                        case UsbLink.TETHER_SUPPORTED:
                            return getString(R.string.pocket_tether_supported);
                        case UsbLink.TETHER_UNSUPPORTED:
                            return getString(R.string.pocket_tether_unsupported);
                        default:
                            return getString(R.string.pocket_tether_unknown);
                    }
                }, () -> showUsbHelp(this));
        addAction(getString(R.string.pocket_set_usb_tether), getString(R.string.pocket_set_usb_tether_sub), null,
                () -> UsbLink.openTetherSettings(this));
        endFold();
    }

    // ---- The look -------------------------------------------------------------------------

    /** The accents' names, in {@link com.limelight.pocket.ui.PocketTheme#ACCENTS}' order. */
    private static final int[] ACCENT_NAMES = {R.string.pocket_accent_white, R.string.pocket_accent_ice,
            R.string.pocket_accent_mint, R.string.pocket_accent_lilac, R.string.pocket_accent_rose,
            R.string.pocket_accent_amber, R.string.pocket_accent_coral, R.string.pocket_accent_lime,
            R.string.pocket_accent_cyan, R.string.pocket_accent_violet, R.string.pocket_accent_neon,
            R.string.pocket_accent_portal};
    private static final String[] BACKDROPS = {PocketPrefs.BACKDROP_AMBIENT, PocketPrefs.BACKDROP_ART,
            PocketPrefs.BACKDROP_GLOW, PocketPrefs.BACKDROP_MESH, PocketPrefs.BACKDROP_WAVES, PocketPrefs.BACKDROP_GRID,
            PocketPrefs.BACKDROP_STARS, PocketPrefs.BACKDROP_DUST, PocketPrefs.BACKDROP_BLACK};

    private String[] names(int[] ids) {
        String[] out = new String[ids.length];
        for (int i = 0; i < ids.length; i++) {
            out[i] = getString(ids[i]);
        }
        return out;
    }

    /** How it looks and moves: the theme, its parts, its glass, the boot. */
    private void buildLookTab() {
        addHeader(R.string.pocket_s2_theme, "PALETTE");
        final com.limelight.pocket.ui.PocketTheme.Preset[] themes = com.limelight.pocket.ui.PocketTheme.THEMES;
        final String[] themeLabels = new String[themes.length];
        for (int i = 0; i < themes.length; i++) {
            themeLabels[i] = getString(themes[i].name);
        }
        Row theme = addChoice(getString(R.string.pocket_set_theme), getString(R.string.pocket_set_theme_sub), themeLabels,
                () -> com.limelight.pocket.ui.PocketTheme.themeIndex(this),
                index -> {
                    com.limelight.pocket.ui.PocketTheme.applyTheme(this, index);
                    PocketSounds.reload(this);
                    rowsContainer.postDelayed(() -> PocketSounds.preview(this, PocketSounds.CATEGORY_MENU), 260);
                    wearLook();
                }, getString(R.string.pocket_value_custom));
        theme.look = true;
        theme.kind = KIND_THEME;
        // A opens them all, each one filling the screen as you pass it
        theme.opens(R.string.pocket_themes_browse, () -> {
            startActivity(new Intent(this, ThemesActivity.class));
            overridePendingTransition(R.anim.pocket_pop_enter, R.anim.pocket_pop_exit);
        });
        final int[] accents = com.limelight.pocket.ui.PocketTheme.ACCENTS;
        Row accent = addChoice(getString(R.string.pocket_set_accent), getString(R.string.pocket_set_accent_sub),
                names(ACCENT_NAMES),
                () -> {
                    int current = PocketPrefs.accentColor(this);
                    for (int i = 0; i < accents.length; i++) {
                        if (accents[i] == current) {
                            return i;
                        }
                    }
                    return -1;
                },
                index -> {
                    com.limelight.pocket.ui.Skin.keepLook(this);
                    // The second colour goes along with the new one until another is picked
                    prefs().edit().putInt(PocketPrefs.KEY_ACCENT, accents[index])
                            .putInt(com.limelight.pocket.ui.Skin.KEY_ACCENT2, 0).apply();
                    wearLook();
                }, getString(R.string.pocket_look_themes_own));
        accent.look = true;
        accent.colors = accents;
        final int[] seconds = new int[accents.length + 1];
        final String[] secondLabels = new String[accents.length + 1];
        secondLabels[0] = getString(R.string.pocket_accent2_auto);
        for (int i = 0; i < accents.length; i++) {
            seconds[i + 1] = accents[i];
            secondLabels[i + 1] = getString(ACCENT_NAMES[i]);
        }
        Row second = addChoice(getString(R.string.pocket_set_accent2), getString(R.string.pocket_set_accent2_sub),
                secondLabels,
                () -> {
                    int current = com.limelight.pocket.ui.Skin.accent2Choice(this);
                    for (int i = 0; i < seconds.length; i++) {
                        if (seconds[i] == current) {
                            return i;
                        }
                    }
                    return -1;
                },
                index -> {
                    com.limelight.pocket.ui.Skin.keepLook(this);
                    prefs().edit().putInt(com.limelight.pocket.ui.Skin.KEY_ACCENT2, seconds[index]).apply();
                    wearLook();
                }, getString(R.string.pocket_look_themes_own));
        second.look = true;
        second.colors = seconds;
        addChoice(getString(R.string.pocket_set_backdrop), getString(R.string.pocket_set_backdrop_sub), backdropNames(),
                () -> indexOf(BACKDROPS, PocketPrefs.backdrop(this)),
                index -> {
                    com.limelight.pocket.ui.Skin.keepLook(this);
                    prefs().edit().putString(PocketPrefs.KEY_BACKDROP, BACKDROPS[index]).apply();
                    wearLook();
                }, null).look = true;

        addHeader(R.string.pocket_look_material, "LAYERS");
        if (com.limelight.pocket.ui.LiveGlass.supported()) {
            // How much of what's behind comes through, and how blurred
            addChoice(getString(R.string.pocket_set_glass), getString(R.string.pocket_set_glass_sub),
                    new String[]{getString(R.string.pocket_glass_solid), getString(R.string.pocket_glass_clear),
                            getString(R.string.pocket_glass_frost), getString(R.string.pocket_glass_deep)},
                    () -> com.limelight.pocket.ui.Skin.glass(this),
                    index -> {
                        com.limelight.pocket.ui.Skin.setGlass(this, index);
                        wearLook();
                    }, null).look = true;
        }
        addChoice(getString(R.string.pocket_set_surface), getString(R.string.pocket_set_surface_sub),
                names(com.limelight.pocket.ui.PocketTheme.SURFACE_NAMES),
                () -> indexOf(com.limelight.pocket.ui.Skin.SURFACES, com.limelight.pocket.ui.Skin.surfaceChoice(this)),
                index -> {
                    com.limelight.pocket.ui.Skin.keepLook(this);
                    prefs().edit().putString(com.limelight.pocket.ui.Skin.KEY_SURFACE,
                            com.limelight.pocket.ui.Skin.SURFACES[index]).apply();
                    wearLook();
                }, null).look = true;
        addChoice(getString(R.string.pocket_set_select), getString(R.string.pocket_set_select_sub),
                names(com.limelight.pocket.ui.PocketTheme.SELECT_NAMES),
                () -> indexOf(com.limelight.pocket.ui.Skin.SELECTS, com.limelight.pocket.ui.Skin.selectChoice(this)),
                index -> {
                    com.limelight.pocket.ui.Skin.keepLook(this);
                    prefs().edit().putString(com.limelight.pocket.ui.Skin.KEY_SELECT,
                            com.limelight.pocket.ui.Skin.SELECTS[index]).apply();
                    wearLook();
                }, null).look = true;
        String[] cornerLabels = {getString(R.string.horizon_density_classic),
                getString(R.string.horizon_corners_sharp), getString(R.string.horizon_corners_soft)};
        addChoice(getString(R.string.horizon_corners_title), getString(R.string.horizon_corners_sub),
                cornerLabels, () -> com.limelight.pocket.ui.HorizonAppearance.corners(this),
                index -> {
                    prefs().edit().putInt(com.limelight.pocket.ui.HorizonAppearance.KEY_CORNERS, index).apply();
                    wearLook();
                }, null).look = true;

        addHeader(R.string.pocket_look_type, "TEXT");
        // T09: the typeface. The device's own font suits scripts Inter doesn't cover (Arabic...)
        final String[] typefaceLabels = {getString(R.string.horizon_typeface_inter),
                getString(R.string.horizon_typeface_system), getString(R.string.horizon_typeface_condensed)};
        addChoice(getString(R.string.horizon_typeface), getString(R.string.horizon_typeface_sub), typefaceLabels,
                () -> indexOf(com.limelight.pocket.ui.PocketFonts.TYPEFACES, com.limelight.pocket.ui.PocketFonts.chosen(this)),
                index -> {
                    com.limelight.pocket.ui.PocketFonts.choose(this, com.limelight.pocket.ui.PocketFonts.TYPEFACES[index]);
                    buildAgain(250);
                }, null);
        final int[] scaleValues = {75, 80, 85, 90, 100, 110, 120};
        final String[] scaleLabels = new String[scaleValues.length];
        for (int i = 0; i < scaleValues.length; i++) {
            scaleLabels[i] = scaleValues[i] + "%";
        }
        addChoice(getString(R.string.pocket_set_ui_scale), getString(R.string.pocket_set_ui_scale_sub), scaleLabels,
                () -> {
                    int current = PocketPrefs.uiScalePercent(this);
                    for (int i = 0; i < scaleValues.length; i++) {
                        if (scaleValues[i] == current) {
                            return i;
                        }
                    }
                    return -1;
                },
                index -> {
                    prefs().edit().putInt(PocketPrefs.KEY_UI_SCALE, scaleValues[index]).apply();
                    // Rebuild this screen at the new size; the others follow when you go back
                    buildAgain(350);
                }, null);

        addHeader(R.string.pocket_look_moves, "SPARKLE");
        // The user's own setting; when Android's "Remove animations" is on, the row says why
        // nothing moves (S10: reduced motion is honoured everywhere)
        addToggle(getString(R.string.pocket_set_animations), PocketPrefs.systemMotionAllowed(this)
                        ? getString(R.string.pocket_set_animations_sub) : getString(R.string.horizon_motion_system_off),
                () -> PocketPrefs.animationsPreferred(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_ANIMATIONS, value).apply());
        final String[] focusValues = {PocketPrefs.FOCUS_RING_ZOOM, PocketPrefs.FOCUS_RING, PocketPrefs.FOCUS_ZOOM};
        final String[] focusLabels = {getString(R.string.pocket_focus_ring_zoom), getString(R.string.pocket_focus_ring),
                getString(R.string.pocket_focus_zoom)};
        addChoice(getString(R.string.pocket_set_focus_style), getString(R.string.pocket_set_focus_style_sub), focusLabels,
                () -> indexOf(focusValues, PocketPrefs.focusStyle(this)),
                index -> prefs().edit().putString(PocketPrefs.KEY_FOCUS_STYLE, focusValues[index]).apply(), null);

        addHeader(R.string.pocket_look_boot, "STAR");
        addToggle(getString(R.string.pocket_set_intro), getString(R.string.pocket_set_intro_sub),
                () -> PocketPrefs.introAnimation(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_INTRO, value).apply());
        int bootRows = mark();
        final String[] bootStyles = {PocketPrefs.BOOT_NEXUS, PocketPrefs.BOOT_CLASSIC, PocketPrefs.BOOT_QUICK};
        addChoice(getString(R.string.pocket_set_boot_style), getString(R.string.pocket_set_boot_style_sub),
                new String[]{getString(R.string.pocket_boot_nexus), getString(R.string.pocket_boot_classic),
                        getString(R.string.pocket_boot_quick)},
                () -> indexOf(bootStyles, PocketPrefs.bootStyle(this)),
                index -> prefs().edit().putString(PocketPrefs.KEY_BOOT_STYLE, bootStyles[index]).apply(), null);
        press(R.string.pocket_det_play);
        addAction(getString(R.string.pocket_set_boot_play), getString(R.string.pocket_set_boot_play_sub), null,
                () -> previewBoot(PocketPrefs.bootStyle(this)));
        showWhen(bootRows, () -> PocketPrefs.introAnimation(this));

        addHeader(R.string.pocket_s2_haptics, "VIBRATE");
        addToggle(getString(R.string.pocket_set_haptics), getString(R.string.pocket_set_haptics_sub),
                () -> PocketPrefs.hapticsEnabled(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_HAPTICS, value).apply());
        int strengthRow = mark();
        addChoice(getString(R.string.pocket_set_haptic_strength), getString(R.string.pocket_set_haptic_strength_sub),
                new String[]{getString(R.string.pocket_haptic_light), getString(R.string.pocket_haptic_normal),
                        getString(R.string.pocket_haptic_strong)},
                () -> prefs().getInt("pocket_haptic_strength", 2) - 1,
                index -> {
                    prefs().edit().putInt("pocket_haptic_strength", index + 1).apply();
                    com.limelight.pocket.ui.PocketUi.haptic(this, com.limelight.pocket.ui.PocketUi.HAPTIC_HEAVY);
                }, null);
        showWhen(strengthRow, () -> PocketPrefs.hapticsEnabled(this));
    }

    private String[] backdropNames() {
        String[] out = new String[BACKDROPS.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = getString(com.limelight.pocket.ui.PocketTheme.backdropName(BACKDROPS[i]));
        }
        return out;
    }

    // ---- Library ----------------------------------------------------------------------------

    /** The game library: layout, sorting, art. */
    private void buildLibraryTab() {
        addHeader(R.string.pocket_header_layout, "GAME_BAR");
        final String[] modeLabels = {getString(R.string.pocket_view_carousel), getString(R.string.pocket_view_grid),
                getString(R.string.pocket_view_xmb)};
        addChoice(getString(R.string.pocket_view_mode), getString(R.string.pocket_view_mode_sub), modeLabels,
                () -> java.util.Arrays.asList(com.limelight.pocket.ui.LibraryLayout.MODES).indexOf(PocketPrefs.viewMode(this)),
                index -> PocketPrefs.setViewMode(this, com.limelight.pocket.ui.LibraryLayout.MODES[index]), null);
        final String[] cardLabels = {getString(R.string.pocket_cards_cover), getString(R.string.pocket_cards_wide),
                getString(R.string.pocket_cards_icon)};
        addChoice(getString(R.string.pocket_cards_style), getString(R.string.pocket_cards_style_sub), cardLabels,
                () -> java.util.Arrays.asList(com.limelight.pocket.ui.LibraryLayout.STYLES).indexOf(PocketPrefs.cardStyle(this)),
                index -> PocketPrefs.setCardStyle(this, com.limelight.pocket.ui.LibraryLayout.STYLES[index]), null);
        String[] densityLabels = {getString(R.string.horizon_density_classic),
                getString(R.string.horizon_density_compact), getString(R.string.horizon_density_large)};
        addChoice(getString(R.string.horizon_density_title), getString(R.string.horizon_density_sub),
                densityLabels, () -> com.limelight.pocket.ui.HorizonAppearance.density(this),
                index -> prefs().edit().putInt(com.limelight.pocket.ui.HorizonAppearance.KEY_DENSITY, index).apply(), null);

        addHeader(R.string.pocket_header_library, "LIST");
        addChoice(getString(R.string.pocket_set_sort), getString(R.string.pocket_set_sort_sub),
                new String[]{getString(R.string.pocket_sort_recent), getString(R.string.pocket_sort_az),
                        getString(R.string.pocket_sort_pc)},
                () -> PocketPrefs.sortModeIndex(this),
                index -> prefs().edit().putString(PocketPrefs.KEY_SORT_MODE, PocketPrefs.SORT_MODES[index]).apply(),
                null);
        addToggle(getString(R.string.pocket_set_switch_no_ask), getString(R.string.pocket_set_switch_no_ask_sub),
                () -> PocketPrefs.switchWithoutAsking(this),
                value -> PocketPrefs.setSwitchWithoutAsking(this, value));
        addToggle(getString(R.string.pocket_set_open_last), getString(R.string.pocket_set_open_last_sub),
                () -> PocketPrefs.openLastPc(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_OPEN_LAST_PC, value).apply());
        addToggle(getString(R.string.pocket_set_latency), getString(R.string.pocket_set_latency_sub),
                () -> PocketPrefs.showLatency(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_SHOW_LATENCY, value).apply());

        addHeader(R.string.pocket_header_art, "PHOTO");
        addAction(getString(R.string.pocket_set_sgdb_key), getString(R.string.pocket_set_sgdb_key_sub),
                () -> getString(PocketArt.hasKey(this) ? R.string.pocket_art_key_set : R.string.pocket_art_key_missing),
                () -> ArtPickerActivity.askForKey(this, this::refreshRows));
        addToggle(getString(R.string.pocket_set_auto_art), getString(R.string.pocket_set_auto_art_sub),
                () -> PocketArt.autoArt(this),
                value -> prefs().edit().putBoolean(PocketArt.KEY_AUTO_ART, value).apply());
        addToggle(getString(R.string.pocket_set_animated_art), getString(R.string.pocket_set_animated_art_sub),
                () -> PocketArt.animatedArt(this),
                value -> {
                    prefs().edit().putBoolean(PocketArt.KEY_ANIMATED, value).apply();
                    if (value) {
                        PocketArt.retryAnimated(this);
                    }
                });
        addToggle(getString(R.string.horizon_art_motion_title), getString(R.string.horizon_art_motion_sub),
                () -> com.limelight.pocket.ui.HorizonAppearance.artMotion(this),
                value -> prefs().edit().putBoolean(com.limelight.pocket.ui.HorizonAppearance.KEY_ART_MOTION, value).apply());
        addToggle(getString(R.string.pocket_set_color_art), getString(R.string.pocket_set_color_art_sub),
                () -> PocketPrefs.colorBackgroundArt(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_COLOR_ART, value).apply());
        addToggle(getString(R.string.pocket_set_logos), getString(R.string.pocket_set_logos_sub),
                () -> PocketArt.logosForNames(this),
                value -> prefs().edit().putBoolean(PocketArt.KEY_LOGOS, value).apply());
        int logoRow = mark();
        {
            final int[] sizes = PocketPrefs.LOGO_SCALES;
            String[] labels = new String[sizes.length];
            for (int i = 0; i < sizes.length; i++) {
                labels[i] = sizes[i] + "%";
            }
            addChoice(getString(R.string.pocket_logo_size), getString(R.string.pocket_logo_size_sub), labels,
                    () -> {
                        int now = PocketPrefs.logoScale(this);
                        for (int i = 0; i < sizes.length; i++) {
                            if (sizes[i] == now) {
                                return i;
                            }
                        }
                        return 4;
                    },
                    index -> prefs().edit().putInt(PocketPrefs.KEY_LOGO_SCALE, sizes[index]).apply(),
                    null);
        }
        showWhen(logoRow, () -> PocketArt.logosForNames(this));
        press(R.string.pocket_det_clear);
        addAction(getString(R.string.pocket_set_clear_art), getString(R.string.pocket_set_clear_art_sub), null, () -> {
            PocketArt.clearAll(this);
            PocketSounds.play(this, PocketSounds.TOGGLE_OFF);
            Toast.makeText(this, R.string.pocket_art_cleared, Toast.LENGTH_SHORT).show();
        });

        addHeader(R.string.pocket_header_cocoon, "APPS");
        addCocoonRows();
    }

    /** Cocoon, the handheld frontend: the PCs' games on its grid, and Home back to it. */
    private void addCocoonRows() {
        addAction(getString(R.string.pocket_cocoon_games), getString(R.string.pocket_cocoon_games_sub),
                () -> {
                    String folder = CocoonLink.folderName(this);
                    return folder != null ? folder : getString(R.string.pocket_service_off);
                },
                () -> {
                    if (CocoonLink.folder(this) == null) {
                        Toast.makeText(this, R.string.pocket_cocoon_pick_hint, Toast.LENGTH_LONG).show();
                        try {
                            CocoonLink.pickFolder(this);
                        } catch (RuntimeException e) {
                            Toast.makeText(this, R.string.pocket_cocoon_failed, Toast.LENGTH_LONG).show();
                        }
                        return;
                    }
                    CocoonLink.syncAll(this, games -> {
                        if (isFinishing()) return;
                        PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                        Toast.makeText(this, getResources().getQuantityString(R.plurals.pocket_cocoon_synced,
                                games, games), Toast.LENGTH_SHORT).show();
                    });
                });
        if (CocoonLink.folder(this) != null) {
            press(R.string.pocket_det_stop);
            addAction(getString(R.string.pocket_cocoon_stop), getString(R.string.pocket_cocoon_stop_sub), null, () -> {
                CocoonLink.stop(this);
                PocketSounds.play(this, PocketSounds.TOGGLE_OFF);
                buildSelectedTab(currentTab, false);
            });
        }
        addToggle(getString(R.string.pocket_cocoon_home_hold), getString(R.string.pocket_cocoon_home_hold_sub),
                () -> ButtonActions.get(this, ButtonActions.BUTTON_HOME, ButtonActions.GESTURE_HOLD)
                        == PocketAction.ANDROID_HOME,
                value -> ButtonActions.set(this, ButtonActions.BUTTON_HOME, ButtonActions.GESTURE_HOLD,
                        value ? PocketAction.ANDROID_HOME : PocketAction.GUIDE));
    }

    // ---- System -----------------------------------------------------------------------------

    /** Where the update is (checking, downloading 40%...), shown on its row. */
    private String updateStatus;

    /** Updates, the device, backups, accounts. */
    private void buildSystemTab() {
        addHeader(R.string.pocket_upd_header, "DOWNLOAD");
        press(R.string.pocket_det_check);
        addAction(getString(R.string.pocket_upd_check), getString(R.string.pocket_upd_check_sub, Updater.current()),
                () -> updateStatus != null ? updateStatus
                        : Updater.knownNewer(this) != null ? getString(R.string.pocket_upd_ready_short)
                        : getString(R.string.pocket_upd_this, Updater.current()),
                this::checkUpdate);

        addHeader(R.string.pocket_play_header, "CHART");
        addAction(getString(R.string.pocket_play_title), getString(R.string.pocket_play_sub),
                () -> {
                    long week = PlayLog.weekTotal(this);
                    return week > 0 ? getString(R.string.pocket_play_value_week, SessionSummary.shortDuration(this, week))
                            : getString(R.string.pocket_play_none_week);
                },
                () -> startActivity(new Intent(this, PlayStatsActivity.class)));

        addHeader(R.string.pocket_header_device, "INFO");
        addAction(getString(R.string.pocket_info_title), getString(R.string.pocket_set_handheld_sub),
                () -> com.limelight.pocket.device.DeviceInfoPanel.chipLabel(),
                () -> com.limelight.pocket.device.DeviceInfoPanel.show(this));
        final String[] modes = {DockMode.AUTO, DockMode.HANDHELD, DockMode.DOCKED};
        addChoice(getString(R.string.pocket_set_dock_mode), getString(R.string.pocket_set_dock_mode_sub),
                new String[]{getString(R.string.pocket_dock_auto), getString(R.string.pocket_dock_handheld),
                        getString(R.string.pocket_dock_docked)},
                () -> java.util.Arrays.asList(modes).indexOf(DockMode.mode(this)),
                index -> DockMode.setMode(this, modes[index]), null);
        int dockNow = mark();
        addAction(getString(R.string.pocket_set_dock_now), getString(R.string.pocket_set_dock_now_sub),
                () -> getString(DockMode.isDocked(this) ? R.string.pocket_dock_docked : R.string.pocket_dock_handheld)
                        + (DockMode.onTv(this) ? "  ·  " + getString(R.string.pocket_dock_tv_found) : ""),
                null);
        showWhen(dockNow, () -> DockMode.AUTO.equals(DockMode.mode(this)));
        int dockEdges = mark();
        final int[] edges = {0, 12, 24, 36, 48};
        addChoice(getString(R.string.pocket_set_dock_edges), getString(R.string.pocket_set_dock_edges_sub),
                new String[]{getString(R.string.pocket_off), "12 dp", "24 dp", "36 dp", "48 dp"},
                () -> {
                    int v = prefs().getInt("pocket_dock_safe_area", 24);
                    for (int i = 0; i < edges.length; i++) {
                        if (edges[i] == v) {
                            return i;
                        }
                    }
                    return 2;
                },
                index -> prefs().edit().putInt("pocket_dock_safe_area", edges[index]).apply(), null);
        showWhen(dockEdges, () -> !DockMode.HANDHELD.equals(DockMode.mode(this)));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            addAction(getString(R.string.pocket_set_language), getString(R.string.pocket_set_language_sub), null, () -> {
                try {
                    startActivity(new Intent(Settings.ACTION_APP_LOCALE_SETTINGS,
                            Uri.parse("package:" + getPackageName())));
                } catch (RuntimeException e) {
                    startActivity(new Intent(this, StreamSettings.class));
                }
            });
        }
        addAction(getString(R.string.pocket_store_title), getString(R.string.pocket_store_sub), null, this::storage);
        beginFold(getString(R.string.horizon_permissions_title), "SHIELD");
        for (com.limelight.pocket.device.HorizonPermissions.Capability capability
                : com.limelight.pocket.device.HorizonPermissions.Capability.values()) {
            addAction(getString(capability.title), getString(capability.description),
                    () -> getString(com.limelight.pocket.device.HorizonPermissions.status(this, capability)),
                    () -> com.limelight.pocket.device.HorizonPermissions.open(this, capability));
        }
        endFold();

        addHeader(R.string.pocket_s2_backup, "BOX");
        addAction(getString(R.string.pocket_set_profiles), getString(R.string.pocket_set_profiles_sub), null,
                () -> startActivity(new Intent(this, ProfilesActivity.class)));
        press(R.string.pocket_det_save);
        addAction(getString(R.string.pocket_backup_title), getString(R.string.pocket_backup_sub), null, this::backup);
        press(R.string.pocket_det_choose);
        addAction(getString(R.string.pocket_restore_title), getString(R.string.pocket_restore_sub), null, this::restore);

        addHeader(R.string.pocket_header_accounts, "USER");
        addAction(getString(R.string.pocket_set_steam), getString(R.string.pocket_set_steam_sub),
                () -> {
                    if (!com.limelight.pocket.pclib.SteamAccount.linked(this)) {
                        return getString(R.string.pocket_steam_not_linked);
                    }
                    String name = com.limelight.pocket.pclib.SteamAccount.name(this);
                    return name.isEmpty() ? com.limelight.pocket.pclib.SteamAccount.steamId(this) : name;
                },
                () -> com.limelight.pocket.pclib.PcLibraryActivity.askToLink(this, this::refreshRows));

        addHeader(R.string.pocket_s2_setup, "RESTART");
        press(R.string.pocket_det_apply);
        addAction(getString(R.string.pocket_set_rp6), getString(R.string.pocket_set_rp6_sub), null, () ->
                ConsoleActivity.showImmersive(new AlertDialog.Builder(this)
                        .setTitle(R.string.pocket_set_rp6)
                        .setMessage(R.string.pocket_rp6_confirm)
                        .setPositiveButton(R.string.pocket_apply, (d, w) -> {
                            PocketSetup.applyRp6Defaults(this);
                            Toast.makeText(this, R.string.pocket_rp6_applied, Toast.LENGTH_SHORT).show();
                            refreshRows();
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .create()));
        press(R.string.pocket_det_start);
        addAction(getString(R.string.pocket_set_rerun_setup), getString(R.string.pocket_set_rerun_setup_sub), null, () -> {
            startActivity(new Intent(this, OnboardingActivity.class).putExtra(OnboardingActivity.EXTRA_RERUN, true));
            overridePendingTransition(R.anim.pocket_pop_enter, R.anim.pocket_pop_exit);
            finish();
        });
        press(R.string.pocket_det_reset);
        addAction(getString(R.string.pocket_set_reset_tips), getString(R.string.pocket_set_reset_tips_sub), null, () -> {
            PocketPrefs.resetTips(this);
            PocketSounds.play(this, PocketSounds.TOGGLE_ON);
            Toast.makeText(this, R.string.pocket_tips_reset_done, Toast.LENGTH_SHORT).show();
        });

        addHeader(R.string.pocket_header_app_about, "INFO");
        addAction(getString(R.string.pocket_set_about), getString(R.string.pocket_about_sub),
                () -> BuildConfig.VERSION_NAME, null);
    }

    // ---- Rows: an icon on each, cards per section, folds, rows shown only when they apply --

    private static final String ROW_TAG = "pocket_row";
    private static final int HIDDEN_BY_FOLD = 1;
    private static final int HIDDEN_BY_RULE = 2;
    /** The icon the next row gets (else the one its title has, else its section's). */
    private String nextIcon;
    /** What A does on the next action, in a word (else "Open"). */
    private int nextPress;
    private String sectionIcon = "SLIDERS";
    private String section;
    private String iconBeforeFold;
    private java.util.Map<String, String> rowIcons;
    private final java.util.Map<String, Boolean> openFolds = new java.util.HashMap<>();
    private java.util.Map<View, Integer> hiddenBy = new java.util.HashMap<>();
    private List<Runnable> rules = new ArrayList<>();
    private java.util.Map<View, Row> rows = new java.util.LinkedHashMap<>();
    /** The row the focus (or the last touch) is on; null: a category. */
    private Row current;
    private Row touchedRow;
    /** This touch only looks at a row: the pane beside it has everything it can be set to. */
    private boolean lookOnly;
    private int foldStart = -1;
    private String foldKey;
    private Row foldRow;
    private int revealOrder;
    private TextView rowHelp;
    private CharSequence helpShown;
    private int rowCount;

    private interface PageFiller { void fill(SettingDetails.Page page); }

    // What the buttons at the foot of the screen say on it
    private static final int KIND_TAB = 0;
    private static final int KIND_VALUE = 1;
    private static final int KIND_SWITCH = 2;
    private static final int KIND_OPENS = 3;
    private static final int KIND_FOLD = 4;
    private static final int KIND_PLAIN = 5;
    /** The theme: left and right change it, A shows them all. */
    private static final int KIND_THEME = 6;
    private int hintsFor = -1;

    /** A row: what it is, how it is set now, and what the pane beside the rows shows for it. */
    private final class Row {
        final LinearLayout view;
        final String key = "row" + rowCount++;
        final String title;
        final String help;
        final String icon;
        final String section = QuickSettingsActivity.this.section;
        final String fold = foldStart >= 0 ? foldKey : null;
        final IconTile tile;
        final TextView name;
        int kind = KIND_PLAIN;
        TextView value;
        boolean quiet;
        /** The value with its arrows; they show on the row you are on. */
        LinearLayout group;
        ImageView left;
        ImageView right;
        ImageView chevron;
        SkinSwitch toggle;
        PocketSlider slider;
        /** How it is set, in words (null: it only opens something). */
        TextGetter says;
        PageFiller fill;
        int press = R.string.pocket_det_open;
        Runnable open;
        boolean look;
        int[] colors;

        Row(LinearLayout view, String title, String help, String icon, IconTile tile, TextView name) {
            this.view = view;
            this.title = title;
            this.help = help;
            this.icon = icon;
            this.tile = tile;
            this.name = name;
        }

        /** A opens something instead of stepping to the next value. */
        void opens(int press, Runnable open) {
            this.press = press;
            this.open = open;
            view.setOnClickListener(v -> {
                PocketSounds.play(QuickSettingsActivity.this, PocketSounds.SELECT);
                open.run();
            });
        }

        void wear() {
            view.setBackground(rowInCard());
            tile.wear(skin);
            name.setTextColor(skin.words(skin.text));
            if (value != null) {
                value.setTextColor(skin.words(quiet ? skin.soft : skin.text));
            }
            android.content.res.ColorStateList arrows = skin.words(skin.faint);
            for (ImageView arrow : new ImageView[]{left, right, chevron}) {
                if (arrow != null) {
                    arrow.setImageTintList(arrows);
                }
            }
            if (toggle != null) {
                toggle.wear(skin);
            }
            if (slider != null) {
                slider.wear(skin);
            }
        }

        /** Without the pane the arrows are always there (to be touched); with it, on the lit row. */
        void lit(boolean on, boolean animate) {
            if (group == null || !paneShown) {
                return;
            }
            boolean rtl = view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            float rest = on ? 0f : (rtl ? -1 : 1) * dp(ARROW_DP - 4);
            float alpha = on ? 1f : 0f;
            if (animate && PocketPrefs.animationsEnabled(QuickSettingsActivity.this)) {
                group.animate().translationX(rest).setStartDelay(0).setDuration(on ? 300 : 180)
                        .setInterpolator(com.limelight.pocket.ui.PocketMotion.DECELERATE).start();
                left.animate().alpha(alpha).setStartDelay(0).setDuration(160).start();
                right.animate().alpha(alpha).setStartDelay(0).setDuration(160).start();
            }
            else {
                group.setTranslationX(rest);
                left.setAlpha(alpha);
                right.setAlpha(alpha);
            }
        }

        SettingDetails.Page page() {
            SettingDetails.Page p = new SettingDetails.Page(key, icon, title, help);
            p.look = look;
            p.colors = colors;
            if (open != null) {
                p.press = getString(press);
                p.open = open;
            }
            if (fill != null) {
                fill.fill(p);
            }
            return p;
        }
    }

    private static final int ARROW_DP = 20;

    private void icon(String name) {
        nextIcon = name;
    }

    private void press(int word) {
        nextPress = word;
    }

    // ---- The pane beside the rows ---------------------------------------------------------------

    /** What the row (or the category) you are on is, and everything it can be. */
    private void showDetails() {
        if (details == null) {
            return;
        }
        if (current == null) {
            showCategory();
            return;
        }
        if (paneShown) {
            details.show(current.page());
        }
        hints(current.kind);
    }

    /** On a category: what is in it, and how its main settings are set. */
    private void showCategory() {
        current = null;
        if (paneShown) {
            SettingDetails.Page p = new SettingDetails.Page("tab" + currentTab, TAB_ICONS[currentTab],
                    getString(TAB_NAMES[currentTab]), getString(TAB_ABOUT[currentTab]));
            List<Row> shown = new ArrayList<>();
            for (Row r : rows.values()) {
                if (r.view.getVisibility() == View.VISIBLE && r.kind != KIND_FOLD) {
                    shown.add(r);
                }
            }
            p.facts = facts(shown, 6);
            details.show(p);
        }
        hints(KIND_TAB);
    }

    private static String[][] facts(List<Row> of, int most) {
        List<String[]> out = new ArrayList<>();
        for (Row r : of) {
            String says = r.says != null ? r.says.get() : null;
            if (!TextUtils.isEmpty(says) && out.size() < most) {
                out.add(new String[]{r.title, says});
            }
        }
        return out.toArray(new String[0][]);
    }

    /** The focus (or a finger) is on this row now. */
    private void on(Row r) {
        current = r;
        if (paneShown) {
            details.show(r.page());
        }
        else {
            showHelp(r.help);
        }
        hints(r.kind);
    }

    /** With no focus to show (touch), the row last touched keeps a quiet tint. */
    private void touched(Row r) {
        if (touchedRow != null && touchedRow != r) {
            touchedRow.view.setSelected(false);
        }
        touchedRow = r;
        if (r != null) {
            r.view.setSelected(true);
        }
    }

    private void hints(int kind) {
        if (hintsFor == kind) {
            return;
        }
        hintsFor = kind;
        Hint back = hintB(this, R.string.pocket_hint_back);
        Hint tab = hintShoulders(this, R.string.pocket_set_hint_category);
        Hint jump = hintTriggers(this, R.string.pocket_set_hint_section);
        switch (kind) {
            case KIND_VALUE:
                setHints(hintSides(this, R.string.pocket_hint_change), back, tab, jump);
                break;
            case KIND_THEME:
                setHints(hintA(this, R.string.pocket_themes_browse), hintSides(this, R.string.pocket_hint_change), back, tab);
                break;
            case KIND_SWITCH:
                setHints(hintA(this, R.string.pocket_set_hint_switch), back, tab, jump);
                break;
            case KIND_PLAIN:
                setHints(back, tab, jump);
                break;
            case KIND_FOLD:
                setHints(hintA(this, R.string.pocket_set_hint_fold), back, tab, jump);
                break;
            default:
                setHints(hintA(this, R.string.pocket_hint_open), back, tab, jump);
                break;
        }
    }

    /** A section title; its rows without an icon of their own take this one. */
    private void addHeader(int text, String icon) {
        addHeader(text);
        sectionIcon = icon;
    }

    private String iconFor(String title) {
        if (rowIcons == null) {
            rowIcons = new java.util.HashMap<>();
            Object[] table = {
                    // Stream
                    R.string.pocket_set_preset, "STAR", R.string.pocket_set_resolution, "EXPAND",
                    R.string.pocket_set_fps, "SPEED", R.string.pocket_set_bitrate_wifi, "WIFI",
                    R.string.pocket_set_bitrate_usb, "USB", R.string.pocket_set_codec, "FILM",
                    R.string.pocket_set_hdr, "SUN", R.string.pocket_set_picture, "PALETTE",
                    R.string.pocket_set_stream_mode, "BOLT",
                    R.string.pocket_set_framegen, "LAYERS", R.string.pocket_lsfgb_title, "FOLDER",
                    R.string.pocket_lsfgb_multiplier, "COPY", R.string.pocket_lsfgb_flow, "SLIDERS",
                    R.string.pocket_lsfgb_performance, "SPEED", R.string.pocket_set_lsfg_open, "APPS",
                    R.string.pocket_set_adaptive, "PULSE", R.string.pocket_set_perf, "STATS",
                    R.string.pocket_set_modern_hud, "CHART", R.string.pocket_notif_show, "BELL",
                    R.string.pocket_notif_access, "LOCK", R.string.pocket_notif_text, "EYE",
                    R.string.pocket_set_battery_alerts, "BATTERY", R.string.pocket_set_break, "TIMER",
                    R.string.pocket_play_title, "CHART", R.string.pocket_set_resume, "RESTART",
                    R.string.pocket_set_mic, "MIC", R.string.horizon_dsp_title, "MUSIC",
                    R.string.horizon_eq_title, "SLIDERS", R.string.horizon_audio_title, "VOLUME_UP",
                    R.string.pocket_set_auto_battery, "BATTERY", R.string.horizon_power_stream_limit, "THERMO",
                    R.string.horizon_scene_display_cap, "SUN", R.string.pocket_set_sustained, "SPEED",
                    R.string.pocket_set_pacing, "TIMER", R.string.horizon_stream_profiles, "LIST",
                    R.string.pocket_set_vdisplay, "DESKTOP", R.string.pocket_set_signin_helper, "LOCK",
                    R.string.horizon_audio_fx_title, "MUSIC", R.string.pocket_set_advanced, "GEAR",
                    // Controls
                    R.string.horizon_console_buttons, "GAMEPAD", R.string.pocket_set_flip, "SWAP",
                    R.string.pocket_set_which_back, "SEARCH", R.string.pocket_set_which_home, "SEARCH",
                    R.string.pocket_set_home_service, "LOCK", R.string.pocket_set_hotkey, "SEARCH",
                    R.string.pocket_set_m2_key, "SEARCH", R.string.pocket_set_launcher, "HOME",
                    R.string.pocket_radial_edit, "RADIAL", R.string.pocket_radial_hold, "TIMER",
                    R.string.pocket_radial_size, "EXPAND", R.string.pocket_radial_spin, "REPEAT",
                    R.string.pocket_radial_last_page, "UNDO", R.string.pocket_gyro_mode, "GYRO",
                    R.string.pocket_gyro_when, "TARGET", R.string.pocket_gyro_speed, "SPEED",
                    R.string.pocket_gyro_invert, "SWAP", R.string.pocket_set_rumble, "VIBRATE",
                    R.string.pocket_set_deadzone, "GUIDE", R.string.pocket_set_mouse, "MOUSE",
                    R.string.pocket_set_mouse_speed, "SPEED", R.string.pocket_kb_turn_on, "KEYBOARD",
                    R.string.pocket_kb_use, "TOUCH_KEYBOARD", R.string.pocket_kb_language, "GLOBE",
                    R.string.pocket_kb_suggest, "SPARKLE", R.string.pocket_kb_forget, "TRASH",
                    R.string.pocket_kb_clips, "CLIPBOARD",
                    R.string.pocket_kb_place, "EXPAND",
                    R.string.pocket_am_allow, "SHIELD", R.string.pocket_am_now, "POINTER",
                    R.string.pocket_am_shortcut, "BOLT", R.string.pocket_am_speed, "SPEED",
                    R.string.pocket_am_size, "EXPAND", R.string.pocket_am_home, "HOME",
                    R.string.pocket_am_kind, "MOUSE", R.string.pocket_am_from, "SHIELD",
                    R.string.pocket_am_stick, "GAMEPAD",
                    R.string.pocket_set_button_test, "GAMEPAD", R.string.pocket_set_feedback, "INFO",
                    R.string.pocket_set_guide_help, "GUIDE", R.string.pocket_set_buttons_reset, "TRASH",
                    // Connection
                    R.string.pocket_cc_title, "PULSE", R.string.pocket_set_add_pc, "DESKTOP",
                    R.string.pocket_away_title, "GLOBE", R.string.pocket_set_auto_recover, "RESTART",
                    R.string.horizon_compatibility_start, "SHIELD", R.string.pocket_set_usb_status, "USB",
                    R.string.pocket_set_usb_auto, "USB", R.string.pocket_set_usb_action, "NEXT",
                    R.string.pocket_usb_help_title, "INFO", R.string.pocket_set_tether_support, "CHART",
                    R.string.pocket_set_usb_tether, "GEAR",
                    // Look and sound
                    R.string.pocket_set_theme, "PALETTE", R.string.pocket_set_accent, "DROP",
                    R.string.pocket_set_accent2, "DROP", R.string.pocket_set_backdrop, "PHOTO",
                    R.string.pocket_set_glass, "SPARKLE", R.string.pocket_set_surface, "LAYERS",
                    R.string.pocket_set_select, "TARGET", R.string.horizon_typeface, "TEXT",
                    R.string.pocket_set_ui_scale, "EXPAND", R.string.pocket_set_animations, "PLAY",
                    R.string.pocket_set_intro, "STAR", R.string.pocket_set_boot_style, "SPARKLE",
                    R.string.pocket_set_boot_play, "PLAY", R.string.pocket_set_focus_style, "GAME_BAR",
                    R.string.pocket_set_haptics, "VIBRATE", R.string.pocket_set_haptic_strength, "SLIDERS",
                    R.string.pocket_set_sounds, "VOLUME_UP", R.string.pocket_set_sound_style, "MUSIC",
                    R.string.pocket_set_vol_master, "VOLUME_UP", R.string.pocket_set_vol_nav, "VOLUME_DOWN",
                    R.string.pocket_set_vol_menu, "VOLUME_DOWN", R.string.pocket_set_vol_boot, "VOLUME_DOWN",
                    R.string.pocket_set_music, "MUSIC", R.string.pocket_set_music_volume, "VOLUME_UP",
                    R.string.pocket_set_music_pick, "FOLDER",
                    // Library
                    R.string.pocket_view_mode, "GAME_BAR", R.string.pocket_cards_style, "LAYERS",
                    R.string.horizon_density_title, "EXPAND", R.string.horizon_corners_title, "SLIDERS",
                    R.string.pocket_set_sort, "LIST", R.string.pocket_set_switch_no_ask, "SWAP",
                    R.string.pocket_set_open_last, "DESKTOP", R.string.pocket_set_latency, "PULSE",
                    R.string.pocket_set_sgdb_key, "LOCK", R.string.pocket_set_auto_art, "PHOTO",
                    R.string.pocket_set_animated_art, "PLAY", R.string.horizon_art_motion_title, "SPARKLE",
                    R.string.pocket_set_color_art, "PALETTE", R.string.pocket_set_logos, "TEXT",
                    R.string.pocket_logo_size, "EXPAND", R.string.pocket_set_clear_art, "TRASH",
                    R.string.pocket_cocoon_games, "APPS", R.string.pocket_cocoon_stop, "DISCONNECT",
                    R.string.pocket_cocoon_home_hold, "HOME",
                    // System
                    R.string.pocket_upd_check, "DOWNLOAD", R.string.pocket_info_title, "INFO",
                    R.string.pocket_set_dock_mode, "TV", R.string.pocket_set_dock_now, "TV",
                    R.string.pocket_set_dock_edges, "EXPAND", R.string.pocket_set_language, "GLOBE",
                    R.string.pocket_store_title, "FOLDER", R.string.pocket_set_profiles, "USER",
                    R.string.pocket_backup_title, "BOX", R.string.pocket_restore_title, "UNDO",
                    R.string.pocket_set_steam, "USER", R.string.pocket_set_rp6, "GAMEPAD",
                    R.string.pocket_set_rerun_setup, "RESTART", R.string.pocket_set_reset_tips, "INFO",
                    R.string.pocket_set_about, "INFO",
            };
            for (int i = 0; i + 1 < table.length; i += 2) {
                rowIcons.put(getString((Integer) table[i]), (String) table[i + 1]);
            }
            String[] gestures = {"ENTER", "REPEAT", "TIMER"};
            for (int g = 0; g < gestures.length; g++) {
                rowIcons.put(getString(ButtonActions.gestureLabel(g)), gestures[g]);
            }
        }
        return title != null ? rowIcons.get(title) : null;
    }

    private int mark() {
        return rowsContainer.getChildCount();
    }

    /** The rows added since `from` show only while `when` holds (LSFG's options only with LSFG...). */
    private void showWhen(int from, final BoolGetter when) {
        final List<View> views = new ArrayList<>();
        for (int i = from; i < rowsContainer.getChildCount(); i++) {
            views.add(rowsContainer.getChildAt(i));
        }
        Runnable rule = () -> {
            boolean show = when.get();
            for (View v : views) {
                setHidden(v, HIDDEN_BY_RULE, !show);
            }
        };
        rules.add(rule);
        rule.run();
    }

    private void applyRules() {
        revealOrder = 0;
        for (Runnable r : rules) {
            r.run();
        }
    }

    private void setHidden(View v, int why, boolean hidden) {
        Integer was = hiddenBy.get(v);
        int bits = was == null ? 0 : was;
        bits = hidden ? (bits | why) : (bits & ~why);
        hiddenBy.put(v, bits);
        int visibility = bits == 0 ? View.VISIBLE : View.GONE;
        if (v.getVisibility() == visibility) {
            return;
        }
        v.setVisibility(visibility);
        if (visibility == View.VISIBLE && PocketPrefs.animationsEnabled(this)) {
            // Rows that appear slide down into place, one after another
            v.setAlpha(0f);
            v.setTranslationY(-dp(8));
            v.animate().alpha(1f).translationY(0f).setStartDelay(Math.min(8, revealOrder++) * 26L)
                    .setDuration(260).setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
        }
    }

    /** A row that opens to show the rows after it (until endFold): what is changed less often. */
    private void beginFold(String title, String icon) {
        nextIcon = icon;
        Row r = newRow(title, null);
        r.kind = KIND_FOLD;
        r.quiet = true;
        r.value = valueText(true);
        r.value.setPaddingRelative(dp(10), 0, dp(4), 0);
        r.view.addView(r.value);
        r.chevron = chevron(R.drawable.ic_chevron_right, ARROW_DP);
        r.view.addView(r.chevron);
        r.wear();
        foldKey = title;
        foldRow = r;
        foldStart = rowsContainer.getChildCount();
        iconBeforeFold = sectionIcon;
        sectionIcon = icon;
    }

    /** What pressing a button does, and holding it. */
    private String whatItDoes(int button) {
        PocketAction tap = ButtonActions.get(this, button, ButtonActions.GESTURE_TAP);
        PocketAction hold = ButtonActions.get(this, button, ButtonActions.GESTURE_HOLD);
        if (tap == PocketAction.NONE && hold == PocketAction.NONE) {
            return getString(R.string.pocket_not_set);
        }
        return tap == PocketAction.NONE ? hold.shortLabel(this) : hold == PocketAction.NONE || hold == tap
                ? tap.shortLabel(this) : tap.shortLabel(this) + "  \u00b7  " + hold.shortLabel(this);
    }

    private void endFold() {
        endFold(null);
    }

    /** says: how what is inside is set, in a word or two (null: how many settings there are). */
    private void endFold(final TextGetter says) {
        if (foldStart < 0) {
            return;
        }
        final Row r = foldRow;
        final List<View> kids = new ArrayList<>();
        final List<Row> inside = new ArrayList<>();
        for (int i = foldStart; i < rowsContainer.getChildCount(); i++) {
            View kid = rowsContainer.getChildAt(i);
            kids.add(kid);
            if (ROW_TAG.equals(kid.getTag())) {
                inside.add(rows.get(kid));
                // Inside a fold: set in a little
                kid.setPaddingRelative(kid.getPaddingStart() + dp(14), kid.getPaddingTop(),
                        kid.getPaddingEnd(), kid.getPaddingBottom());
            }
        }
        final String key = foldKey;
        final Runnable tell = () -> r.value.setText(says != null ? says.get()
                : getResources().getQuantityString(R.plurals.pocket_find_count, inside.size(), inside.size()));
        tell.run();
        rowRefreshers.add(tell);
        final Runnable apply = () -> {
            boolean open = Boolean.TRUE.equals(openFolds.get(key));
            for (View kid : kids) {
                setHidden(kid, HIDDEN_BY_FOLD, !open);
            }
        };
        r.chevron.setRotation(Boolean.TRUE.equals(openFolds.get(key)) ? 90f : 0f);
        apply.run();
        final Runnable turn = () -> {
            boolean open = !Boolean.TRUE.equals(openFolds.get(key));
            openFolds.put(key, open);
            PocketSounds.play(this, open ? PocketSounds.OPEN : PocketSounds.BACK);
            PocketUi.haptic(this, PocketUi.HAPTIC_TICK);
            revealOrder = 0;
            apply.run();
            if (PocketPrefs.animationsEnabled(this)) {
                r.chevron.animate().rotation(open ? 90f : 0f).setDuration(260)
                        .setInterpolator(com.limelight.pocket.ui.Spring.POP).start();
            }
            else {
                r.chevron.setRotation(open ? 90f : 0f);
            }
            if (open) {
                rowsContainer.postDelayed(() -> scrollToShow(r.view, kids), 40);
            }
            showDetails();
        };
        // The pane tells what is inside before it is opened
        r.fill = page -> {
            page.value = getResources().getQuantityString(R.plurals.pocket_find_count, inside.size(), inside.size());
            page.facts = facts(inside, 6);
            page.press = getString(Boolean.TRUE.equals(openFolds.get(key)) ? R.string.pocket_det_hide : R.string.pocket_det_show);
            page.open = turn;
        };
        r.view.setOnClickListener(v -> turn.run());
        foldStart = -1;
        foldKey = null;
        sectionIcon = iconBeforeFold;
    }

    /** After a fold opens: scroll so its rows show, keeping the fold's own row on screen. */
    private void scrollToShow(View row, List<View> kids) {
        View last = null;
        for (View kid : kids) {
            if (kid.getVisibility() == View.VISIBLE) {
                last = kid;
            }
        }
        if (last == null || isFinishing()) {
            return;
        }
        int top = rowsScroll.getScrollY();
        int need = last.getBottom() + dp(16) - (top + rowsScroll.getHeight());
        int room = row.getTop() - dp(12) - top;
        int by = Math.min(need, room);
        if (by > 0) {
            rowsScroll.smoothScrollBy(0, by);
        }
    }

    /** What the row you are on does, at the foot of the screen (where there is no room for the pane). */
    private void showHelp(CharSequence text) {
        if (rowHelp == null || paneShown || TextUtils.equals(text, helpShown)) {
            return;
        }
        helpShown = text;
        rowHelp.animate().cancel();
        if (TextUtils.isEmpty(text)) {
            rowHelp.animate().alpha(0f).setDuration(120).start();
            return;
        }
        rowHelp.setText(text);
        if (PocketPrefs.animationsEnabled(this)) {
            rowHelp.setAlpha(0f);
            rowHelp.setTranslationY(dp(5));
            rowHelp.animate().alpha(1f).translationY(0f).setDuration(220)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        }
        else {
            rowHelp.setAlpha(1f);
        }
    }

    /** A row on a card: clear, so the card and the light that follows focus show through. */
    private android.graphics.drawable.Drawable rowInCard() {
        float radius = skin.corner(12) * getResources().getDisplayMetrics().density;
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, new android.graphics.drawable.ColorDrawable(0));
        states.addState(new int[]{android.R.attr.state_pressed}, tint(0x1FFFFFFF, radius));
        states.addState(new int[]{android.R.attr.state_selected}, tint(0x12FFFFFF, radius));
        states.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        states.setExitFadeDuration(200);
        return states;
    }

    private static android.graphics.drawable.Drawable tint(int color, float radius) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(radius);
        g.setColor(color);
        return g;
    }

    /** One line typed with the controller's keyboard into a setting (then, maybe, the next). */
    private void askText(int title, int help, final String key, boolean secret, final Runnable then) {
        com.limelight.pocket.ui.TextPrompt.show(this, getString(title), getString(help),
                secret ? "" : prefs().getString(key, ""), "", secret, text -> {
                    prefs().edit().putString(key, text).apply();
                    refreshRows();
                    if (then != null) {
                        getWindow().getDecorView().postDelayed(then, 250);
                    }
                });
    }

    /** The connection check: the Wi-Fi, each PC's replies, advice, and a bit rate to use. */
    private void connectionCheck() {
        java.util.List<com.limelight.pocket.ui.StreamMenuView.Item> wait = new java.util.ArrayList<>();
        wait.add(com.limelight.pocket.ui.StreamMenuView.Item.note(getString(R.string.pocket_cc_checking)));
        PocketSounds.play(this, PocketSounds.OPEN);
        showConsolePanel(getString(R.string.pocket_cc_title), null, null, wait);
        CancellationSignal read = panelRead = new CancellationSignal();
        ConnectionCheck.run(this, ConnectionCheck.savedComputers(this), read, r -> {
            if (isFinishing() || !isConsolePanelShowing()) {
                return;
            }
            java.util.List<com.limelight.pocket.ui.StreamMenuView.Item> items = new java.util.ArrayList<>();
            String link;
            if (r.usb) {
                link = getString(R.string.pocket_cc_link_usb);
            }
            else if (r.wifi) {
                String band = r.bandGhz10 == 60 ? "6 GHz" : r.bandGhz10 == 50 ? "5 GHz" : r.bandGhz10 == 24 ? "2.4 GHz" : "Wi-Fi";
                link = getString(R.string.pocket_cc_link_wifi, band, r.signal, r.linkMbps);
            }
            else {
                link = getString(R.string.pocket_cc_link_none);
            }
            items.add(com.limelight.pocket.ui.StreamMenuView.Item.note(link));
            for (ConnectionCheck.Pc pc : r.pcs) {
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.note(pc.avgMs < 0
                        ? getString(R.string.pocket_cc_pc_none, pc.name)
                        : getString(R.string.pocket_cc_pc_line, pc.name, pc.avgMs, pc.jitterMs, pc.lost, pc.tries)));
            }
            for (String a : r.advice) {
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.note("•  " + a));
            }
            items.add(com.limelight.pocket.ui.StreamMenuView.Item.note(getString(R.string.horizon_link_limit)));
            int thermal = -1;
            boolean saver = false;
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
            try {
                if (pm != null) {
                    saver = pm.isPowerSaveMode();
                    if (Build.VERSION.SDK_INT >= 29) { thermal = pm.getCurrentThermalStatus(); }
                }
            } catch (RuntimeException ignored) {}
            final int mbps = com.limelight.pocket.streaming.HorizonLinkPolicy.limitForThermal(
                    r.suggestedMbps, thermal, saver);
            if (mbps > 0) {
                final String resolution = com.limelight.pocket.streaming.HorizonLinkPolicy.suggestedResolution(mbps);
                final int fps = com.limelight.pocket.streaming.HorizonLinkPolicy.suggestedFps(mbps);
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.confirm(
                        getString(R.string.horizon_link_apply, resolution, fps, mbps), () -> {
                            // Network type alone does not prove USB bridge routing. Set only
                            // the ordinary stream bitrate; preserve the separate USB bitrate.
                            prefs().edit().putString("list_resolution", resolution)
                                    .putString("list_fps", Integer.toString(fps))
                                    .putInt("seekbar_bitrate_kbps", mbps * 1000)
                                    .putString(PocketPrefs.KEY_PRESET, PocketSetup.PRESET_CUSTOM).apply();
                            PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                            hideConsolePanel();
                            refreshRows();
                            Toast.makeText(this, R.string.horizon_link_applied, Toast.LENGTH_SHORT).show();
                        }).withIcon("SPEED"));
            } else {
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.note(getString(R.string.horizon_link_no_profile)));
            }
            items.add(com.limelight.pocket.ui.StreamMenuView.Item.action(getString(R.string.pocket_cc_again),
                    () -> {
                        hideConsolePanel();
                        connectionCheck();
                    }).withIcon("RESTART"));
            hideConsolePanel();
            showConsolePanel(getString(R.string.pocket_cc_title), null, null, items);
        });
    }

    /** What Pocket Nexus keeps on the handheld, how big, and what can go. */
    private void storage() {
        java.util.List<com.limelight.pocket.ui.StreamMenuView.Item> wait = new java.util.ArrayList<>();
        wait.add(com.limelight.pocket.ui.StreamMenuView.Item.note(getString(R.string.pocket_store_counting)));
        showConsolePanel(getString(R.string.pocket_store_title), null, null, wait);
        CancellationSignal read = panelRead = new CancellationSignal();
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            final java.io.File files = app.getFilesDir();
            final long art = size(read, new java.io.File(files, "pocket_art"));
            final long info = size(read, new java.io.File(files, "pocket_info"));
            final long cache = size(read, app.getCacheDir()) + size(read, app.getExternalCacheDir());
            long web = 0;
            java.io.File data = files.getParentFile();
            java.io.File[] all = data != null ? data.listFiles() : null;
            if (all != null) {
                for (java.io.File f : all) {
                    if (f.getName().startsWith("app_webview")) {
                        web += size(read, f);
                    }
                }
            }
            final long everything = size(read, data) + size(read, app.getExternalCacheDir()) + size(read, app.getExternalFilesDir(null));
            final long webTotal = web;
            runOnUiThread(() -> {
                if (read.isCanceled() || isFinishing() || !isConsolePanelShowing()) {
                    return;
                }
                java.util.List<com.limelight.pocket.ui.StreamMenuView.Item> items = new java.util.ArrayList<>();
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.note(getString(R.string.pocket_store_line_art, fmt(art))));
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.note(getString(R.string.pocket_store_line_info, fmt(info))));
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.note(getString(R.string.pocket_store_line_web, fmt(webTotal))));
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.note(getString(R.string.pocket_store_line_cache, fmt(cache))));
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.action(getString(R.string.pocket_store_clear_cache, fmt(cache)), () -> {
                    deleteInside(app.getCacheDir());
                    deleteInside(app.getExternalCacheDir());
                    PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                    hideConsolePanel();
                    Toast.makeText(this, R.string.pocket_store_cleared, Toast.LENGTH_SHORT).show();
                }).withIcon("TRASH"));
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.action(getString(R.string.pocket_store_clear_info, fmt(info)), () -> {
                    deleteInside(new java.io.File(app.getFilesDir(), "pocket_info"));
                    PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                    hideConsolePanel();
                    Toast.makeText(this, R.string.pocket_store_cleared, Toast.LENGTH_SHORT).show();
                }).withIcon("TRASH"));
                showConsolePanel(getString(R.string.pocket_store_title),
                        getString(R.string.pocket_store_total, fmt(everything)), null, items);
            });
        }, "pocket-storage").start();
    }

    private String fmt(long bytes) {
        return android.text.format.Formatter.formatShortFileSize(this, bytes);
    }

    private static long size(CancellationSignal read, java.io.File f) {
        if (read.isCanceled() || f == null || !f.exists()) {
            return 0;
        }
        if (f.isFile()) {
            return f.length();
        }
        long sum = 0;
        java.io.File[] kids = f.listFiles();
        if (kids != null) {
            for (java.io.File k : kids) {
                if (read.isCanceled()) break;
                sum += size(read, k);
            }
        }
        return sum;
    }

    private static void deleteInside(java.io.File dir) {
        java.io.File[] kids = dir != null ? dir.listFiles() : null;
        if (kids == null) {
            return;
        }
        for (java.io.File k : kids) {
            if (k.isDirectory()) {
                deleteInside(k);
            }
            //noinspection ResultOfMethodCallIgnored
            k.delete();
        }
    }

    /** Looks for a newer build; shows what changed and offers to install it. */
    private void checkUpdate() {
        if (updateStatus != null && updateStatus.endsWith("%")) {
            return; // downloading
        }
        updateStatus = getString(R.string.pocket_upd_checking);
        refreshRows();
        Updater.check(this, (r, error) -> {
            updateStatus = null;
            refreshRows();
            if (isFinishing()) {
                return;
            }
            java.util.List<com.limelight.pocket.ui.StreamMenuView.Item> items = new java.util.ArrayList<>();
            if (r == null) {
                PocketSounds.play(this, error != null ? PocketSounds.ERROR : PocketSounds.TOGGLE_ON);
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.note(error != null
                        ? getString(R.string.pocket_upd_error, error) : getString(R.string.pocket_upd_newest)));
                showConsolePanel(getString(R.string.pocket_upd_header), null, null, items);
                return;
            }
            PocketSounds.play(this, PocketSounds.OPEN);
            final Updater.Release rel = r;
            items.add(com.limelight.pocket.ui.StreamMenuView.Item.action(getString(R.string.pocket_upd_install,
                    android.text.format.Formatter.formatShortFileSize(this, rel.size)), () -> {
                hideConsolePanel();
                download(rel);
            }).withIcon("RESTART"));
            if (rel.changes.isEmpty()) {
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.note(getString(R.string.pocket_upd_no_list)));
            }
            for (int i = 0; i < rel.changes.size() && i < 14; i++) {
                items.add(com.limelight.pocket.ui.StreamMenuView.Item.note("•  " + rel.changes.get(i)));
            }
            showConsolePanel(getString(R.string.pocket_upd_ready), getString(R.string.pocket_upd_from_to,
                    Updater.current(), rel.sha), null, items);
        });
    }

    private void download(Updater.Release rel) {
        updateStatus = "0%";
        refreshRows();
        Updater.download(this, rel, new Updater.Progress() {
            @Override
            public void onProgress(int percent) {
                updateStatus = getString(R.string.pocket_upd_downloading) + " " + percent + "%";
                if (!isFinishing()) {
                    refreshRows();
                }
            }

            @Override
            public void onDone(java.io.File apk, String error) {
                updateStatus = null;
                if (isFinishing()) {
                    return;
                }
                refreshRows();
                if (apk == null) {
                    PocketSounds.play(QuickSettingsActivity.this, PocketSounds.ERROR);
                    Toast.makeText(QuickSettingsActivity.this, getString(R.string.pocket_upd_error, error), Toast.LENGTH_LONG).show();
                    return;
                }
                PocketSounds.play(QuickSettingsActivity.this, PocketSounds.TOGGLE_ON);
                Updater.install(QuickSettingsActivity.this, apk);
            }
        });
    }

    /** Settings the rows above already show (in their own way): not shown twice. */
    private static final java.util.Set<String> COVERED = new java.util.HashSet<>(java.util.Arrays.asList(
            "list_resolution", "list_fps", "seekbar_bitrate_kbps", "frame_pacing", "checkbox_enable_hdr",
            "checkbox_use_virtual_display", "checkbox_ultra_low_latency", "checkbox_enable_perf_overlay",
            "checkbox_enable_perf_overlay_lite", "checkbox_enable_rumble", "checkbox_flip_face_buttons",
            "checkbox_gamepad_motion_fallback", "checkbox_mouse_emulation", "checkbox_vibrate_fallback",
            "seekbar_deadzone", "video_format", "pref_low_latency_frame_balance", "checkbox_enable_audiofx",
            "list_audio_config", "checkbox_host_audio"));

    /** One setting of the full settings screen, as a row here. */
    private void addOne(String key) {
        for (AdvancedPrefs.Category cat : AdvancedPrefs.load(this)) {
            for (AdvancedPrefs.Item it : cat.items) {
                if (key.equals(it.key)) {
                    addAdvancedRow(it);
                    return;
                }
            }
        }
    }

    /**
     * Every setting of these groups of the full settings screen, as rows here (each group under
     * its own title): switches, choices, sliders as steps, text to type.
     */
    private void addAdvanced(String... groups) {
        java.util.List<AdvancedPrefs.Category> all = AdvancedPrefs.load(this);
        for (String g : groups) {
            for (AdvancedPrefs.Category cat : all) {
                if (!cat.is(g)) {
                    continue;
                }
                boolean headed = false;
                for (final AdvancedPrefs.Item it : cat.items) {
                    if (COVERED.contains(it.key)) {
                        continue;
                    }
                    if (!headed) {
                        addHeaderText(cat.title != null ? cat.title : g);
                        headed = true;
                    }
                    addAdvancedRow(it);
                }
            }
        }
    }

    private void addAdvancedRow(final AdvancedPrefs.Item it) {
        final SharedPreferences p = prefs();
        switch (it.type) {
            case AdvancedPrefs.CHECK:
                addToggle(it.title, it.summary,
                        () -> p.getBoolean(it.key, Boolean.parseBoolean(it.def)),
                        value -> p.edit().putBoolean(it.key, value).apply());
                break;
            case AdvancedPrefs.LIST:
                addChoice(it.title, it.summary, it.entries,
                        () -> {
                            String v = p.getString(it.key, it.def);
                            return v == null ? -1 : java.util.Arrays.asList(it.values).indexOf(v);
                        },
                        index -> p.edit().putString(it.key, it.values[index]).apply(), null);
                break;
            case AdvancedPrefs.SEEK: {
                int count = (it.max - it.min) / it.step + 1;
                int stride = count > 41 ? (int) Math.ceil(count / 40.0) * it.step : it.step;
                final java.util.List<Integer> steps = new java.util.ArrayList<>();
                for (int v = it.min; v <= it.max; v += stride) {
                    steps.add(v);
                }
                if (steps.get(steps.size() - 1) != it.max) {
                    steps.add(it.max);
                }
                String[] labels = new String[steps.size()];
                for (int i = 0; i < labels.length; i++) {
                    int v = steps.get(i);
                    String n = it.divisor > 1 ? trimNumber(v / (float) it.divisor) : String.valueOf(v);
                    labels[i] = it.suffix != null && !it.suffix.isEmpty() ? n + " " + it.suffix.trim() : n;
                }
                int def;
                try {
                    def = it.def != null ? Integer.parseInt(it.def.trim()) : it.min;
                } catch (NumberFormatException e) {
                    def = it.min;
                }
                final int fallback = def;
                addChoice(it.title, it.summary, labels,
                        () -> {
                            int v;
                            try {
                                v = p.getInt(it.key, fallback);
                            } catch (ClassCastException e) {
                                v = fallback;
                            }
                            int best = 0;
                            for (int i = 1; i < steps.size(); i++) {
                                if (Math.abs(steps.get(i) - v) < Math.abs(steps.get(best) - v)) {
                                    best = i;
                                }
                            }
                            return best;
                        },
                        index -> p.edit().putInt(it.key, steps.get(index)).apply(), null);
                break;
            }
            case AdvancedPrefs.EDIT:
                addAction(it.title, it.summary,
                        () -> {
                            String v = p.getString(it.key, it.def);
                            return v != null ? v : "";
                        },
                        () -> com.limelight.pocket.ui.TextPrompt.show(this, it.title, it.summary,
                                p.getString(it.key, it.def), "", text -> {
                                    p.edit().putString(it.key, text).apply();
                                    refreshRows();
                                }));
                break;
            default:
                break;
        }
    }

    private static String trimNumber(float f) {
        String s = String.format(java.util.Locale.US, "%.2f", f);
        while (s.contains(".") && (s.endsWith("0") || s.endsWith("."))) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    /** A section title from text (the full screen's own group names). */
    private void addHeaderText(String text) {
        TextView header = new TextView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = rowsContainer.getChildCount() == 0 ? dp(1) : dp(19);
        lp.bottomMargin = dp(10);
        header.setLayoutParams(lp);
        header.setPaddingRelative(dp(14), 0, dp(14), 0);
        header.setText(text);
        header.setAllCaps(true);
        header.setLetterSpacing(0.14f);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        header.setTypeface(PocketFonts.semibold());
        header.setTextColor(0x99FFFFFF);
        rowsContainer.addView(header);
        section = text;
        sectionIcon = "SLIDERS";
    }

    private void addHeader(int text) {
        addHeaderText(getString(text));
    }

    /** A row with its icon and its title; what it can do is added by whoever asked for it. */
    private Row newRow(String title, String subtitle) {
        LinearLayout row = new LinearLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(RowCards.PAD_DP + 1));
        lp.setMarginEnd(dp(RowCards.PAD_DP + 1));
        row.setLayoutParams(lp);
        row.setTag(ROW_TAG);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(44));
        row.setPaddingRelative(dp(9), dp(4), dp(9), dp(4));
        row.setFocusable(true);
        row.setClickable(true);

        // Every row with its icon, on a small tile
        String iconName = nextIcon != null ? nextIcon : iconFor(title);
        nextIcon = null;
        if (iconName == null) {
            iconName = sectionIcon;
        }
        IconTile tile = new IconTile(this, skin, iconName, false);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(29), dp(29));
        iconLp.setMarginEnd(dp(12));
        row.addView(tile, iconLp);

        // What a row is for is said once, beside the rows, for the row you are on
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        name.setTypeface(PocketFonts.medium());
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setDuplicateParentStateEnabled(true);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Row r = new Row(row, title, subtitle, iconName, tile, name);
        row.setOnFocusChangeListener((v, hasFocus) -> {
            r.lit(hasFocus, true);
            if (hasFocus) {
                PocketUi.tick(this);
                touched(null);
                on(r);
            }
        });
        row.setOnKeyListener((v, keyCode, event) -> {
            // Back to its category (not to whichever is nearest: that one would open)
            if (keyCode != sideKey(v, false)) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                tabs.get(currentTab).requestFocus();
            }
            return true;
        });
        row.setOnTouchListener((v, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                // The first touch on a value shows what it can be; it changes there, or on the next
                lookOnly = paneShown && r.kind == KIND_VALUE && current != r;
                touched(r);
                on(r);
            }
            return false;
        });
        rows.put(row, r);
        rowsContainer.addView(row);
        return r;
    }

    /** The D-pad key that goes toward the rows' end (forward) or their start, right-to-left or not. */
    private static int sideKey(View v, boolean forward) {
        boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        return forward != rtl ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
    }

    private TextView valueText(boolean quiet) {
        TextView value = new TextView(this);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        value.setTypeface(PocketFonts.medium());
        value.setDuplicateParentStateEnabled(true);
        value.setGravity(Gravity.CENTER);
        value.setSingleLine(true);
        value.setEllipsize(TextUtils.TruncateAt.END);
        value.setMaxWidth(dp(paneShown ? 150 : quiet ? 260 : 200));
        return value;
    }

    private ImageView chevron(int res, int sizeDp) {
        ImageView chev = new ImageView(this);
        chev.setImageResource(res);
        chev.setDuplicateParentStateEnabled(true);
        // An 18 dp arrow, inside a touch target large enough to tap where it is one (WCAG 2.2)
        chev.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = dp((sizeDp - 18) / 2f);
        chev.setPadding(pad, pad, pad, pad);
        chev.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return chev;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private boolean step(View row, int keyCode, KeyEvent event, StepHandler step) {
        if (keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) {
            return false;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int dir = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
            step.step(row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -dir : dir);
        }
        return true;
    }

    private interface StepHandler { void step(int direction); }

    /** A 0-100% level. LEFT/RIGHT move it in steps of 5 (hold to sweep), touch drags it. */
    private Row addSlider(String title, String subtitle, final String key, final int previewCategory) {
        final Row r = newRow(title, subtitle);
        r.kind = KIND_VALUE;
        r.slider = new PocketSlider(this);
        r.slider.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams sliderLp = new LinearLayout.LayoutParams(dp(paneShown ? 112 : 150), dp(30));
        sliderLp.setMarginStart(dp(10));
        r.view.addView(r.slider, sliderLp);
        r.value = valueText(false);
        r.value.setMinWidth(dp(44));
        r.value.setGravity(Gravity.END);
        r.view.addView(r.value);

        final long[] lastPreview = {0};
        final Runnable preview = () -> {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastPreview[0] > (previewCategory == PocketSounds.CATEGORY_BOOT ? 600 : 120)) {
                lastPreview[0] = now;
                PocketSounds.preview(this, previewCategory);
            }
        };
        r.says = () -> PocketPrefs.soundVolume(this, key) + "%";
        final Runnable refresh = () -> {
            r.slider.setValue(PocketPrefs.soundVolume(this, key), false);
            r.value.setText(r.says.get());
        };
        refresh.run();
        rowRefreshers.add(refresh);

        final IndexSetter set = level -> {
            prefs().edit().putInt(key, level).apply();
            r.slider.setValue(level, true);
            r.value.setText(r.says.get());
            preview.run();
            if (current == r) {
                showDetails();
            }
        };
        r.slider.setListener(level -> {
            if (current != r) {
                touched(r);
                on(r);
            }
            set.set(level);
        });
        r.view.setOnKeyListener((v, keyCode, event) -> step(v, keyCode, event, direction ->
                set.set(Math.max(0, Math.min(100, PocketPrefs.soundVolume(this, key) + direction * 5)))));
        r.view.setOnClickListener(v -> {
            lookOnly = false;
            lastPreview[0] = 0;
            preview.run();
        });
        final String[] levels = new String[21];
        for (int i = 0; i < levels.length; i++) {
            levels[i] = (i * 5) + "%";
        }
        r.fill = page -> {
            page.choices = levels;
            page.current = Math.round(PocketPrefs.soundVolume(this, key) / 5f);
            page.pick = index -> set.set(index * 5);
        };
        r.wear();
        return r;
    }

    /** A value picked from a list; LEFT/RIGHT step through it, A steps forward. */
    private Row addChoice(String title, String subtitle, final String[] labels,
                          final IndexGetter getter, final IndexSetter setter, final String unknownLabel) {
        final Row r = newRow(title, subtitle);
        r.kind = KIND_VALUE;
        int arrow = paneShown ? ARROW_DP : 32;
        r.left = chevron(R.drawable.ic_chevron_left, arrow);
        r.value = valueText(false);
        r.right = chevron(R.drawable.ic_chevron_right, arrow);
        r.group = new LinearLayout(this);
        r.group.setOrientation(LinearLayout.HORIZONTAL);
        r.group.setGravity(Gravity.CENTER_VERTICAL);
        r.group.setDuplicateParentStateEnabled(true);
        r.group.addView(r.left);
        r.group.addView(r.value);
        r.group.addView(r.right);
        r.view.addView(r.group);

        final String unknown = unknownLabel != null ? unknownLabel : "\u2014";
        r.says = () -> {
            int index = getter.get();
            return index >= 0 && index < labels.length ? labels[index] : unknown;
        };
        final Runnable refresh = () -> {
            r.value.setText(r.says.get());
            r.view.setContentDescription(title + ", " + r.value.getText());
        };
        refresh.run();
        rowRefreshers.add(refresh);

        // direction 0: picked beside the rows, not stepped to
        final StepPicker put = (index, direction) -> {
            setter.set(index);
            applyRules();
            // The new value slides in from the side you pressed, and that arrow gives a tap
            boolean rtl = r.view.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            com.limelight.pocket.ui.PocketMotion.swapText(r.value, r.says.get(), rtl ? -direction : direction);
            r.view.setContentDescription(title + ", " + r.says.get());
            if (direction != 0) {
                com.limelight.pocket.ui.PocketMotion.pop(direction > 0 ? r.right : r.left, 0.7f);
            }
            PocketUi.tick(this);
            if (current == r) {
                showDetails();
            }
        };
        final StepHandler step = direction -> {
            int index = getter.get();
            put.put(index < 0 ? (direction > 0 ? 0 : labels.length - 1)
                    : (index + direction + labels.length) % labels.length, direction);
        };
        r.view.setOnKeyListener((v, keyCode, event) -> step(v, keyCode, event, step));
        r.view.setOnClickListener(v -> {
            if (lookOnly) {
                lookOnly = false;
                com.limelight.pocket.ui.PocketMotion.pop(details, 0.985f);
                return;
            }
            step.step(1);
        });
        if (!paneShown) {
            r.left.setContentDescription(getString(R.string.horizon_a11y_choice_previous, title));
            r.right.setContentDescription(getString(R.string.horizon_a11y_choice_next, title));
            r.left.setOnClickListener(v -> step.step(-1));
            r.right.setOnClickListener(v -> step.step(1));
        }
        r.fill = page -> {
            page.choices = labels;
            page.current = getter.get();
            page.other = unknown;
            page.pick = index -> put.put(index, 0);
        };
        r.wear();
        r.lit(false, false);
        return r;
    }

    private interface StepPicker { void put(int index, int direction); }

    /** On/off. A toggles. */
    private Row addToggle(String title, String subtitle, final BoolGetter getter, final BoolSetter setter) {
        final Row r = newRow(title, subtitle);
        r.kind = KIND_SWITCH;
        r.toggle = new SkinSwitch(this, skin);
        LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(dp(38), dp(23));
        toggleLp.setMarginStart(dp(10));
        toggleLp.setMarginEnd(dp(3));
        r.view.addView(r.toggle, toggleLp);

        final boolean animated = PocketPrefs.animationsEnabled(this);
        r.says = () -> getString(getter.get() ? R.string.pocket_on : R.string.pocket_off);
        final Runnable refresh = () -> {
            r.toggle.setOn(getter.get(), animated);
            r.view.setContentDescription(title + ", " + r.says.get());
        };
        refresh.run();
        rowRefreshers.add(refresh);

        final BoolSetter put = on -> {
            setter.set(on);
            refresh.run();
            applyRules();
            PocketSounds.play(this, on ? PocketSounds.TOGGLE_ON : PocketSounds.TOGGLE_OFF);
            if (current == r) {
                showDetails();
            }
        };
        r.view.setOnClickListener(v -> put.set(!getter.get()));
        final String[] both = {getString(R.string.pocket_on), getString(R.string.pocket_off)};
        r.fill = page -> {
            page.choices = both;
            page.current = getter.get() ? 0 : 1;
            page.pick = index -> put.set(index == 0);
        };
        r.wear();
        return r;
    }

    /** Opens something. A runs the action. */
    private Row addAction(String title, String subtitle, final TextGetter value, final Runnable action) {
        final Row r = newRow(title, subtitle);
        final int word = nextPress != 0 ? nextPress : R.string.pocket_det_open;
        nextPress = 0;
        if (value != null) {
            r.says = value;
            r.quiet = true;
            r.value = valueText(true);
            r.value.setPaddingRelative(dp(10), 0, dp(action != null ? 4 : 3), 0);
            r.view.addView(r.value);
            Runnable refresh = () -> r.value.setText(value.get());
            refresh.run();
            rowRefreshers.add(refresh);
        }
        if (action != null) {
            r.kind = KIND_OPENS;
            r.chevron = chevron(R.drawable.ic_chevron_right, ARROW_DP);
            r.view.addView(r.chevron);
            r.opens(word, action);
        }
        r.fill = page -> page.value = value != null ? value.get() : null;
        r.wear();
        return r;
    }

    private static int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(value)) {
                return i;
            }
        }
        return -1;
    }

    // ---- Hotkey capture -----------------------------------------------------------------

    private void startCapture(int target) {
        captureTarget = target;
        capturingHotkey = true;
        // Home never reaches apps directly; the accessibility service hands it to us while capturing
        KeyboardAccessibilityService.startKeyTest(serviceCapture);
        TextView title = findViewById(R.id.pocketCaptureTitle);
        TextView sub = findViewById(R.id.pocketCaptureSub);
        if (title != null && sub != null) {
            switch (target) {
                case CAPTURE_BACK:
                    title.setText(R.string.pocket_capture_back_title);
                    sub.setText(R.string.pocket_capture_back_sub);
                    break;
                case CAPTURE_HOME:
                    title.setText(R.string.pocket_capture_home_title);
                    sub.setText(isAccessibilityServiceEnabled(this) ? R.string.pocket_capture_home_sub
                            : R.string.pocket_capture_home_sub_noservice);
                    break;
                default:
                    title.setText(R.string.pocket_capture_title);
                    sub.setText(R.string.pocket_capture_sub);
                    break;
            }
        }
        ViewGroup overlay = findViewById(R.id.pocketCaptureOverlay);
        // (The screen behind it is blurred while it asks)
        overlay.getChildAt(0).setBackground(skin.panelFace(this, 24,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S, true));
        ViewGroup hints = findViewById(R.id.pocketCaptureHints);
        fillHintBar(this, hints, hintB(this, R.string.pocket_hint_cancel),
                hintX(this, target == CAPTURE_MENU || target == CAPTURE_M2 ? R.string.pocket_hint_clear : R.string.pocket_hint_reset_auto));
        overlay.setAlpha(0f);
        overlay.setVisibility(View.VISIBLE);
        overlay.animate().alpha(1f).setDuration(200).start();
        PocketUi.setBackdropBlur(findViewById(R.id.pocketMain), true);
    }

    private void endHotkeyCapture() {
        capturingHotkey = false;
        KeyboardAccessibilityService.stopKeyTest(serviceCapture);
        PocketUi.setBackdropBlur(findViewById(R.id.pocketMain), false);
        View overlay = findViewById(R.id.pocketCaptureOverlay);
        overlay.animate().alpha(0f).setDuration(180).withEndAction(() -> overlay.setVisibility(View.GONE)).start();
        refreshRows();
    }

    private void handleCaptureKey(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() != 0) {
            return;
        }
        // The accessibility service and the window can both hand us the same press
        if (event.getEventTime() == lastCaptureEventTime && event.getKeyCode() == lastCaptureKeyCode) {
            return;
        }
        lastCaptureEventTime = event.getEventTime();
        lastCaptureKeyCode = event.getKeyCode();
        int keyCode = event.getKeyCode();
        // Whatever happens below, the release of this key belongs to the capture
        swallowKeyUp = keyCode;
        if (captureTarget == CAPTURE_BACK || captureTarget == CAPTURE_HOME) {
            String prefKey = captureTarget == CAPTURE_BACK ? PocketPrefs.KEY_BACK_KEY : PocketPrefs.KEY_HOME_KEY;
            switch (keyCode) {
                case KeyEvent.KEYCODE_BUTTON_B:
                case KeyEvent.KEYCODE_ESCAPE:
                    endHotkeyCapture();
                    return;
                case KeyEvent.KEYCODE_BUTTON_X:
                    PocketPrefs.resetButtonKey(this, prefKey);
                    Toast.makeText(this, R.string.pocket_key_reset_done, Toast.LENGTH_SHORT).show();
                    endHotkeyCapture();
                    return;
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_BUTTON_Y:
                case KeyEvent.KEYCODE_VOLUME_UP:
                case KeyEvent.KEYCODE_VOLUME_DOWN:
                case KeyEvent.KEYCODE_POWER:
                    Toast.makeText(this, R.string.pocket_hotkey_reserved, Toast.LENGTH_SHORT).show();
                    return;
            }
            if (captureTarget == CAPTURE_BACK && HorizonBackKey.encode(event) == null) {
                Toast.makeText(this, R.string.horizon_back_key_reserved, Toast.LENGTH_SHORT).show();
                return;
            }
            PocketPrefs.setButtonKey(this, prefKey, event);
            PocketSounds.play(this, PocketSounds.SELECT);
            Toast.makeText(this, getString(R.string.pocket_hotkey_assigned,
                    PocketPrefs.describeHotkey(PocketPrefs.encodeKey(event))), Toast.LENGTH_SHORT).show();
            endHotkeyCapture();
            return;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_ESCAPE:
                endHotkeyCapture();
                return;
            case KeyEvent.KEYCODE_BUTTON_X:
                if (captureTarget == CAPTURE_M2) {
                    PocketPrefs.clearM2Hotkey(this);
                }
                else {
                    PocketPrefs.clearMenuHotkey(this);
                }
                Toast.makeText(this, R.string.pocket_hotkey_cleared, Toast.LENGTH_SHORT).show();
                endHotkeyCapture();
                return;
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_BUTTON_Y:
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_POWER:
                Toast.makeText(this, R.string.pocket_hotkey_reserved, Toast.LENGTH_SHORT).show();
                return;
        }
        String name;
        if (captureTarget == CAPTURE_M2) {
            PocketPrefs.setM2Hotkey(this, event);
            name = PocketPrefs.describeHotkey(PocketPrefs.getM2Hotkey(this));
        }
        else {
            PocketPrefs.setMenuHotkey(this, event);
            name = PocketPrefs.describeHotkey(PocketPrefs.getMenuHotkey(this));
        }
        Toast.makeText(this, getString(R.string.pocket_hotkey_assigned, name), Toast.LENGTH_SHORT).show();
        endHotkeyCapture();
    }

    // ---- Home-as-Guide (accessibility) ----------------------------------------------------

    public static boolean isAccessibilityServiceEnabled(Context context) {
        String enabled = Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) {
            return false;
        }
        String ours = new ComponentName(context, KeyboardAccessibilityService.class).flattenToString();
        String oursShort = new ComponentName(context, KeyboardAccessibilityService.class).flattenToShortString();
        for (String part : enabled.split(":")) {
            if (part.equalsIgnoreCase(ours) || part.equalsIgnoreCase(oursShort)) {
                return true;
            }
        }
        return false;
    }

    private void showAccessibilityPrompt() {
        com.limelight.pocket.ConsoleActivity.showImmersive(new AlertDialog.Builder(this)
                .setTitle(R.string.pocket_a11y_title)
                .setMessage(R.string.pocket_a11y_message)
                .setPositiveButton(R.string.pocket_a11y_open, (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (RuntimeException ignored) {
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create());
    }

    // ---- USB help -------------------------------------------------------------------------

    public static void showUsbHelp(Activity activity) {
        com.limelight.pocket.ConsoleActivity.showImmersive(new AlertDialog.Builder(activity)
                .setTitle(R.string.pocket_usb_help_title)
                .setMessage(R.string.pocket_usb_help_body)
                .setPositiveButton(android.R.string.ok, null)
                .create());
    }
}
