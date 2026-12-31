package com.limelight.pocket.mouse;

import android.app.Activity;
import android.os.Bundle;

import com.limelight.pocket.QuickSettingsActivity;

/** What the mouse's icon on the home screen opens: it switches the mouse and is gone again. */
public class MouseToggleActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!AndroidMouseService.supported() || !AndroidMouseService.toggle()) {
            startActivity(QuickSettingsActivity.mousePage(this));
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
