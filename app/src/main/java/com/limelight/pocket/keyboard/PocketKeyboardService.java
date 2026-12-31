package com.limelight.pocket.keyboard;

import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import com.limelight.R;
import com.limelight.pocket.PocketPrefs;

/**
 * Pocket Nexus's keyboard for the controller, for every app (switch to it in Android's keyboard
 * settings): English and Arabic, laid out like the iPhone's, typed with the D-pad or the stick
 * and A, the way consoles do it. X deletes, Y is a space (twice: a full stop), L1 / R1 move the
 * cursor, L2 is shift, R2 the numbers and symbols, R3 moves the keyboard (middle, left, right),
 * Select the language, Start the field's own action (search, go, send...), B closes it. A
 * keyboard plugged in still types as usual.
 */
public class PocketKeyboardService extends InputMethodService implements KeyboardView.Listener {

    public static final String KEY_LANG = "pocket_kb_lang";
    public static final String KEY_SIZE = "pocket_kb_size";
    /** Where it sits: KeyboardView.DOCK_CENTER, DOCK_LEFT or DOCK_RIGHT. */
    public static final String KEY_DOCK = "pocket_kb_dock";
    /** Where it was moved to with the right stick (dp from its usual spot). */
    public static final String KEY_OFF_X = "pocket_kb_off_x";
    public static final String KEY_OFF_Y = "pocket_kb_off_y";
    /** The right stick past this moves the panel; full over, it crosses the screen in about a second. */
    static final float MOVE_DEADZONE = 0.2f;
    static final float MOVE_SPEED_DP = 900f;
    /** Holding a direction: the first step, then one step every... (ms). */
    static final int REPEAT_FIRST_MS = 260;
    static final int REPEAT_NEXT_MS = 70;
    /** The keys' height (small, medium, large), never more than about half the screen in all. */
    public static final int[] SIZES = {26, 30, 34};

    /**
     * Its settings. The keyboard runs in a process of its own (so typing into Pocket Nexus's own
     * screens never waits on itself), so they're read fresh from the file each time.
     */
    @SuppressWarnings("deprecation")
    static android.content.SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(c.getPackageName() + "_preferences", Context.MODE_MULTI_PROCESS);
    }

    /** The keys' height in dp (small, medium, large). */
    public static int keySizeDp(Context c) {
        int i = prefs(c).getInt(KEY_SIZE, 1);
        return SIZES[Math.max(0, Math.min(SIZES.length - 1, i))];
    }

    /** Asks it to show itself for the text field that is chosen now (the Android mouse's Y). */
    public static final String ACTION_SHOW = "com.limelight.pocket.keyboard.SHOW";
    /** It says so when it comes up and when it goes away. */
    public static final String ACTION_STATE = "com.limelight.pocket.keyboard.STATE";
    public static final String EXTRA_SHOWN = "shown";

    private final android.content.BroadcastReceiver asked = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context context, android.content.Intent intent) {
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                requestShowSelf(0);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        androidx.core.content.ContextCompat.registerReceiver(this, asked, new android.content.IntentFilter(ACTION_SHOW),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override
    public void onDestroy() {
        tell(false);
        try {
            unregisterReceiver(asked);
        } catch (RuntimeException ignored) {
        }
        super.onDestroy();
    }

    /** The Android mouse leaves the sticks and buttons to it while it is up. */
    private void tell(boolean shown) {
        sendBroadcast(new android.content.Intent(ACTION_STATE).setPackage(getPackageName())
                .putExtra(EXTRA_SHOWN, shown).addFlags(android.content.Intent.FLAG_RECEIVER_FOREGROUND));
    }

    /** The controller keyboard is the keyboard Android opens now (not just switched on). */
    public static boolean current(Context c) {
        try {
            String id = android.provider.Settings.Secure.getString(c.getContentResolver(),
                    android.provider.Settings.Secure.DEFAULT_INPUT_METHOD);
            return id != null && id.startsWith(c.getPackageName() + "/");
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** True when the keyboard is on in Android's settings (it can be picked). */
    public static boolean enabled(Context c) {
        try {
            InputMethodManager imm = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
            for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
                if (info.getPackageName().equals(c.getPackageName())) {
                    return true;
                }
            }
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    private KeyboardView view;
    private final Handler main = new Handler(Looper.getMainLooper());
    private int stickX;
    private int stickY;
    /** The D-pad when the controller reports it as a hat (the Retroid's does). */
    private int hatX;
    private int hatY;
    /** Controllers whose D-pad sends key presses of its own (their hat is then ignored). */
    private final java.util.Set<Integer> dpadKeyDevices = new java.util.HashSet<>();
    private final Runnable stickRepeat = new Runnable() {
        @Override
        public void run() {
            if (!step()) {
                return;
            }
            main.postDelayed(this, REPEAT_NEXT_MS);
        }
    };

    /** The right stick, eased (fine moves near the middle, fast at the edge). */
    private float moveX;
    private float moveY;
    private long moveLast;
    private final Runnable mover = new Runnable() {
        @Override
        public void run() {
            if (view == null || (moveX == 0f && moveY == 0f)) {
                return;
            }
            long now = android.os.SystemClock.uptimeMillis();
            float dt = moveLast == 0 ? 0.016f : Math.min(0.05f, (now - moveLast) / 1000f);
            moveLast = now;
            float speed = MOVE_SPEED_DP * getResources().getDisplayMetrics().density;
            view.nudge(moveX * speed * dt, moveY * speed * dt);
            refreshInsets();
            main.postDelayed(this, 16);
        }
    };

    /** A stick's reading past its dead zone, eased: 0 inside it, up to 1 (with its sign) at the edge. */
    static float stickCurve(float v) {
        float a = Math.abs(v);
        if (a <= MOVE_DEADZONE) {
            return 0f;
        }
        float f = Math.min(1f, (a - MOVE_DEADZONE) / (1f - MOVE_DEADZONE));
        return Math.signum(v) * (float) Math.pow(f, 1.7);
    }

    /** The right stick moves the panel anywhere on the screen (Z/RZ, or RX/RY on some pads). */
    private void rightStick(MotionEvent e) {
        int ax = MotionEvent.AXIS_Z;
        int ay = MotionEvent.AXIS_RZ;
        InputDevice dev = e.getDevice();
        if (dev != null && (dev.getMotionRange(MotionEvent.AXIS_Z) == null || dev.getMotionRange(MotionEvent.AXIS_RZ) == null)
                && dev.getMotionRange(MotionEvent.AXIS_RX) != null && dev.getMotionRange(MotionEvent.AXIS_RY) != null) {
            ax = MotionEvent.AXIS_RX;
            ay = MotionEvent.AXIS_RY;
        }
        float nx = stickCurve(e.getAxisValue(ax));
        float ny = stickCurve(e.getAxisValue(ay));
        boolean was = moveX != 0f || moveY != 0f;
        moveX = nx;
        moveY = ny;
        boolean now = nx != 0f || ny != 0f;
        if (now && !was) {
            moveLast = 0;
            view.setMoving(true);
            main.removeCallbacks(mover);
            main.post(mover);
        }
        else if (!now && was) {
            stopMoving();
        }
    }

    private void stopMoving() {
        moveX = 0f;
        moveY = 0f;
        main.removeCallbacks(mover);
        if (view != null) {
            view.setMoving(false);
            refreshInsets();
        }
    }

    /** One step the way the D-pad (or else the stick) points; false when neither does. */
    private boolean step() {
        boolean dpad = hatX != 0 || hatY != 0;
        int x = dpad ? hatX : stickX;
        int y = dpad ? hatY : stickY;
        if (view == null || (x == 0 && y == 0)) {
            return false;
        }
        if (x != 0) {
            view.moveH(x);
        }
        if (y != 0) {
            view.moveV(y);
        }
        click(AudioManager.FX_FOCUS_NAVIGATION_UP);
        return true;
    }

    /** A direction changed: a step now, then steps while it's held. */
    private void directionChanged() {
        main.removeCallbacks(stickRepeat);
        if (step()) {
            main.postDelayed(stickRepeat, REPEAT_FIRST_MS);
        }
    }

    @Override
    public View onCreateInputView() {
        view = new KeyboardView(this, this);
        edgeToEdge();
        return view;
    }

    /**
     * The keyboard floats over the app: its window is see-through round the panel, and no
     * black bar under it (Android's own back / switcher bar for keyboards is hidden).
     */
    private void edgeToEdge() {
        try {
            android.view.Window w = getWindow().getWindow();
            if (w == null) {
                return;
            }
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            w.setNavigationBarColor(android.graphics.Color.TRANSPARENT);
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                w.setNavigationBarContrastEnforced(false);
            }
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false);
                android.view.WindowInsetsController ic = w.getInsetsController();
                if (ic != null) {
                    ic.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    ic.hide(android.view.WindowInsets.Type.navigationBars());
                }
            }
            else {
                w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            }
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public void onWindowShown() {
        super.onWindowShown();
        tell(true);
        edgeToEdge();
        if (view != null) {
            view.animateIn();
        }
    }

    @Override
    public void onWindowHidden() {
        super.onWindowHidden();
        tell(false);
    }

    /**
     * Only the panel takes touches (the app shows, and can be touched, round it), and the app
     * makes room for the panel's height only.
     */
    @Override
    public void onComputeInsets(Insets outInsets) {
        super.onComputeInsets(outInsets);
        if (view == null || !view.isShown() || view.getWidth() == 0) {
            return;
        }
        int[] at = new int[2];
        view.getLocationInWindow(at);
        android.graphics.RectF p = view.panelRect();
        // The app makes room for the panel at its usual spot (never jumping round while it moves)
        int home = at[1] + Math.round(view.homeTop());
        outInsets.contentTopInsets = home;
        outInsets.visibleTopInsets = home;
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION;
        outInsets.touchableRegion.set(at[0] + Math.round(p.left), at[1] + Math.round(p.top),
                at[0] + Math.round(p.right), at[1] + Math.round(p.bottom));
    }

    /** Never Android's full screen text box above the keyboard (the panel shows the text). */
    @Override
    public void onUpdateExtractingVisibility(EditorInfo ei) {
        setExtractViewShown(false);
    }

    /** Never the full screen editor: the field shows in the keyboard's own top line. */
    @Override
    public boolean onEvaluateFullscreenMode() {
        return false;
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (view == null) {
            return;
        }
        view.reloadPrefs();
        view.setEnterLabel(enterLabel(info));
        view.setPlaceholder(info != null ? info.hintText : null);
        // A sentence starts with a capital where the field asks for it
        boolean caps = info != null && (info.inputType & InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0;
        view.setShift(caps && before(1).length() == 0);
        refreshPreview();
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        stickX = 0;
        stickY = 0;
        hatX = 0;
        hatY = 0;
        main.removeCallbacks(stickRepeat);
        stopMoving();
    }

    @Override
    public void onUpdateSelection(int oldSelStart, int oldSelEnd, int newSelStart, int newSelEnd,
                                  int candidatesStart, int candidatesEnd) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd);
        refreshPreview();
    }

    private String enterLabel(EditorInfo info) {
        if (info == null || (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
            return "";
        }
        switch (info.imeOptions & EditorInfo.IME_MASK_ACTION) {
            case EditorInfo.IME_ACTION_GO:
                return getString(R.string.pocket_kb_go);
            case EditorInfo.IME_ACTION_SEARCH:
                return getString(R.string.pocket_kb_search);
            case EditorInfo.IME_ACTION_SEND:
                return getString(R.string.pocket_kb_send);
            case EditorInfo.IME_ACTION_NEXT:
                return getString(R.string.pocket_kb_next);
            case EditorInfo.IME_ACTION_DONE:
                return getString(R.string.pocket_kb_done);
            default:
                return "";
        }
    }

    /** The panel moved: Android asks for its touch area again (a relayout does it). */
    private void refreshInsets() {
        if (view != null) {
            view.requestLayout();
            View root = view.getRootView();
            if (root != null) {
                root.requestLayout();
            }
        }
    }

    private CharSequence before(int n) {
        InputConnection ic = getCurrentInputConnection();
        CharSequence s = ic != null ? ic.getTextBeforeCursor(n, 0) : null;
        return s != null ? s : "";
    }

    private boolean isPassword() {
        EditorInfo info = getCurrentInputEditorInfo();
        if (info == null) {
            return false;
        }
        int cls = info.inputType & InputType.TYPE_MASK_CLASS;
        int var = info.inputType & InputType.TYPE_MASK_VARIATION;
        return (cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
                || (cls == InputType.TYPE_CLASS_NUMBER && var == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    }

    private void refreshPreview() {
        if (view == null) {
            return;
        }
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) {
            view.setPreview("", "", false);
            return;
        }
        CharSequence b = ic.getTextBeforeCursor(64, 0);
        CharSequence a = ic.getTextAfterCursor(32, 0);
        if (isPassword()) {
            // A password shows as dots here too
            b = b != null ? dots(b.length()) : "";
            a = a != null ? dots(a.length()) : "";
        }
        view.setPreview(b, a, true);
    }

    private static String dots(int n) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < n; i++) {
            s.append('•');
        }
        return s.toString();
    }

    private void click(int effect) {
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            am.playSoundEffect(effect, 0.35f);
        }
    }

    // ---- Keys ---------------------------------------------------------------------------

    @Override
    public void onKey(KeyboardView.Key key) {
        try {
            type(key);
        } catch (RuntimeException e) {
            // A field that went away mid-press: nothing to do (never a crash)
        }
    }

    private void type(KeyboardView.Key key) {
        InputConnection ic = getCurrentInputConnection();
        switch (key.type) {
            case KeyboardView.CHAR:
                if (ic != null) {
                    ic.commitText(key.text, 1);
                }
                view.typed();
                click(AudioManager.FX_KEYPRESS_STANDARD);
                break;
            case KeyboardView.SPACE:
                space();
                break;
            case KeyboardView.DELETE:
                delete();
                break;
            case KeyboardView.ENTER:
                enter();
                break;
            case KeyboardView.SHIFT:
                view.toggleShift();
                click(AudioManager.FX_KEYPRESS_STANDARD);
                break;
            case KeyboardView.SYMBOLS:
                view.toggleSymbols();
                click(AudioManager.FX_KEYPRESS_STANDARD);
                break;
            case KeyboardView.MORE:
                view.toggleMore();
                click(AudioManager.FX_KEYPRESS_STANDARD);
                break;
            case KeyboardView.EMOJI:
                view.toggleEmoji();
                click(AudioManager.FX_KEYPRESS_STANDARD);
                break;
            case KeyboardView.LANGUAGE:
                switchLanguage();
                break;
            case KeyboardView.LEFT:
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT);
                break;
            case KeyboardView.RIGHT:
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT);
                break;
            default:
                break;
        }
        view.press();
        refreshPreview();
    }

    /** A space; twice after a word, a full stop and a space (as on the iPhone). */
    private void space() {
        InputConnection ic = getCurrentInputConnection();
        click(AudioManager.FX_KEYPRESS_SPACEBAR);
        if (ic == null) {
            return;
        }
        CharSequence two = ic.getTextBeforeCursor(2, 0);
        if (two != null && two.length() == 2 && two.charAt(1) == ' ' && Character.isLetterOrDigit(two.charAt(0))
                && plainText()) {
            ic.deleteSurroundingText(1, 0);
            ic.commitText(". ", 1);
        }
        else {
            ic.commitText(" ", 1);
        }
    }

    /** Words (not a password, an address or a number): a double space can be a full stop. */
    private boolean plainText() {
        EditorInfo info = getCurrentInputEditorInfo();
        if (info == null || isPassword()) {
            return false;
        }
        int cls = info.inputType & InputType.TYPE_MASK_CLASS;
        int var = info.inputType & InputType.TYPE_MASK_VARIATION;
        return cls == InputType.TYPE_CLASS_TEXT && var != InputType.TYPE_TEXT_VARIATION_URI
                && var != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                && var != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS;
    }

    private void delete() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) {
            return;
        }
        CharSequence selected = ic.getSelectedText(0);
        if (selected != null && selected.length() > 0) {
            ic.commitText("", 1);
        }
        else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        }
        click(AudioManager.FX_KEYPRESS_DELETE);
    }

    private void enter() {
        InputConnection ic = getCurrentInputConnection();
        EditorInfo info = getCurrentInputEditorInfo();
        click(AudioManager.FX_KEYPRESS_RETURN);
        if (ic == null) {
            return;
        }
        int action = info != null ? info.imeOptions & EditorInfo.IME_MASK_ACTION : EditorInfo.IME_ACTION_NONE;
        boolean noAction = info == null || (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
                || action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED;
        if (noAction) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        }
        else {
            ic.performEditorAction(action);
        }
    }

    private void switchLanguage() {
        String next = "ar".equals(view.language()) ? "en" : "ar";
        view.setLanguage(next);
        prefs(this).edit().putString(KEY_LANG, next).apply();
        click(AudioManager.FX_KEYPRESS_STANDARD);
    }

    private static boolean fromController(KeyEvent e) {
        int s = e.getSource();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (s & InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD
                || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                || KeyEvent.isGamepadButton(e.getKeyCode());
    }

    /** The controller's buttons while the keyboard shows (a real keyboard's keys pass on). */
    private boolean ours(int keyCode, KeyEvent e) {
        if (view == null || !isInputViewShown()) {
            return false;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BUTTON_X:
            case KeyEvent.KEYCODE_BUTTON_Y:
            case KeyEvent.KEYCODE_BUTTON_L1:
            case KeyEvent.KEYCODE_BUTTON_R1:
            case KeyEvent.KEYCODE_BUTTON_L2:
            case KeyEvent.KEYCODE_BUTTON_R2:
            case KeyEvent.KEYCODE_BUTTON_THUMBL:
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
            case KeyEvent.KEYCODE_BUTTON_SELECT:
            case KeyEvent.KEYCODE_BUTTON_START:
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                return fromController(e);
            default:
                return false;
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!ours(keyCode, event)) {
            return super.onKeyDown(keyCode, event);
        }
        if (keyCode >= KeyEvent.KEYCODE_DPAD_UP && keyCode <= KeyEvent.KEYCODE_DPAD_RIGHT) {
            // This controller's D-pad sends keys: its hat (if it has one too) is not used
            dpadKeyDevices.add(event.getDeviceId());
        }
        try {
            return button(keyCode, event);
        } catch (RuntimeException e) {
            return true;
        }
    }

    private boolean button(int keyCode, KeyEvent event) {
        boolean first = event.getRepeatCount() == 0;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                view.moveV(-1);
                click(AudioManager.FX_FOCUS_NAVIGATION_UP);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                view.moveV(1);
                click(AudioManager.FX_FOCUS_NAVIGATION_DOWN);
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                view.moveH(-1);
                click(AudioManager.FX_FOCUS_NAVIGATION_LEFT);
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                view.moveH(1);
                click(AudioManager.FX_FOCUS_NAVIGATION_RIGHT);
                break;
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_DPAD_CENTER: {
                KeyboardView.Key k = view.selected();
                if (k != null && (first || k.type == KeyboardView.CHAR || k.type == KeyboardView.DELETE
                        || k.type == KeyboardView.SPACE || k.type == KeyboardView.LEFT || k.type == KeyboardView.RIGHT)) {
                    onKey(k);
                }
                break;
            }
            case KeyEvent.KEYCODE_BUTTON_X:
                delete();
                view.press(KeyboardView.DELETE);
                refreshPreview();
                break;
            case KeyEvent.KEYCODE_BUTTON_Y:
                space();
                view.press(KeyboardView.SPACE);
                refreshPreview();
                break;
            case KeyEvent.KEYCODE_BUTTON_L1:
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_LEFT);
                break;
            case KeyEvent.KEYCODE_BUTTON_R1:
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_RIGHT);
                break;
            case KeyEvent.KEYCODE_BUTTON_L2:
            case KeyEvent.KEYCODE_BUTTON_THUMBL:
                if (first) {
                    view.toggleShift();
                    view.press(KeyboardView.SHIFT);
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_R2:
                if (first) {
                    view.toggleSymbols();
                    view.press(KeyboardView.SYMBOLS);
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
                if (first) {
                    // Back to its usual spot (the right stick moves it anywhere)
                    view.recenter();
                    view.post(this::refreshInsets);
                    view.postDelayed(this::refreshInsets, 380);
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_SELECT:
                if (first) {
                    switchLanguage();
                    view.press(KeyboardView.LANGUAGE);
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_START:
                if (first) {
                    enter();
                    view.press(KeyboardView.ENTER);
                    refreshPreview();
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_B:
                if (first) {
                    requestHideSelf(0);
                }
                break;
            default:
                break;
        }
        return true;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (ours(keyCode, event)) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    /** The left stick moves round the keys too (and keeps moving while it's held); the right one moves the keyboard. */
    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (view == null || !isInputViewShown()
                || (event.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK) {
            return super.onGenericMotionEvent(event);
        }
        rightStick(event);
        float x = event.getAxisValue(MotionEvent.AXIS_X);
        float y = event.getAxisValue(MotionEvent.AXIS_Y);
        float hx = event.getAxisValue(MotionEvent.AXIS_HAT_X);
        float hy = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        if (!dpadKeyDevices.contains(event.getDeviceId())) {
            // The D-pad as a hat (no key presses come for it while this takes the motion):
            // it moves round the keys here, a step at a press and steps while it's held
            int nhx = hx > 0.5f ? 1 : hx < -0.5f ? -1 : 0;
            int nhy = hy > 0.5f ? 1 : hy < -0.5f ? -1 : 0;
            if (nhx != hatX || nhy != hatY) {
                hatX = nhx;
                hatY = nhy;
                directionChanged();
                return true;
            }
            if (nhx != 0 || nhy != 0) {
                return true;
            }
        }
        int nx = x > 0.6f ? 1 : x < -0.6f ? -1 : 0;
        int ny = y > 0.6f ? 1 : y < -0.6f ? -1 : 0;
        if (Math.abs(x) > Math.abs(y)) {
            ny = 0;
        }
        else {
            nx = 0;
        }
        if (nx != stickX || ny != stickY) {
            stickX = nx;
            stickY = ny;
            directionChanged();
        }
        return true;
    }
}
