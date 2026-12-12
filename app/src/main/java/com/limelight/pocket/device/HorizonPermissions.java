package com.limelight.pocket.device;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.limelight.R;
import com.limelight.pocket.PocketMic;

/** Read current grants; open Android's own settings only on an explicit user action. */
public final class HorizonPermissions {
    private HorizonPermissions() {}

    public enum Capability {
        MICROPHONE(R.string.horizon_perm_mic, R.string.horizon_perm_mic_desc),
        BLUETOOTH_DETAILS(R.string.horizon_perm_bluetooth, R.string.horizon_perm_bluetooth_desc);

        public final int title, description;
        Capability(int title, int description) {
            this.title = title;
            this.description = description;
        }
    }

    public static int status(Context context, Capability capability) {
        try {
            boolean granted;
            switch (capability) {
                case MICROPHONE:
                    granted = PocketMic.hasPermission(context);
                    break;
                case BLUETOOTH_DETAILS:
                    String permission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            ? Manifest.permission.BLUETOOTH_CONNECT : Manifest.permission.BLUETOOTH;
                    granted = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED;
                    break;
                default:
                    return R.string.horizon_perm_unavailable;
            }
            return granted ? R.string.horizon_perm_granted : R.string.horizon_perm_missing;
        } catch (RuntimeException e) {
            return R.string.horizon_perm_unavailable;
        }
    }

    static Intent settingsIntent(Context context, Capability capability) {
        Uri ownPackage = Uri.parse("package:" + context.getPackageName());
        switch (capability) {
            case MICROPHONE:
            case BLUETOOTH_DETAILS:
                return new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, ownPackage);
            default: return null;
        }
    }

    public static void open(Activity activity, Capability capability) {
        try {
            Intent intent = settingsIntent(activity, capability);
            if (intent != null) {
                activity.startActivity(intent);
                return;
            }
        } catch (RuntimeException ignored) { }
        Toast.makeText(activity, R.string.horizon_perm_unavailable, Toast.LENGTH_SHORT).show();
    }
}
