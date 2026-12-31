package com.limelight.pocket.mouse;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.SparseBooleanArray;
import android.view.InputDevice;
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

    /** What it is: a real mouse where the handheld lets one be made, or a finger. */
    public static final String KEY_KIND = "pocket_amouse_kind";
    public static final int KIND_REAL = 0;
    public static final int KIND_TOUCH = 1;
    public static final String KEY_SHORTCUT = "pocket_amouse_shortcut";
    public static final String KEY_SPEED = "pocket_amouse_speed";
    /** The stick that moves it (0: the left one); the other one scrolls. */
    public static final String KEY_STICK = "pocket_amouse_stick";
    public static final String KEY_SIZE = "pocket_amouse_size";
    static final String KEY_SEEN = "pocket_amouse_seen";
    static final String KEY_SEEN_REAL = "pocket_amouse_seen_real";
    public static final int[] SPEEDS = {40, 60, 80, 100, 125, 150, 200};
    private static final int TWICE_MS = 260;

    private static AndroidMouseService running;
    private static boolean streamInFront;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final MouseShortcut shortcut = new MouseShortcut();
    /** Buttons that are down, and whether their press was the mouse's: their release goes the same way. */
    private final SparseBooleanArray taken = new SparseBooleanArray();
    private final Runnable hold = AndroidMouseService::toggle;
    private AndroidMouse mouse;
    private RealMouse real;
    private boolean realWanted;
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

    /** Whether it should be a real one (it is the finger until that works). */
    public static boolean wantsReal(Context context) {
        return PocketPrefs.prefs(context).getInt(KEY_KIND, KIND_REAL) == KIND_REAL;
    }

    /** Switches the mouse on or off; false when its service isn't there to do it. */
    public static boolean toggle() {
        if (running == null || running.mouse == null) {
            return false;
        }
        running.turn(!isOn());
        return true;
    }

    /** Something about it was changed in Settings. */
    public static void settingsChanged() {
        if (running != null) {
            if (running.mouse != null) {
                running.mouse.readPrefs(PocketPrefs.prefs(running));
                running.settle();
            }
            running.shortcut.forget();
            running.listen();
        }
    }

    /** While it is on it becomes the kind that was chosen now. */
    private void settle() {
        boolean wants = wantsReal(this);
        if (!mouse.isOn() || wants == realWanted) {
            return;
        }
        realWanted = wants;
        if (wants) {
            real.show();
        }
        else {
            real.hide();
            mouse.use(null, 0);
        }
    }

    /** There may be a real mouse now where there was none: a try went well, or Shizuku said yes. */
    public static void tryAgain() {
        if (running != null && running.mouse != null && isOn() && running.realWanted && !running.mouse.isReal()) {
            running.real.show();
        }
    }

    private void heard(RealMouse.Link link, String wrong) {
        if (mouse != null && mouse.isOn()) {
            mouse.use(link, link != null ? 0 : mouse.isReal() ? R.string.pocket_am_real_lost : R.string.pocket_am_no_real);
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
            realWanted = wantsReal(this);
            if (mouse.start(realWanted) && realWanted) {
                real.show();
            }
        }
        else {
            mouse.stop();
            real.hide();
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
            real = new RealMouse(this, this::heard);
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
            real.close();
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
        InputDevice from = e.getDevice();
        if (streamInFront || from != null && Uhid.KEYS_NAME.equals(from.getName())) {
            return false; // (the second are the keys that the real mouse presses itself)
        }
        int code = AndroidMouse.codeOf(this, e);
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (e.getRepeatCount() == 0) {
            shortcut.key(code, down);
            int which = chosenShortcut();
            main.removeCallbacks(hold);
            if (shortcut.held(which)) {
                main.postDelayed(hold, MouseShortcut.holdMs(which));
            }
        }
        int known = taken.indexOfKey(code);
        if (known >= 0 && !(down && e.getRepeatCount() == 0)) {
            // Held on, or let go: as it was with the press, whatever was switched since
            boolean mine = taken.valueAt(known);
            if (!down) {
                taken.delete(code);
            }
            if (mine && mouse != null) {
                mouse.key(code, down, down);
            }
            return mine;
        }
        boolean mine = mouse != null && mouse.key(code, down, e.getRepeatCount() > 0);
        if (down) {
            taken.put(code, mine);
        }
        return mine;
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
    public void does(MouseAction action) {
        switch (action) {
            case BACK:
                performGlobalAction(GLOBAL_ACTION_BACK);
                break;
            case HOME:
                performGlobalAction(GLOBAL_ACTION_HOME);
                break;
            case RECENTS:
                performGlobalAction(GLOBAL_ACTION_RECENTS);
                break;
            case LAST_APP:
                // Twice in a row goes to the app before
                performGlobalAction(GLOBAL_ACTION_RECENTS);
                main.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_RECENTS), TWICE_MS);
                break;
            case NOTIFICATIONS:
                performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
                break;
            case QUICK_PANEL:
                performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS);
                break;
            case SPLIT:
                performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
                break;
            case POWER:
                performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
                break;
            case SCREENSHOT:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT);
                }
                break;
            case LOCK:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                }
                break;
            case VOLUME_UP:
                volume(AudioManager.ADJUST_RAISE);
                break;
            case VOLUME_DOWN:
                volume(AudioManager.ADJUST_LOWER);
                break;
            case MUTE:
                volume(AudioManager.ADJUST_TOGGLE_MUTE);
                break;
            case PLAY_PAUSE:
                media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                break;
            case NEXT_TRACK:
                media(KeyEvent.KEYCODE_MEDIA_NEXT);
                break;
            case PREV_TRACK:
                media(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                break;
            default:
                break;
        }
    }

    private void volume(int how) {
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        try {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, how, AudioManager.FLAG_SHOW_UI);
        } catch (RuntimeException e) {
            LimeLog.warning("Android mouse: " + e);
        }
    }

    private void media(int key) {
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
    }

    @Override
    public void off() {
        main.post(() -> turn(false)); // (the button that said so is still being dealt with)
    }

    @Override
    public void swap() {
        PocketPrefs.prefs(this).edit().putInt(KEY_KIND, wantsReal(this) ? KIND_TOUCH : KIND_REAL).apply();
        main.post(AndroidMouseService::settingsChanged);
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

    /** The buttons and what they do, as the note at the foot of the screen shows them; all: every one. */
    public static String[] hints(Context c, boolean real, int which, boolean all) {
        return AndroidMouse.hints(c, real, shortcutName(c, which), all);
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
