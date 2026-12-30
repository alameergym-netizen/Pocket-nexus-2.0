package com.limelight.pocket.ui;

import android.content.Context;

import com.limelight.R;
import com.limelight.pocket.PcPower;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The picture in front of an option, found by what the option is called. A game's options, a PC's
 * (Android's own context menus), a pinned game's and one game's settings all look like the menu
 * over a stream, wherever their rows were made.
 */
final class MenuIcons {
    private MenuIcons() {}

    /** By the whole title, in the language they were made for. */
    private static final Map<String, String> WHOLE = new HashMap<>();
    /** By how a title begins, where a name follows ("Install on DESKTOP"). */
    private static final List<String[]> STARTS = new ArrayList<>();
    /** A beginning shorter than this says too little. */
    private static final int START_LETTERS = 6;
    private static String madeFor;

    /**
     * Gives the rows that have no picture theirs. True when the page has pictures: a row without
     * one then keeps its words in line with the others.
     */
    static boolean dress(Context c, List<StreamMenuView.Item> rows) {
        int all = 0;
        int known = 0;
        for (StreamMenuView.Item row : rows) {
            if (!row.header && !row.isNote()) {
                all++;
                known += row.icon != null || of(c, row.title) != null ? 1 : 0;
            }
        }
        // (one picture among bare rows would look like a mistake)
        boolean most = known * 2 > all;
        boolean any = false;
        for (StreamMenuView.Item row : rows) {
            if (most && row.icon == null && !row.header && !row.isNote()) {
                row.icon = of(c, row.title);
            }
            any |= row.icon != null;
        }
        return any;
    }

    /** The picture of an option called this (null: none is known). */
    static String of(Context c, String title) {
        if (title == null) {
            return null;
        }
        make(c);
        String icon = WHOLE.get(title);
        for (int i = 0; icon == null && i < STARTS.size(); i++) {
            if (title.startsWith(STARTS.get(i)[0])) {
                icon = STARTS.get(i)[1];
            }
        }
        return icon;
    }

    private static void put(Context c, String icon, int... titles) {
        for (int each : titles) {
            String title = c.getString(each);
            int name = title.indexOf("%1$");
            if (name < 0) {
                WHOLE.put(title, icon);
            }
            else if (name >= START_LETTERS) {
                STARTS.add(new String[]{title.substring(0, name), icon});
            }
        }
    }

    @SuppressWarnings("deprecation")
    private static void make(Context c) {
        String language = String.valueOf(c.getResources().getConfiguration().locale);
        if (language.equals(madeFor)) {
            return;
        }
        WHOLE.clear();
        STARTS.clear();
        // A game
        put(c, "PLAY", R.string.pocket_hero_play, R.string.pocket_hero_resume, R.string.applist_menu_resume,
                R.string.applist_menu_start_primarydisplay, R.string.applist_menu_quit_and_start);
        put(c, "DESKTOP", R.string.pocket_pclib_start_on_pc, R.string.applist_menu_start_vdisplay,
                R.string.applist_menu_quit_and_start_vdisplay, R.string.applist_menu_quit_and_start_primarydisplay);
        put(c, "QUIT", R.string.applist_menu_quit);
        put(c, "DOWNLOAD", R.string.pocket_pclib_install_on, R.string.applist_menu_export_launcher);
        put(c, "FOLDER", R.string.pocket_pclib_install_pick);
        put(c, "EYE", R.string.pocket_pclib_hide, R.string.pocket_pclib_unhide, R.string.applist_menu_hide_app);
        put(c, "TARGET", R.string.pocket_pin_add, R.string.pocket_pin_remove);
        put(c, "HOME", R.string.pocket_home_shortcut, R.string.applist_menu_scut);
        put(c, "PHOTO", R.string.pocket_art_change);
        put(c, "TEXT", R.string.pocket_rename);
        put(c, "SEARCH", R.string.pocket_art_find_again, R.string.pocket_art_fetch_all);
        put(c, "SLIDERS", R.string.pocket_gs_title);
        put(c, "STAR", R.string.pocket_fav_add, R.string.pocket_fav_remove);
        put(c, "SWAP", R.string.pocket_pin_move_left, R.string.pocket_pin_move_right);
        // The library
        put(c, "TRASH", R.string.pocket_pclib_remove_app, R.string.pcview_menu_delete_pc);
        put(c, "LIST", R.string.pocket_set_sort);
        put(c, "BOX", R.string.pocket_pclib_add_app);
        put(c, "RESTART", R.string.pocket_pclib_refresh, R.string.pocket_pclib_try_again,
                R.string.horizon_pc_retest, R.string.pocket_gs_reset);
        put(c, "USER", R.string.pocket_steam_account_named, R.string.pocket_steam_link);
        put(c, "LAYERS", R.string.pocket_layout);
        put(c, "EXPAND", R.string.pocket_logo_size_this, R.string.pocket_logo_size);
        put(c, "GAMEPAD", R.string.pocket_hint_library, R.string.pcview_menu_app_list, R.string.pocket_pclib_button);
        // One game's settings, the same as in the stream's menu
        put(c, "SPARKLE", R.string.horizon_game_presets, R.string.pocket_sm_framegen);
        put(c, "SPEED", R.string.pocket_sm_bitrate, R.string.pocket_nettest, R.string.pcview_menu_test_network);
        put(c, "PULSE", R.string.pocket_sm_fps, R.string.horizon_pc_diagnostics);
        put(c, "TV", R.string.pocket_gs_resolution);
        // A PC
        put(c, "INFO", R.string.pocket_pclib_helper_help, R.string.applist_menu_details,
                R.string.pcview_menu_details, R.string.pcview_menu_eol);
        put(c, "LOCK", R.string.pocket_companion_pin_menu);
        put(c, "WIFI", R.string.pocket_companion_port, R.string.pocket_sm_adaptive);
        put(c, "SHIELD", R.string.horizon_secure_status, R.string.horizon_compatibility_start);
        put(c, "GLOBE", R.string.pocket_pc_address);
        put(c, "SUN", R.string.pcview_menu_send_wol);
        put(c, "USB", R.string.pcview_menu_pair_pc_otp, R.string.pcview_menu_pair_pc);
        put(c, "GEAR", R.string.pcview_menu_open_management_page);
        put(c, "BOLT", R.string.pocket_sm_power);
        put(c, "THERMO", R.string.horizon_power_stream_limit);
        put(c, "TERMINAL", R.string.pocket_sm_commands);
        for (PcPower each : PcPower.values()) {
            WHOLE.put(each.label(c), each.icon);
        }
        madeFor = language;
    }
}
