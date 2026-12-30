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

import androidx.core.content.ContextCompat;

import com.limelight.BuildConfig;
import com.limelight.KeyboardAccessibilityService;
import com.limelight.ProfilesActivity;
import com.limelight.R;
import com.limelight.preferences.AddComputerManually;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.StreamSettings;
import com.limelight.pocket.ui.PocketUi;
import com.limelight.pocket.ui.StreamMenuView;

import java.util.ArrayList;
import java.util.List;

/**
 * The console settings screen: the handful of options people actually change, laid out for a
 * controller (tabs on L1/R1, rows on the D-pad, values on left/right). Everything else lives in
 * the full Artemis settings, one row away under "Advanced".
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

    // The stream, the controls, the connection, the look, the library, the system
    private static final int TAB_STREAM = 0;
    private static final int TAB_CONTROLS = 1;
    private static final int TAB_CONNECTION = 2;
    private static final int TAB_LOOK = 3;
    private static final int TAB_LIBRARY = 4;
    private static final int TAB_SYSTEM = 5;

    private static final int[] BITRATES_MBPS = {5, 10, 15, 20, 25, 30, 40, 50, 60, 80, 100, 120, 150};
    private static final int[] DEADZONES = {0, 2, 3, 4, 5, 6, 8, 10, 15, 20};
    private static final int[] MOUSE_SPEEDS = PreferenceConfiguration.MOUSE_EMULATION_SPEEDS;

    private final List<TextView> tabs = new ArrayList<>();
    private final List<Runnable> rowRefreshers = new ArrayList<>();
    private View panelReturnFocus;
    private boolean movingFocus;
    private CancellationSignal panelRead;
    private LinearLayout rowsContainer;
    private ScrollView rowsScroll;
    private int currentTab = TAB_STREAM;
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

        rowsContainer = findViewById(R.id.pocketRows);
        rowsScroll = findViewById(R.id.pocketRowsScroll);
        rowHelp = findViewById(R.id.pocketRowHelp);
        // Each section's rows on a card, under the light that follows focus
        rowsContainer.setBackground(new RowCards(rowsContainer));

        LinearLayout tabBar = findViewById(R.id.pocketTabs);
        int[] tabNames = {R.string.pocket_tab_stream, R.string.pocket_tab_controls_all, R.string.pocket_tab_connection,
                R.string.pocket_s2_tab_look, R.string.pocket_tab_library, R.string.pocket_tab_system};
        String[] tabIcons = {"PLAY", "GAMEPAD", "WIFI", "PALETTE", "LIST", "GEAR"};
        for (int i = 0; i < tabNames.length; i++) {
            final int index = i;
            TextView tab = new TextView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
            lp.bottomMargin = dp(4);
            tab.setLayoutParams(lp);
            tab.setGravity(Gravity.CENTER_VERTICAL);
            tab.setPaddingRelative(dp(14), 0, dp(10), 0);
            tab.setText(tabNames[i]);
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            // Each tab with its icon, like a console's settings
            android.graphics.drawable.Drawable icon = com.limelight.pocket.ui.PocketIcons.drawable(tabIcons[i], dp(15), 0xD9FFFFFF);
            if (icon != null) {
                icon.setBounds(0, 0, dp(15), dp(15));
                tab.setCompoundDrawablesRelative(icon, null, null, null);
                tab.setCompoundDrawablePadding(dp(10));
            }
            tab.setTypeface(com.limelight.pocket.ui.PocketFonts.medium());
            tab.setTextColor(ContextCompat.getColorStateList(this, R.color.pocket_tab_text));
            tab.setBackground(com.limelight.pocket.ui.PocketTheme.tabGlide(this));
            tab.setFocusable(true);
            tab.setClickable(true);
            tab.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    PocketUi.tick(this);
                    showHelp(null);
                }
                if (hasFocus && !movingFocus && currentTab != index) {
                    selectTab(index, true);
                }
            });
            tab.setOnClickListener(v -> {
                // The tab is already laid out. Give it focus before removing the
                // old rows, so Android cannot restore the first (Look) tab while
                // the new row subtree still has no measured focus targets.
                focusInSelectedTab(v);
                selectTab(index, false);
                rowsContainer.post(() -> {
                    if (currentTab == index && getCurrentFocus() == v
                            && !isFinishing() && !isConsolePanelShowing()) focusFirstRow();
                });
            });
            tabBar.addView(tab);
            tabs.add(tab);
        }

        setHints(hintA(this, R.string.pocket_hint_select),
                hintB(this, R.string.pocket_hint_back),
                hintShoulders(this, R.string.pocket_hint_tabs));

        // One lit highlight glides between tabs, and one between rows, as focus moves
        int accent = com.limelight.pocket.ui.PocketTheme.accent(this);
        com.limelight.pocket.ui.FocusGlider.install(tabBar, accent, 100 * getResources().getDisplayMetrics().density);
        com.limelight.pocket.ui.FocusGlider.install(rowsContainer, com.limelight.pocket.ui.PocketTheme.withAlpha(accent, 0xF2),
                12 * getResources().getDisplayMetrics().density);

        int startTab = Math.max(0, Math.min(tabNames.length - 1, getIntent().getIntExtra("tab", TAB_STREAM)));
        selectTab(startTab, true);
        tabs.get(startTab).requestFocus();
        ConsoleActivity.reveal(findViewById(R.id.pocketSettingsBody), 0);
    }

    @Override
    protected void onResume() {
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
        nextIcon = null;
        sectionIcon = "SLIDERS";
        foldStart = -1;
        showHelp(null);
        switch (index) {
            case TAB_STREAM:
                buildStreamTab();
                break;
            case TAB_CONTROLS:
                buildControlsTab();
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
        rowsScroll.scrollTo(0, 0);
        if (animate && PocketPrefs.animationsEnabled(this) && from != index) {
            // The new rows come in from the side of the tab you moved to
            float dy = index > from ? 16 : -16;
            com.limelight.pocket.ui.PocketMotion.cascade(rowsContainer, 0, 22, 0, dy, 10);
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
            if (child.isFocusable()) {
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
    }

    private SharedPreferences prefs() {
        return PocketPrefs.prefs(this);
    }

    // ---- Stream -------------------------------------------------------------------------

    private void buildStreamTab() {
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
        addToggle(getString(R.string.pocket_set_resume), getString(R.string.pocket_set_resume_sub),
                () -> PocketPrefs.seamlessResume(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_SEAMLESS_RESUME, value).apply());
        addToggle(getString(R.string.pocket_set_mic), getString(R.string.pocket_set_mic_sub),
                () -> PocketPrefs.micPassthrough(this),
                value -> {
                    prefs().edit().putBoolean(PocketPrefs.KEY_MIC, value).apply();
                    if (value && !PocketMic.hasPermission(this)) {
                        androidx.core.app.ActivityCompat.requestPermissions(this,
                                new String[]{android.Manifest.permission.RECORD_AUDIO}, 4712);
                    }
                });

        addHeader(R.string.pocket_s2_sound, "MUSIC");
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
        addToggle(getString(R.string.horizon_audio_fx_title), getString(R.string.horizon_audio_fx_sub),
                () -> prefs().getBoolean("checkbox_enable_audiofx", false),
                value -> prefs().edit().putBoolean("checkbox_enable_audiofx",value).apply());
        addAdvanced("category_video_settings", "list_audio_config", "category_advanced_settings",
                "checkbox_enable_sops", "checkbox_smart_clipboard_sync", "category_ui_settings",
                "category_perf_monitor_settings");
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

    // ---- Controls -----------------------------------------------------------------------

    // ---- Buttons ------------------------------------------------------------------------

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
                () -> "ar".equals(prefs().getString(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_LANG,
                        "ar".equals(java.util.Locale.getDefault().getLanguage()) ? "ar" : "en")) ? 1 : 0,
                index -> prefs().edit().putString(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_LANG,
                        index == 1 ? "ar" : "en").apply(), null);
        addChoice(getString(R.string.pocket_kb_size), null,
                new String[]{getString(R.string.pocket_kb_size_small), getString(R.string.pocket_kb_size_medium),
                        getString(R.string.pocket_kb_size_large)},
                () -> prefs().getInt(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_SIZE, 1),
                index -> prefs().edit().putInt(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_SIZE, index).apply(),
                null);
        addChoice(getString(R.string.pocket_kb_position), getString(R.string.pocket_kb_position_sub),
                new String[]{getString(R.string.pocket_kb_pos_middle), getString(R.string.pocket_kb_pos_left),
                        getString(R.string.pocket_kb_pos_right)},
                () -> Math.max(0, Math.min(2, prefs().getInt(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_DOCK, 0))),
                index -> prefs().edit().putInt(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_DOCK, index)
                        .remove(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_OFF_X)
                        .remove(com.limelight.pocket.keyboard.PocketKeyboardService.KEY_OFF_Y).apply(),
                null);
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

    // ---- Controls -----------------------------------------------------------------------

    private void buildControlsTab() {
        // Each button folds open to its key and what press, double press and hold do
        addHeader(R.string.pocket_header_buttons, "GAMEPAD");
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
        endFold();
        beginFold(getString(R.string.pocket_header_home), "HOME");
        addAction(getString(R.string.pocket_set_which_home), getString(R.string.pocket_set_which_sub),
                () -> PocketPrefs.describeButtonKey(this, PocketPrefs.getHomeKey(this), R.string.pocket_key_auto_home),
                () -> startCapture(CAPTURE_HOME));
        addAction(getString(R.string.pocket_set_home_service), getString(R.string.pocket_set_home_service_sub),
                () -> getString(isAccessibilityServiceEnabled(this) ? R.string.pocket_service_on : R.string.pocket_service_off),
                this::showAccessibilityPrompt);
        addGestureRows(ButtonActions.BUTTON_HOME);
        endFold();
        beginFold(getString(R.string.pocket_s2_m1), "QUICK_MENU");
        addAction(getString(R.string.pocket_set_hotkey), getString(R.string.pocket_set_hotkey_sub),
                () -> {
                    String name = PocketPrefs.describeHotkey(PocketPrefs.getMenuHotkey(this));
                    return name != null ? name : getString(R.string.pocket_not_set);
                },
                () -> startCapture(CAPTURE_MENU));
        addGestureRows(ButtonActions.BUTTON_MENU);
        addLauncherRow(ButtonActions.BUTTON_MENU);
        endFold();
        beginFold(getString(R.string.pocket_header_m2), "STAR");
        addAction(getString(R.string.pocket_set_m2_key), getString(R.string.pocket_set_m2_key_sub),
                () -> {
                    String name = PocketPrefs.describeHotkey(PocketPrefs.getM2Hotkey(this));
                    return name != null ? name : getString(R.string.pocket_not_set);
                },
                () -> startCapture(CAPTURE_M2));
        addGestureRows(ButtonActions.BUTTON_M2);
        addLauncherRow(ButtonActions.BUTTON_M2);
        endFold();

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

        addHeader(R.string.pocket_s2_keys, "KEYBOARD");
        beginFold(getString(R.string.pocket_header_keyboard), "KEYBOARD");
        addKeyboardRows();
        endFold();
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
        endFold();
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
        endFold();

        addHeader(R.string.pocket_s2_help, "INFO");
        addAction(getString(R.string.pocket_set_button_test), getString(R.string.pocket_set_button_test_sub), null,
                () -> startActivity(new Intent(this, ButtonTestActivity.class)));
        addToggle(getString(R.string.pocket_set_feedback), getString(R.string.pocket_set_feedback_sub),
                () -> PocketPrefs.actionFeedback(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_ACTION_FEEDBACK, value).apply());
        addAction(getString(R.string.pocket_set_guide_help), getString(R.string.pocket_set_guide_help_sub), null,
                () -> new AlertDialog.Builder(this)
                        .setTitle(R.string.pocket_set_guide_help)
                        .setMessage(R.string.pocket_guide_help_body)
                        .setPositiveButton(android.R.string.ok, null)
                        .show());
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
        beginFold(getString(R.string.pocket_section_all_controls), "SLIDERS");
        addAdvanced("category_gamepad_settings", "category_input_settings", "category_onscreen_controls",
                "category_special_key_layout", "category_virtual_trackpad_settings");
        endFold();
    }

    // ---- Connection ---------------------------------------------------------------------

    private void buildConnectionTab() {
        addHeader(R.string.pocket_header_pcs, "DESKTOP");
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

    // ---- System -------------------------------------------------------------------------

    /** How it looks and sounds: theme, accent, glass, size, sounds, music. */
    private void buildLookTab() {
        addHeader(R.string.pocket_s2_theme, "PALETTE");
        final com.limelight.pocket.ui.PocketTheme.Preset[] themes = com.limelight.pocket.ui.PocketTheme.THEMES;
        final String[] themeLabels = new String[themes.length];
        for (int i = 0; i < themes.length; i++) {
            themeLabels[i] = getString(themes[i].name);
        }
        addChoice(getString(R.string.pocket_set_theme), getString(R.string.pocket_set_theme_sub), themeLabels,
                () -> com.limelight.pocket.ui.PocketTheme.themeIndex(this),
                index -> {
                    com.limelight.pocket.ui.PocketTheme.applyTheme(this, index);
                    PocketSounds.reload(this);
                    rowsContainer.postDelayed(() -> PocketSounds.preview(this, PocketSounds.CATEGORY_MENU), 260);
                    getIntent().putExtra("tab", currentTab);
                    rowsContainer.postDelayed(this::recreate, 420);
                }, getString(R.string.pocket_value_custom));
        final String[] accentLabels = {getString(R.string.pocket_accent_white), getString(R.string.pocket_accent_ice),
                getString(R.string.pocket_accent_mint), getString(R.string.pocket_accent_lilac),
                getString(R.string.pocket_accent_rose), getString(R.string.pocket_accent_amber),
                getString(R.string.pocket_accent_coral), getString(R.string.pocket_accent_lime),
                getString(R.string.pocket_accent_cyan), getString(R.string.pocket_accent_violet),
                getString(R.string.pocket_accent_neon), getString(R.string.pocket_accent_portal)};
        addChoice(getString(R.string.pocket_set_accent), getString(R.string.pocket_set_accent_sub), accentLabels,
                () -> {
                    int current = PocketPrefs.accentColor(this);
                    for (int i = 0; i < com.limelight.pocket.ui.PocketTheme.ACCENTS.length; i++) {
                        if (com.limelight.pocket.ui.PocketTheme.ACCENTS[i] == current) {
                            return i;
                        }
                    }
                    return -1;
                },
                index -> {
                    prefs().edit().putInt(PocketPrefs.KEY_ACCENT, com.limelight.pocket.ui.PocketTheme.ACCENTS[index]).apply();
                    getIntent().putExtra("tab", currentTab);
                    rowsContainer.postDelayed(this::recreate, 250);
                }, null);
        final String[] backdropValues = {PocketPrefs.BACKDROP_AMBIENT, PocketPrefs.BACKDROP_ART, PocketPrefs.BACKDROP_GLOW,
                PocketPrefs.BACKDROP_WAVES, PocketPrefs.BACKDROP_STARS, PocketPrefs.BACKDROP_BLACK};
        final String[] backdropLabels = {getString(R.string.pocket_backdrop_ambient), getString(R.string.pocket_backdrop_art), getString(R.string.pocket_backdrop_glow),
                getString(R.string.pocket_backdrop_waves), getString(R.string.pocket_backdrop_stars),
                getString(R.string.pocket_backdrop_black)};
        addChoice(getString(R.string.pocket_set_backdrop), getString(R.string.pocket_set_backdrop_sub), backdropLabels,
                () -> indexOf(backdropValues, PocketPrefs.backdrop(this)),
                index -> {
                    prefs().edit().putString(PocketPrefs.KEY_BACKDROP, backdropValues[index]).apply();
                    getIntent().putExtra("tab", currentTab);
                    rowsContainer.postDelayed(this::recreate, 250);
                }, null);
        // T09: the typeface. The device's own font suits scripts Inter doesn't cover (Arabic...)
        final String[] typefaceLabels = {getString(R.string.horizon_typeface_inter),
                getString(R.string.horizon_typeface_system), getString(R.string.horizon_typeface_condensed)};
        addChoice(getString(R.string.horizon_typeface), getString(R.string.horizon_typeface_sub), typefaceLabels,
                () -> indexOf(com.limelight.pocket.ui.PocketFonts.TYPEFACES, com.limelight.pocket.ui.PocketFonts.chosen(this)),
                index -> {
                    com.limelight.pocket.ui.PocketFonts.choose(this, com.limelight.pocket.ui.PocketFonts.TYPEFACES[index]);
                    getIntent().putExtra("tab", currentTab);
                    rowsContainer.postDelayed(this::recreate, 250);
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
                    getIntent().putExtra("tab", currentTab);
                    rowsContainer.postDelayed(this::recreate, 350);
                }, null);

        addHeader(R.string.pocket_s2_motion, "SPARKLE");
        // The user's own setting; when Android's "Remove animations" is on, the row says why
        // nothing moves (S10: reduced motion is honoured everywhere)
        addToggle(getString(R.string.pocket_set_animations), PocketPrefs.systemMotionAllowed(this)
                        ? getString(R.string.pocket_set_animations_sub) : getString(R.string.horizon_motion_system_off),
                () -> PocketPrefs.animationsPreferred(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_ANIMATIONS, value).apply());
        addToggle(getString(R.string.pocket_set_intro), getString(R.string.pocket_set_intro_sub),
                () -> PocketPrefs.introAnimation(this),
                value -> prefs().edit().putBoolean(PocketPrefs.KEY_INTRO, value).apply());
        final String[] focusValues = {PocketPrefs.FOCUS_RING_ZOOM, PocketPrefs.FOCUS_RING, PocketPrefs.FOCUS_ZOOM};
        final String[] focusLabels = {getString(R.string.pocket_focus_ring_zoom), getString(R.string.pocket_focus_ring),
                getString(R.string.pocket_focus_zoom)};
        addChoice(getString(R.string.pocket_set_focus_style), getString(R.string.pocket_set_focus_style_sub), focusLabels,
                () -> indexOf(focusValues, PocketPrefs.focusStyle(this)),
                index -> prefs().edit().putString(PocketPrefs.KEY_FOCUS_STYLE, focusValues[index]).apply(), null);
        if (com.limelight.pocket.ui.LiveGlass.supported()) {
            addToggle(getString(R.string.pocket_set_frost), getString(R.string.pocket_set_frost_sub),
                    () -> PocketPrefs.frost(this),
                    value -> {
                        PocketPrefs.setFrost(this, value);
                        getIntent().putExtra("tab", currentTab);
                        rowsContainer.postDelayed(this::recreate, 300);
                    });
        }
        if (com.limelight.pocket.ui.LiveGlass.supported()) {
            addToggle(getString(R.string.pocket_set_live_glass), getString(R.string.pocket_set_live_glass_sub),
                    () -> PocketPrefs.liveGlass(this),
                    value -> {
                        prefs().edit().putBoolean(PocketPrefs.KEY_LIVE_GLASS, value).apply();
                        getIntent().putExtra("tab", currentTab);
                        rowsContainer.postDelayed(this::recreate, 300);
                    });
        }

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
        addAction(getString(R.string.pocket_set_music_pick), getString(R.string.pocket_set_music_pick_sub), null,
                this::pickMusic);
        showWhen(musicFile, () -> PocketMusic.MODE_FILE.equals(PocketMusic.mode(this)));
    }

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
        String[] cornerLabels = {getString(R.string.horizon_density_classic),
                getString(R.string.horizon_corners_sharp), getString(R.string.horizon_corners_soft)};
        addChoice(getString(R.string.horizon_corners_title), getString(R.string.horizon_corners_sub),
                cornerLabels, () -> com.limelight.pocket.ui.HorizonAppearance.corners(this),
                index -> prefs().edit().putInt(com.limelight.pocket.ui.HorizonAppearance.KEY_CORNERS, index).apply(), null);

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

    /** Accounts, the device, and the advanced things. */
    /** Where the update is (checking, downloading 40%...), shown on its row. */
    private String updateStatus;

    private void buildSystemTab() {
        addHeader(R.string.pocket_upd_header, "DOWNLOAD");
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
        addAction(getString(R.string.pocket_backup_title), getString(R.string.pocket_backup_sub), null, this::backup);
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
        addAction(getString(R.string.pocket_set_rp6), getString(R.string.pocket_set_rp6_sub), null, () ->
                new AlertDialog.Builder(this)
                        .setTitle(R.string.pocket_set_rp6)
                        .setMessage(R.string.pocket_rp6_confirm)
                        .setPositiveButton(R.string.pocket_apply, (d, w) -> {
                            PocketSetup.applyRp6Defaults(this);
                            Toast.makeText(this, R.string.pocket_rp6_applied, Toast.LENGTH_SHORT).show();
                            refreshRows();
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show());
        addAction(getString(R.string.pocket_set_rerun_setup), getString(R.string.pocket_set_rerun_setup_sub), null, () -> {
            startActivity(new Intent(this, OnboardingActivity.class).putExtra(OnboardingActivity.EXTRA_RERUN, true));
            overridePendingTransition(R.anim.pocket_pop_enter, R.anim.pocket_pop_exit);
            finish();
        });
        addAction(getString(R.string.pocket_set_reset_tips), getString(R.string.pocket_set_reset_tips_sub), null, () -> {
            PocketPrefs.resetTips(this);
            PocketSounds.play(this, PocketSounds.TOGGLE_ON);
            Toast.makeText(this, R.string.pocket_tips_reset_done, Toast.LENGTH_SHORT).show();
        });

        addHeader(R.string.pocket_header_app_about, "INFO");
        addAction(getString(R.string.pocket_set_about), getString(R.string.pocket_about_sub),
                () -> BuildConfig.VERSION_NAME, null);
    }

    // ---- Row builders -------------------------------------------------------------------

    // ---- Rows: an icon on each, cards per section, folds, rows shown only when they apply --

    private static final String ROW_TAG = "pocket_row";
    private static final int HIDDEN_BY_FOLD = 1;
    private static final int HIDDEN_BY_RULE = 2;
    /** The icon the next row gets (else the one its title has, else its section's). */
    private String nextIcon;
    private String sectionIcon = "SLIDERS";
    private String iconBeforeFold;
    private java.util.Map<String, String> rowIcons;
    private final java.util.Map<String, Boolean> openFolds = new java.util.HashMap<>();
    private final java.util.Map<View, Integer> hiddenBy = new java.util.HashMap<>();
    private final List<Runnable> rules = new ArrayList<>();
    private int foldStart = -1;
    private String foldKey;
    private ImageView foldChevron;
    private TextView foldCount;
    private int revealOrder;
    private TextView rowHelp;
    private CharSequence helpShown;

    private void icon(String name) {
        nextIcon = name;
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
                    R.string.pocket_kb_size, "EXPAND", R.string.pocket_kb_position, "SLIDERS",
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
                    R.string.pocket_set_backdrop, "PHOTO", R.string.horizon_typeface, "TEXT",
                    R.string.pocket_set_ui_scale, "EXPAND", R.string.pocket_set_animations, "PLAY",
                    R.string.pocket_set_intro, "STAR", R.string.pocket_set_focus_style, "TARGET",
                    R.string.pocket_set_frost, "LAYERS", R.string.pocket_set_live_glass, "SPARKLE",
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
        LinearLayout row = newRow(title, null);
        TextView count = valueText();
        count.setMinWidth(0);
        count.setTextColor(ContextCompat.getColorStateList(this, R.color.pocket_row_text_dim));
        count.setPaddingRelative(dp(10), 0, dp(2), 0);
        row.addView(count);
        ImageView chev = chevron(R.drawable.ic_chevron_right);
        row.addView(chev);
        rowsContainer.addView(row);
        foldKey = title;
        foldChevron = chev;
        foldCount = count;
        foldStart = rowsContainer.getChildCount();
        iconBeforeFold = sectionIcon;
        sectionIcon = icon;
    }

    private void endFold() {
        if (foldStart < 0) {
            return;
        }
        final View row = rowsContainer.getChildAt(foldStart - 1);
        final List<View> kids = new ArrayList<>();
        int rows = 0;
        for (int i = foldStart; i < rowsContainer.getChildCount(); i++) {
            View kid = rowsContainer.getChildAt(i);
            kids.add(kid);
            if (ROW_TAG.equals(kid.getTag())) {
                rows++;
                // Inside a fold: set in a little
                kid.setPaddingRelative(kid.getPaddingStart() + dp(16), kid.getPaddingTop(),
                        kid.getPaddingEnd(), kid.getPaddingBottom());
            }
        }
        final String key = foldKey;
        final ImageView chev = foldChevron;
        foldCount.setText(String.valueOf(rows));
        final Runnable apply = () -> {
            boolean open = Boolean.TRUE.equals(openFolds.get(key));
            for (View kid : kids) {
                setHidden(kid, HIDDEN_BY_FOLD, !open);
            }
        };
        chev.setRotation(Boolean.TRUE.equals(openFolds.get(key)) ? 90f : 0f);
        apply.run();
        row.setOnClickListener(v -> {
            boolean open = !Boolean.TRUE.equals(openFolds.get(key));
            openFolds.put(key, open);
            PocketSounds.play(this, open ? PocketSounds.OPEN : PocketSounds.BACK);
            PocketUi.haptic(this, PocketUi.HAPTIC_TICK);
            revealOrder = 0;
            apply.run();
            if (PocketPrefs.animationsEnabled(this)) {
                chev.animate().rotation(open ? 90f : 0f).setDuration(260)
                        .setInterpolator(com.limelight.pocket.ui.Spring.POP).start();
            }
            else {
                chev.setRotation(open ? 90f : 0f);
            }
            if (open) {
                rowsContainer.postDelayed(() -> scrollToShow(row, kids), 40);
            }
        });
        foldStart = -1;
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

    /** What the row you are on does, at the foot of the screen. */
    private void showHelp(CharSequence text) {
        if (rowHelp == null || TextUtils.equals(text, helpShown)) {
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

    /** A row on a card: clear, so the card and the focus light show through. */
    private android.graphics.drawable.Drawable rowInCard() {
        android.graphics.drawable.GradientDrawable pressed = new android.graphics.drawable.GradientDrawable();
        pressed.setCornerRadius(12 * getResources().getDisplayMetrics().density);
        pressed.setColor(0x1FFFFFFF);
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, new android.graphics.drawable.ColorDrawable(0));
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
        states.setExitFadeDuration(200);
        return states;
    }

    private static boolean isLit(View v) {
        for (int s : v.getDrawableState()) {
            if (s == android.R.attr.state_focused) {
                return true;
            }
        }
        return false;
    }

    /** A row's icon on a small tile; dark on the lit row. */
    private static final class RowIcon extends View {
        private final String name;
        private final int tint;
        private final android.graphics.Paint tile = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint ink = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF box = new android.graphics.RectF();

        RowIcon(Context context, String name, int tint) {
            super(context);
            this.name = name;
            this.tint = tint;
            setDuplicateParentStateEnabled(true);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            boolean lit = isLit(this);
            float w = getWidth();
            float h = getHeight();
            float r = Math.min(w, h) * 0.32f;
            box.set(0, 0, w, h);
            tile.setColor(lit ? 0x24000000 : com.limelight.pocket.ui.PocketTheme.withAlpha(tint, 0x2A));
            canvas.drawRoundRect(box, r, r, tile);
            com.limelight.pocket.ui.PocketIcons.draw(canvas, name, w / 2f, h / 2f, Math.min(w, h) * 0.62f,
                    lit ? 0xFF000000 : 0xF5FFFFFF, ink);
        }
    }

    /** On / off: a small switch whose knob slides across (with a little bounce) as the track fills. */
    private static final class RowSwitch extends View {
        private final int accent;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF track = new android.graphics.RectF();
        private boolean on;
        private boolean set;
        private float pos;
        private android.animation.ValueAnimator anim;

        RowSwitch(Context context, int accent) {
            super(context);
            this.accent = accent | 0xFF000000;
            setDuplicateParentStateEnabled(true);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setOn(boolean value, boolean animate) {
            if (set && value == on) {
                return;
            }
            boolean first = !set;
            set = true;
            on = value;
            float to = value ? 1f : 0f;
            if (anim != null) {
                anim.cancel();
            }
            if (first || !animate) {
                pos = to;
                invalidate();
                return;
            }
            anim = android.animation.ValueAnimator.ofFloat(pos, to);
            anim.setDuration(320);
            anim.setInterpolator(new android.view.animation.OvershootInterpolator(1.6f));
            anim.addUpdateListener(a -> {
                pos = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        private static int mix(int a, int b, float t) {
            t = Math.max(0f, Math.min(1f, t));
            int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
            int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
            return (Math.round(aa + (ba - aa) * t) << 24) | (Math.round(ar + (br - ar) * t) << 16)
                    | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
        }

        private static boolean light(int c) {
            int r = (c >> 16) & 0xFF;
            int g = (c >> 8) & 0xFF;
            int b = c & 0xFF;
            return (r * 299 + g * 587 + b * 114) / 1000 > 150;
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            boolean lit = isLit(this);
            float w = getWidth();
            float h = getHeight();
            float th = Math.min(h, w * 0.58f);
            float top = (h - th) / 2f;
            track.set(0, top, w, top + th);
            float t = Math.max(0f, Math.min(1f, pos));
            int offColor = lit ? 0x33000000 : 0x33FFFFFF;
            int onColor = lit ? 0xF0000000 : accent;
            paint.setColor(mix(offColor, onColor, t));
            canvas.drawRoundRect(track, th / 2f, th / 2f, paint);
            float knob = th / 2f - th * 0.13f;
            float cx = th / 2f + (w - th) * pos;
            if (getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
                cx = w - cx;
            }
            paint.setColor(lit ? 0xFFFFFFFF : mix(0xFFF2F2F2, light(accent) ? 0xFF0A0A0C : 0xFFFFFFFF, t));
            canvas.drawCircle(cx, h / 2f, knob, paint);
        }
    }

    /** Each section's rows on one rounded card with hairlines between them, under the focus light. */
    private static final class RowCards extends android.graphics.drawable.Drawable {
        private final ViewGroup host;
        private final android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint edge = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint hair = new android.graphics.Paint();
        private final android.graphics.RectF box = new android.graphics.RectF();
        private final float density;

        RowCards(ViewGroup host) {
            this.host = host;
            density = host.getResources().getDisplayMetrics().density;
            edge.setStyle(android.graphics.Paint.Style.STROKE);
            edge.setStrokeWidth(Math.max(1f, density * 0.7f));
            edge.setColor(0x1AFFFFFF);
            hair.setStrokeWidth(Math.max(1f, density * 0.6f));
            hair.setColor(0x14FFFFFF);
        }

        private static boolean isRow(View v) {
            return v.getVisibility() == View.VISIBLE && ROW_TAG.equals(v.getTag());
        }

        @Override
        public void draw(@androidx.annotation.NonNull android.graphics.Canvas canvas) {
            float pad = 4 * density;
            float radius = 16 * density;
            int n = host.getChildCount();
            View first = null;
            View last = null;
            for (int i = 0; i <= n; i++) {
                View v = i < n ? host.getChildAt(i) : null;
                if (v != null && isRow(v)) {
                    if (first == null) {
                        first = v;
                    }
                    last = v;
                    continue;
                }
                if (v != null && v.getVisibility() != View.VISIBLE) {
                    continue; // a hidden title does not split a card
                }
                if (first != null) {
                    box.set(first.getLeft() - pad, first.getTop() - pad, first.getRight() + pad, last.getBottom() + pad);
                    fill.setShader(new android.graphics.LinearGradient(0, box.top, 0, box.bottom,
                            0x15FFFFFF, 0x0AFFFFFF, android.graphics.Shader.TileMode.CLAMP));
                    canvas.drawRoundRect(box, radius, radius, fill);
                    float e = edge.getStrokeWidth() / 2f;
                    box.inset(e, e);
                    canvas.drawRoundRect(box, radius - e, radius - e, edge);
                }
                first = null;
                last = null;
            }
            // Hairlines between a card's rows, from where the text starts
            boolean rtl = host.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            View prev = null;
            for (int i = 0; i < n; i++) {
                View v = host.getChildAt(i);
                if (v.getVisibility() != View.VISIBLE) {
                    continue;
                }
                if (!ROW_TAG.equals(v.getTag())) {
                    prev = null;
                    continue;
                }
                if (prev != null) {
                    float y = v.getTop();
                    float inset = v.getPaddingStart() + 40 * density;
                    if (rtl) {
                        canvas.drawLine(v.getLeft() + 12 * density, y, v.getRight() - inset, y, hair);
                    }
                    else {
                        canvas.drawLine(v.getLeft() + inset, y, v.getRight() - 12 * density, y, hair);
                    }
                }
                prev = v;
            }
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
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
            "seekbar_deadzone", "video_format", "pref_low_latency_frame_balance"));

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
        lp.topMargin = rowsContainer.getChildCount() == 0 ? dp(2) : dp(18);
        lp.bottomMargin = dp(8);
        header.setLayoutParams(lp);
        header.setPaddingRelative(dp(12), 0, dp(12), 0);
        header.setText(text);
        header.setAllCaps(true);
        header.setLetterSpacing(0.16f);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
        header.setTypeface(com.limelight.pocket.ui.PocketFonts.semibold());
        header.setTextColor(0x8CFFFFFF);
        rowsContainer.addView(header);
        sectionIcon = "SLIDERS";
    }

    private void addHeader(int text) {
        addHeaderText(getString(text));
    }

    private LinearLayout newRow(String title, String subtitle) {
        LinearLayout row = new LinearLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(4));
        lp.setMarginEnd(dp(4));
        row.setLayoutParams(lp);
        row.setTag(ROW_TAG);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(42));
        row.setPaddingRelative(dp(8), dp(4), dp(8), dp(4));
        row.setBackground(rowInCard());
        row.setFocusable(true);
        row.setClickable(true);

        // Every row with its icon, on a small tile
        String iconName = nextIcon != null ? nextIcon : iconFor(title);
        nextIcon = null;
        RowIcon icon = new RowIcon(this, iconName != null ? iconName : sectionIcon,
                com.limelight.pocket.ui.PocketTheme.accent(this));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        iconLp.setMarginEnd(dp(12));
        row.addView(icon, iconLp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setTextColor(ContextCompat.getColorStateList(this, R.color.pocket_row_text));
        titleView.setDuplicateParentStateEnabled(true);
        texts.setDuplicateParentStateEnabled(true);
        texts.addView(titleView);

        // What a row does is said once, at the foot of the screen, for the row you are on
        TextView sub = null;
        if (!TextUtils.isEmpty(subtitle)) {
            sub = new TextView(this);
            sub.setText(subtitle);
            sub.setVisibility(View.GONE);
            texts.addView(sub);
        }
        row.addView(texts);
        final TextView help = sub;
        row.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                PocketUi.tick(this);
                showHelp(help != null ? help.getText() : null);
            }
        });
        row.setOnTouchListener((v, event) -> {
            if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                showHelp(help != null ? help.getText() : null);
            }
            return false;
        });
        return row;
    }

    private TextView valueText() {
        TextView value = new TextView(this);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        value.setTypeface(com.limelight.pocket.ui.PocketFonts.medium());
        value.setTextColor(ContextCompat.getColorStateList(this, R.color.pocket_row_text));
        value.setDuplicateParentStateEnabled(true);
        value.setGravity(Gravity.CENTER);
        value.setMinWidth(dp(96));
        return value;
    }

    private ImageView chevron(int res) {
        ImageView chev = new ImageView(this);
        chev.setImageResource(res);
        chev.setImageTintList(ContextCompat.getColorStateList(this, R.color.pocket_row_text_dim));
        chev.setDuplicateParentStateEnabled(true);
        // The same 18 dp arrow inside a touch target large enough to tap (WCAG 2.2 target size)
        chev.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        chev.setPadding(dp(7), dp(7), dp(7), dp(7));
        chev.setLayoutParams(new LinearLayout.LayoutParams(dp(32), dp(32)));
        return chev;
    }

    /** A 0-100% level. LEFT/RIGHT move it in steps of 5 (hold to sweep), touch drags it. */
    private void addSlider(String title, String subtitle, final String key, final int previewCategory) {
        LinearLayout row = newRow(title, subtitle);
        final com.limelight.pocket.ui.PocketSlider slider = new com.limelight.pocket.ui.PocketSlider(this);
        slider.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams sliderLp = new LinearLayout.LayoutParams(dp(150), dp(30));
        sliderLp.setMarginStart(dp(10));
        row.addView(slider, sliderLp);
        final TextView value = valueText();
        value.setMinWidth(dp(50));
        row.addView(value);

        final long[] lastPreview = {0};
        final Runnable preview = () -> {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastPreview[0] > (previewCategory == PocketSounds.CATEGORY_BOOT ? 600 : 120)) {
                lastPreview[0] = now;
                PocketSounds.preview(this, previewCategory);
            }
        };
        final Runnable refresh = () -> {
            int v = PocketPrefs.soundVolume(this, key);
            slider.setValue(v, false);
            value.setText(v + "%");
        };
        refresh.run();
        rowRefreshers.add(refresh);

        final StepHandler step = direction -> {
            int v = Math.max(0, Math.min(100, PocketPrefs.soundVolume(this, key) + direction * 5));
            prefs().edit().putInt(key, v).apply();
            slider.setValue(v, true);
            value.setText(v + "%");
            preview.run();
        };
        slider.setListener(v -> {
            prefs().edit().putInt(key, v).apply();
            value.setText(v + "%");
            preview.run();
        });
        row.setOnKeyListener((v, keyCode, event) -> {
            boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    int dir = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                    step.step(rtl ? -dir : dir);
                }
                return true;
            }
            return false;
        });
        row.setOnClickListener(v -> {
            lastPreview[0] = 0;
            preview.run();
        });
        rowsContainer.addView(row);
    }

    /** A value picked from a list; LEFT/RIGHT step through it, A steps forward. */
    private void addChoice(String title, String subtitle, final String[] labels,
                           final IndexGetter getter, final IndexSetter setter, final String unknownLabel) {
        LinearLayout row = newRow(title, subtitle);
        ImageView left = chevron(R.drawable.ic_chevron_left);
        final TextView value = valueText();
        ImageView right = chevron(R.drawable.ic_chevron_right);
        left.setContentDescription(getString(R.string.horizon_a11y_choice_previous, title));
        right.setContentDescription(getString(R.string.horizon_a11y_choice_next, title));
        row.addView(left);
        row.addView(value);
        row.addView(right);

        final Runnable refresh = () -> {
            int index = getter.get();
            if (index >= 0 && index < labels.length) {
                value.setText(labels[index]);
            }
            else {
                value.setText(unknownLabel != null ? unknownLabel : "—");
            }
        };
        refresh.run();
        rowRefreshers.add(refresh);

        final StepHandler step = direction -> {
            int index = getter.get();
            int next;
            if (index < 0) {
                next = direction > 0 ? 0 : labels.length - 1;
            }
            else {
                next = (index + direction + labels.length) % labels.length;
            }
            setter.set(next);
            applyRules();
            // The new value slides in from the side you pressed, and that arrow gives a tap
            boolean rtl = row.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int now = getter.get();
            CharSequence label = now >= 0 && now < labels.length ? labels[now] : (unknownLabel != null ? unknownLabel : "\u2014");
            com.limelight.pocket.ui.PocketMotion.swapText(value, label, rtl ? -direction : direction);
            com.limelight.pocket.ui.PocketMotion.pop(direction > 0 ? right : left, 0.7f);
            PocketUi.tick(this);
        };
        row.setOnKeyListener((v, keyCode, event) -> {
            boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    int dir = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                    step.step(rtl ? -dir : dir);
                }
                return true;
            }
            return false;
        });
        row.setOnClickListener(v -> step.step(1));
        left.setOnClickListener(v -> step.step(-1));
        right.setOnClickListener(v -> step.step(1));
        rowsContainer.addView(row);
    }

    private interface StepHandler { void step(int direction); }

    /** On/off. A toggles. */
    private void addToggle(String title, String subtitle, final BoolGetter getter, final BoolSetter setter) {
        LinearLayout row = newRow(title, subtitle);
        final RowSwitch toggle = new RowSwitch(this, com.limelight.pocket.ui.PocketTheme.accent(this));
        LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(dp(40), dp(24));
        toggleLp.setMarginStart(dp(10));
        toggleLp.setMarginEnd(dp(4));
        row.addView(toggle, toggleLp);

        final boolean animated = PocketPrefs.animationsEnabled(this);
        final Runnable refresh = () -> {
            boolean on = getter.get();
            toggle.setOn(on, animated);
            row.setContentDescription(title + ", " + getString(on ? R.string.pocket_on : R.string.pocket_off));
        };
        refresh.run();
        rowRefreshers.add(refresh);

        row.setOnClickListener(v -> {
            boolean on = !getter.get();
            setter.set(on);
            refresh.run();
            applyRules();
            PocketSounds.play(this, on ? PocketSounds.TOGGLE_ON : PocketSounds.TOGGLE_OFF);
        });
        rowsContainer.addView(row);
    }

    /** Opens something. A runs the action. */
    private void addAction(String title, String subtitle, final TextGetter value, final Runnable action) {
        LinearLayout row = newRow(title, subtitle);
        if (value != null) {
            final TextView valueView = valueText();
            valueView.setMinWidth(0);
            valueView.setTextColor(ContextCompat.getColorStateList(this, R.color.pocket_row_text_dim));
            valueView.setPaddingRelative(dp(10), 0, dp(4), 0);
            valueView.setMaxWidth(dp(260));
            valueView.setSingleLine(true);
            valueView.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(valueView);
            Runnable refresh = () -> valueView.setText(value.get());
            refresh.run();
            rowRefreshers.add(refresh);
        }
        if (action != null) {
            row.addView(chevron(R.drawable.ic_chevron_right));
            row.setOnClickListener(v -> {
                PocketSounds.play(this, PocketSounds.SELECT);
                action.run();
            });
        }
        rowsContainer.addView(row);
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
        View overlay = findViewById(R.id.pocketCaptureOverlay);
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
