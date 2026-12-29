package com.limelight;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;

import java.util.Arrays;
import java.util.List;

/**
 * Hands the keys Android keeps for itself (Home, the Xiaomi Esc) to the stream.
 *
 * Android sends every key press of every app through a service that filters keys, and waits for
 * its answer before the app gets it. So this one filters only while it has a use: while a stream
 * is the screen in front, or while the button tester or a Home capture listens. Everywhere else
 * (the launcher, Android games, emulators) keys go straight to the app, with no delay added.
 */
public class KeyboardAccessibilityService extends AccessibilityService {

    /** Artemis Pocket: the button tester listens here to show what the service receives. */
    public interface KeyTestListener {
        void onServiceKeyEvent(KeyEvent event);
    }

    private static volatile KeyTestListener keyTestListener;
    private static volatile boolean streamInFront;
    private static KeyboardAccessibilityService running;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private Boolean filtering;

    /** The stream became (or stopped being) the screen in front. */
    public static void setStreamInFront(boolean inFront) {
        streamInFront = inFront;
        refresh();
    }

    /** A tester or capture wants the keys the service receives, Home included. */
    public static void startKeyTest(KeyTestListener listener) {
        keyTestListener = listener;
        refresh();
    }

    public static void stopKeyTest(KeyTestListener listener) {
        if (keyTestListener == listener) {
            keyTestListener = null;
            refresh();
        }
    }

    static boolean wantsKeys() {
        return streamInFront || keyTestListener != null;
    }

    private static void refresh() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(KeyboardAccessibilityService::refresh);
            return;
        }
        KeyboardAccessibilityService service = running;
        if (service != null) {
            service.filterKeys(wantsKeys());
        }
    }

    private void filterKeys(boolean filter) {
        if (filtering != null && filtering == filter) {
            return;
        }
        AccessibilityServiceInfo info = new AccessibilityServiceInfo();
        info.packageNames = null;
        // No events from other apps are needed: the rarest type, so apps send next to nothing
        info.eventTypes = AccessibilityEvent.TYPE_ANNOUNCEMENT;
        info.notificationTimeout = 100;
        info.flags = filter ? AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                : AccessibilityServiceInfo.DEFAULT;
        // Not a screen reader: apps that look for one must not change how they behave
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        try {
            setServiceInfo(info);
            filtering = filter;
        } catch (RuntimeException e) {
            LimeLog.warning("Keyboard service: " + e);
        }
    }

    //不屏蔽的按键列表
    private final static List BLACKLIST_KEYS = Arrays.asList(
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_POWER
    );

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        if (!wantsKeys()) {
            return false;
        }
        KeyTestListener test = keyTestListener;
        if (test != null) {
            test.onServiceKeyEvent(event);
            // Keep Home inside the tester instead of leaving to the launcher
            return event.getKeyCode() == KeyEvent.KEYCODE_HOME;
        }

        int action = event.getAction();
        int keyCode = event.getKeyCode();
//        Toast.makeText(getApplicationContext(),"scancode:"+event.getScanCode()+",code:"+event.getKeyCode(),Toast.LENGTH_LONG).show();
        //主要解决系统自带快捷键在pc端无法使用问题 home键 scancode=172 code- 3
        // Artemis Pocket: while a dialog (classic menu, quit, mouse mode...) covers the stream, the
        // stream window loses focus and the keys must go to that dialog instead of the PC.
        if (Game.instance != null && Game.instance.connected && Game.instance.hasWindowFocus()
                && !BLACKLIST_KEYS.contains(keyCode)) {

            if (action == KeyEvent.ACTION_DOWN) {
                //fix 小米平板esc键按钮映射错误 KEYCODE_BACK=4
                if(event.getScanCode()==1){
                    Game.instance.handleKeyDown(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE));
                    return true;
                }
                Game.instance.handleKeyDown(event);
                return true;
            } else if (action == KeyEvent.ACTION_UP) {
                //fix 小米平板esc键按钮映射错误 KEYCODE_BACK=4
                if(event.getScanCode()==1){
                    Game.instance.handleKeyUp(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE));
                    return true;
                }
                Game.instance.handleKeyUp(event);
                return true;
            }
        }

        return super.onKeyEvent(event);
    }

    @Override
    public void onServiceConnected() {
        LimeLog.info("Keyboard service is connected");
        running = this;
        filtering = null;
        filterKeys(wantsKeys());
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (running == this) {
            running = null;
        }
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        if (running == this) {
            running = null;
        }
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent accessibilityEvent) {
    }
    @Override
    public void onInterrupt() {

    }

}