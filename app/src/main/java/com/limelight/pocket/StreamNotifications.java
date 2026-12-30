package com.limelight.pocket;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.Map;

/**
 * The handheld's own notifications (a message on Discord, WhatsApp...) shown over the game while
 * streaming, as a notice at the top: the app's icon, who it is from and what it says. Android
 * only hands them over once the user allows notification access for Pocket Nexus.
 */
public class StreamNotifications extends NotificationListenerService {
    private static final String KEY_SHOW = "pocket_notif_show";
    private static final String KEY_TEXT = "pocket_notif_text";

    /** The stream, while it is up: where a notification goes. */
    public interface Listener {
        void onNotification(Drawable icon, String title, String text);
    }

    private static volatile Listener listener;

    public static void setListener(Listener l) {
        listener = l;
    }

    public static boolean enabled(Context context) {
        return PocketPrefs.prefs(context).getBoolean(KEY_SHOW, false);
    }

    public static void setEnabled(Context context, boolean on) {
        PocketPrefs.prefs(context).edit().putBoolean(KEY_SHOW, on).apply();
    }

    /** Show what the message says (on), or only who it is from (off: for privacy). */
    public static boolean showText(Context context) {
        return PocketPrefs.prefs(context).getBoolean(KEY_TEXT, true);
    }

    public static void setShowText(Context context, boolean on) {
        PocketPrefs.prefs(context).edit().putBoolean(KEY_TEXT, on).apply();
    }

    /** Whether the user has allowed notification access for this app. */
    public static boolean hasAccess(Context context) {
        String enabled = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
        if (enabled == null) {
            return false;
        }
        String mine = new ComponentName(context, StreamNotifications.class).flattenToString();
        for (String entry : enabled.split(":")) {
            if (entry.equals(mine)) {
                return true;
            }
        }
        return false;
    }

    /** The system page where notification access is allowed (this app's own, where Android has one). */
    public static Intent accessSettings(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                            new ComponentName(context, StreamNotifications.class).flattenToString());
        }
        return new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS");
    }

    /** "WhatsApp · Ahmad", or just the app when the sender is the app itself. */
    static String titleFor(String app, String sender) {
        if (sender == null || sender.trim().isEmpty() || sender.equals(app)) {
            return app;
        }
        return app + "  \u00b7  " + sender.trim();
    }

    private final Map<String, String> lastText = new HashMap<>();
    private final Map<String, String> labels = new HashMap<>();

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        Listener l = listener;
        if (l == null || sbn == null || !enabled(this)) {
            return;
        }
        Notification n = sbn.getNotification();
        if (n == null || sbn.isOngoing() || !sbn.isClearable() || getPackageName().equals(sbn.getPackageName())) {
            return;
        }
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
            return; // the "3 new messages" summary: the messages come on their own
        }
        String category = n.category;
        if (Notification.CATEGORY_TRANSPORT.equals(category) || Notification.CATEGORY_PROGRESS.equals(category)
                || Notification.CATEGORY_SERVICE.equals(category) || Notification.CATEGORY_SYSTEM.equals(category)) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Silent ones (low importance) stay silent
            RankingMap map = getCurrentRanking();
            Ranking ranking = new Ranking();
            if (map != null && map.getRanking(sbn.getKey(), ranking)
                    && ranking.getImportance() < NotificationManager.IMPORTANCE_DEFAULT) {
                return;
            }
        }
        Bundle extras = n.extras;
        if (extras == null) {
            return;
        }
        CharSequence title = extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = extras.getCharSequence(Notification.EXTRA_TEXT);
        if (text == null) {
            text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
        }
        if (title == null && text == null) {
            return;
        }
        // The same notification updated with the same words (a refresh) is not news
        String words = (title != null ? title : "") + "\n" + (text != null ? text : "");
        if (words.equals(lastText.put(sbn.getKey(), words))) {
            return;
        }
        if (lastText.size() > 64) {
            lastText.clear();
        }
        String pkg = sbn.getPackageName();
        String app = appLabel(pkg);
        Drawable icon = null;
        try {
            icon = getPackageManager().getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        String shown = showText(this) && text != null ? text.toString() : null;
        l.onNotification(icon, titleFor(app, title != null ? title.toString() : null), shown);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        if (sbn != null) {
            lastText.remove(sbn.getKey());
        }
    }

    private String appLabel(String pkg) {
        String label = labels.get(pkg);
        if (label == null) {
            try {
                PackageManager pm = getPackageManager();
                ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
                label = pm.getApplicationLabel(info).toString();
            } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                label = pkg;
            }
            labels.put(pkg, label);
        }
        return label;
    }
}
