package com.limelight.pocket.mouse;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import androidx.annotation.RequiresApi;

import com.limelight.pocket.QuickSettingsActivity;

/** The mouse in Android's quick panel: on and off, or on to its settings while it isn't allowed. */
@RequiresApi(Build.VERSION_CODES.N)
public class MouseTile extends TileService {

    @Override
    public void onStartListening() {
        show();
    }

    private void show() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        // (never greyed out: a tap then opens the setting it needs)
        tile.setState(AndroidMouseService.isOn() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation")
    @Override
    public void onClick() {
        if (AndroidMouseService.toggle()) {
            show();
            AndroidMouseService.closePanel();
            return;
        }
        Intent page = QuickSettingsActivity.mousePage(this);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, page,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        }
        else {
            startActivityAndCollapse(page);
        }
    }
}
