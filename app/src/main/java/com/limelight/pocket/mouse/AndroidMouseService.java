package com.limelight.pocket.mouse;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.SparseBooleanArray;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;

import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.keyboard.PocketKeyboardService;

/**
 * What Android needs to let the mouse tap the screen and hear its shortcut in every app.
 *
 * It is a service of its own, apart from the one for the Home button: Android passes every touch,
 * stick and button of the whole handheld through its accessibility filter for as long as a service
 * that can tap is allowed, so only those who want the mouse have that. The buttons are asked for
 * only while the mouse or its shortcut needs them, and never in a stream. It is told nothing of
 * what is on the screen.
 */
@RequiresApi(Build.VERSION_CODES.N)
public class AndroidMouseService extends AccessibilityService implements AndroidMouse.Hands {

    public static final String KEY_SHORTCUT = "pocket_amouse_shortcut";
    public static final String KEY_SPEED = "pocket_amouse_speed";
    public static final String KEY_SIZE = "pocket_amouse_size";
    static final String KEY_SEEN = "pocket_amouse_seen";
    public static final int[] SPEEDS = {40, 60, 80, 100, 125, 150, 200};

    private static AndroidMouseService running;
    private static boolean streamInFront;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final MouseShortcut shortcut = new MouseShortcut();
    /** Buttons whose press went to the app: their release goes there too. */
    private final SparseBooleanArray theirs = new SparseBooleanArray();
    private final Runnable hold = AndroidMouseService::toggle;
    private AndroidMouse mouse;
    private Boolean filtering;

    private final BroadcastReceiver told = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (mouse == null || !mouse.isOn()) {
                return;
            }
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                turn(false);
            }
            else {
                mouse.keyboard(intent.getBooleanExtra(PocketKeyboardService.EXTRA_SHOWN, false));
            }
        }
    };

    /** The size of the pointer for a setting (small, medium, large). */
    static float sizeOf(int setting) {
        return setting <= 0 ? 0.85f : setting == 1 ? 1.1f : 1.5f;
    }

    /** This Android can have it (a finger that stays down needs Android 8). */
    public static boolean supported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O;
    }

    /** It is allowed in Android's accessibility settings. */
    public static boolean allowed(Context context) {
        String enabled = Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) {
            return false;
        }
        ComponentName me = new ComponentName(context, AndroidMouseService.class);
        for (String one : enabled.split(":")) {
            if (me.equals(ComponentName.unflattenFromString(one))) {
                return true;
            }
        }
        return false;
    }

    public static boolean isOn() {
        return running != null && running.mouse != null && running.mouse.isOn();
    }

    /** Switches the mouse on or off; false when its service isn't there to do it. */
    public static boolean toggle() {
        if (running == null || running.mouse == null) {
            return false;
        }
        running.turn(!isOn());
        return true;
    }

    /** The shortcut, the speed or the size was changed in Settings. */
    public static void settingsChanged() {
        if (running != null) {
            if (running.mouse != null) {
                running.mouse.readPrefs(PocketPrefs.prefs(running));
            }
            running.shortcut.forget();
            running.listen();
        }
    }

    /** In a stream the sticks and buttons are the PC's (which has a mouse mode of its own). */
    public static void setStreamInFront(boolean inFront) {
        streamInFront = inFront;
        if (running != null) {
            if (inFront) {
                running.turn(false);
            }
            running.listen();
        }
    }

    private void turn(boolean on) {
        main.removeCallbacks(hold);
        if (mouse == null || on == mouse.isOn()) {
            return;
        }
        if (on) {
            mouse.start();
        }
        else {
            mouse.stop();
        }
        listen();
    }

    private int chosenShortcut() {
        return PocketPrefs.prefs(this).getInt(KEY_SHORTCUT, MouseShortcut.STICKS);
    }

    /** Asks for the buttons only while there is a use for them. */
    private void listen() {
        boolean wants = !streamInFront && (chosenShortcut() != MouseShortcut.OFF || mouse != null && mouse.isOn());
        if (filtering != null && filtering == wants) {
            return;
        }
        AccessibilityServiceInfo info = new AccessibilityServiceInfo();
        // Nothing on the screen is of interest: the rarest kind of event, so apps send next to none
        info.eventTypes = AccessibilityEvent.TYPE_ANNOUNCEMENT;
        info.notificationTimeout = 100;
        info.flags = wants ? AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS : AccessibilityServiceInfo.DEFAULT;
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        try {
            setServiceInfo(info);
            filtering = wants;
        } catch (RuntimeException e) {
            LimeLog.warning("Android mouse: " + e);
        }
    }

    @Override
    public void onServiceConnected() {
        running = this;
        filtering = null;
        if (supported() && mouse == null) {
            mouse = new AndroidMouse(this, this);
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            filter.addAction(PocketKeyboardService.ACTION_STATE);
            ContextCompat.registerReceiver(this, told, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        }
        listen();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        end();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        end();
        super.onDestroy();
    }

    private void end() {
        main.removeCallbacksAndMessages(null);
        if (mouse != null) {
            mouse.stop();
            mouse = null;
            try {
                unregisterReceiver(told);
            } catch (RuntimeException ignored) {
            }
        }
        if (running == this) {
            running = null;
        }
    }

    @Override
    public boolean onKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (streamInFront) {
            return false;
        }
        if (e.getRepeatCount() == 0) {
            shortcut.key(code, down);
            int which = chosenShortcut();
            main.removeCallbacks(hold);
            if (shortcut.held(which)) {
                main.postDelayed(hold, MouseShortcut.holdMs(which));
            }
        }
        if (!down && theirs.get(code)) {
            theirs.delete(code);
            return false;
        }
        boolean taken = mouse != null && mouse.key(code, down, e.getRepeatCount() > 0);
        if (down && !taken) {
            theirs.put(code, true);
        }
        return taken;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    // ---- What the mouse asks for -----------------------------------------------------------

    @Override
    public boolean touch(GestureDescription gesture, GestureResultCallback done) {
        try {
            return dispatchGesture(gesture, done, main);
        } catch (RuntimeException e) {
            LimeLog.warning("Android mouse: " + e);
            return false;
        }
    }

    @Override
    public void back() {
        performGlobalAction(GLOBAL_ACTION_BACK);
    }

    @Override
    public boolean keyboard() {
        if (!PocketKeyboardService.current(this)) {
            return false;
        }
        sendBroadcast(new Intent(PocketKeyboardService.ACTION_SHOW).setPackage(getPackageName())
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
        return true;
    }

    @Override
    public String offWith() {
        return shortcutName(this, chosenShortcut());
    }

    /** The buttons and what they do, as the note at the foot of the screen shows them. */
    public static String[] hints(Context c, int which) {
        return AndroidMouse.hints(c, shortcutName(c, which));
    }

    /** A shortcut in words; null: none. */
    static String shortcutName(Context c, int which) {
        switch (which) {
            case MouseShortcut.STICKS:
                return "L3+R3";
            case MouseShortcut.START:
                return "START";
            case MouseShortcut.SELECT:
                return "SELECT";
            default:
                return null;
        }
    }

    /** Folds Android's quick panel away (the mouse was switched on from there). */
    static void closePanel() {
        if (running != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            running.performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
        }
    }
}
