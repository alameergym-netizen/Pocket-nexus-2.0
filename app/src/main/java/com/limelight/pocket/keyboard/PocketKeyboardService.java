package com.limelight.pocket.keyboard;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;

import com.limelight.R;
import com.limelight.pocket.ui.PocketMotion;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pocket Nexus's keyboard for the controller, for every app (switch to it in Android's keyboard
 * settings): English and Arabic, laid out like the iPhone's, typed with the D-pad or the stick
 * and A, the way consoles do it. It suggests the word being typed and the next one (L3 takes the
 * first, X right after it brings back what was typed), and keeps what was copied so it can be
 * pasted again. A held opens a letter's number and its other forms. X deletes (held: whole words),
 * Y is a space (twice: a full stop), L1 / R1 move
 * the cursor, L2 is shift, R2 the numbers and symbols, the right stick moves the keyboard, R3
 * puts it back and (held) lets the stick change its size, Select the language, Start the field's own action (search, go, send...), B closes
 * it. A keyboard plugged in still types as usual.
 */
public class PocketKeyboardService extends InputMethodService implements KeyboardView.Listener, Field.Phone {

    public static final String KEY_LANG = "pocket_kb_lang";
    /** Its size (KeyboardPlace.SMALL...); for a TV these four have a key of their own, "..._tv". */
    public static final String KEY_SIZE = "pocket_kb_size";
    /** The size it was dragged to (dp), when it is none of the three. */
    public static final String KEY_WIDTH = "pocket_kb_w";
    public static final String KEY_HEIGHT = "pocket_kb_h";
    /** Where it sits: KeyboardView.DOCK_CENTER, DOCK_LEFT or DOCK_RIGHT. */
    public static final String KEY_DOCK = "pocket_kb_dock";
    /** Where it was moved to with the right stick (dp from its usual spot). */
    public static final String KEY_OFF_X = "pocket_kb_off_x";
    public static final String KEY_OFF_Y = "pocket_kb_off_y";
    /** Suggestions: SUGGEST_OFF, SUGGEST_ON, or SUGGEST_LEARN (from what is typed, too). */
    public static final String KEY_SUGGEST = "pocket_kb_suggest";
    public static final int SUGGEST_OFF = 0;
    public static final int SUGGEST_ON = 1;
    public static final int SUGGEST_LEARN = 2;
    /** Keeps what is copied, to paste it again. */
    public static final String KEY_CLIPS = "pocket_kb_clips";

    /** Its own things, never part of a backup of the settings: emoji used, words learned, texts pinned. */
    private static final String OWN = "pocket_keyboard";
    private static final String OWN_WORDS = "pocket_keyboard_words";
    private static final String OWN_CLIPS = "pocket_keyboard_clips";
    private static final String KEY_SAVED = "saved";
    private static final String KEY_GREETED = "greeted";
    /** The first few times it says what the buttons do. */
    private static final int GREETINGS = 6;
    /** The right stick past this moves the panel; full over, it crosses the screen in about a second. */
    static final float MOVE_DEADZONE = 0.2f;
    static final float MOVE_SPEED_DP = 900f;
    /** Holding a direction: the first step, then one step every... (ms). */
    static final int REPEAT_FIRST_MS = 260;
    static final int REPEAT_NEXT_MS = 70;
    /** R3 held this long: the right stick changes the size. */
    static final int SIZE_MS = 480;
    /** The size changes at this share of the speed it is moved with. */
    private static final float SIZE_SPEED = 0.45f;

    /**
     * Its settings. The keyboard runs in a process of its own (so typing into Pocket Nexus's own
     * screens never waits on itself), so they're read fresh from the file each time.
     */
    @SuppressWarnings("deprecation")
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(c.getPackageName() + "_preferences", Context.MODE_MULTI_PROCESS);
    }

    /** The language it opens in ("ar" or "en"): the one picked last, or else the handheld's own. */
    public static String language(Context c) {
        String own = "ar".equals(java.util.Locale.getDefault().getLanguage()) ? "ar" : "en";
        return "ar".equals(prefs(c).getString(KEY_LANG, own)) ? "ar" : "en";
    }

    static SharedPreferences own(Context c) {
        return c.getSharedPreferences(OWN, Context.MODE_PRIVATE);
    }

    /** Forgets every word it learned (called from the settings: the keyboard's own process is told). */
    @SuppressWarnings("deprecation")
    public static void forgetWords(Context c) {
        c.getSharedPreferences(OWN_WORDS, Context.MODE_MULTI_PROCESS).edit().clear().commit();
        c.sendBroadcast(new Intent(ACTION_FORGET).setPackage(c.getPackageName()));
    }

    /** Asks it to show itself for the text field that is chosen now (the Android mouse's Y). */
    public static final String ACTION_SHOW = "com.limelight.pocket.keyboard.SHOW";
    /** The words it learned were cleared in the settings. */
    private static final String ACTION_FORGET = "com.limelight.pocket.keyboard.FORGET";
    /** Copy or cut went to the PC: the stream brings what was copied over. */
    public static final String ACTION_PC_COPIED = "com.limelight.pocket.keyboard.PC_COPIED";
    /** What our stream writes into its text box's private options: what is typed goes to a PC. */
    public static final String STREAM_FIELD = Field.STREAM;
    /** It says so when it comes up and when it goes away. */
    public static final String ACTION_STATE = "com.limelight.pocket.keyboard.STATE";
    public static final String EXTRA_SHOWN = "shown";

    private final android.content.BroadcastReceiver asked = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (ACTION_FORGET.equals(intent.getAction())) {
                suggester.learned.forget();
                refresh();
            }
            else if (Build.VERSION.SDK_INT >= 28) {
                requestShowSelf(0);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        android.content.IntentFilter filter = new android.content.IntentFilter(ACTION_SHOW);
        filter.addAction(ACTION_FORGET);
        androidx.core.content.ContextCompat.registerReceiver(this, asked, filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        suggester.learned.load(saved(OWN_WORDS));
        clips.load(saved(OWN_CLIPS));
        clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.addPrimaryClipChangedListener(copied);
        }
        readSettings();
    }

    private String saved(String file) {
        return getSharedPreferences(file, MODE_PRIVATE).getString(KEY_SAVED, "");
    }

    private void save(String file, String what) {
        getSharedPreferences(file, MODE_PRIVATE).edit().putString(KEY_SAVED, what).apply();
    }

    @Override
    public void onDestroy() {
        tell(false);
        saveWords();
        if (clipboard != null) {
            clipboard.removePrimaryClipChangedListener(copied);
        }
        main.removeCallbacksAndMessages(null);
        try {
            unregisterReceiver(asked);
        } catch (RuntimeException ignored) {
        }
        super.onDestroy();
    }

    /** The Android mouse leaves the sticks and buttons to it while it is up. */
    private void tell(boolean shown) {
        sendBroadcast(new Intent(ACTION_STATE).setPackage(getPackageName())
                .putExtra(EXTRA_SHOWN, shown).addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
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

    /** The text box that is typed into; null while the keyboard is down. */
    private Field field;
    private final Suggester suggester = new Suggester();
    private boolean suggests;
    private boolean learns;
    private boolean reading;
    /** The space before the cursor came with a suggestion: a full stop takes its place. */
    private boolean spaced;
    /** The suggestion that was just taken; null once anything else is done. */
    private Taken taken;

    /** A suggestion that was taken: what it put there, and what stood there before it. */
    private static final class Taken {
        final Suggestion what;
        final String puts;
        final String typed;
        final String before;

        Taken(Suggestion what, String puts, String typed, String before) {
            this.what = what;
            this.puts = puts;
            this.typed = typed;
            this.before = before;
        }
    }

    private long typedAt;
    /** What the app itself offers for this box (the games, in our own search). */
    private List<String> names = Collections.emptyList();

    private final Clips clips = new Clips();
    private boolean keepsClips;
    private ClipboardManager clipboard;
    private final ClipboardManager.OnPrimaryClipChangedListener copied = () -> readClipboard(true);

    /** A is held on this key: its other forms open over it. */
    private static final int HOLD_MS = 340;
    /** Delete held this long (in repeats) takes whole words. */
    private static final int WORDS_AFTER = 14;
    private KeyboardView.Key pressed;
    private final Runnable held = () -> {
        if (view != null && pressed != null) {
            view.openForms(pressed);
        }
    };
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
            // A step with every frame the screen shows (where it takes touches is settled when it stops)
            long now = PocketMotion.now();
            float dt = moveLast == 0 ? 0.008f : Math.max(0f, Math.min(0.05f, (now - moveLast) / 1000f));
            moveLast = now;
            float way = MOVE_SPEED_DP * getResources().getDisplayMetrics().density * dt;
            if (view.sizing()) {
                view.grow(moveX * way * SIZE_SPEED, -moveY * way * SIZE_SPEED);
            }
            else {
                view.nudge(moveX * way, moveY * way);
            }
            view.postOnAnimation(this);
        }
    };

    /** R3 is down, and nothing has come of it yet. */
    private boolean r3;
    private final Runnable sizer = () -> {
        r3 = false;
        if (view != null) {
            view.setSizingHint(getString(R.string.pocket_kb_sizing_done));
            view.setSizing(true);
        }
    };

    /** The size is as it should be. */
    private void doneSizing() {
        main.removeCallbacks(sizer);
        r3 = false;
        if (view != null && view.sizing()) {
            view.setSizing(false);
            refreshInsets();
        }
    }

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
            view.removeCallbacks(mover);
            view.postOnAnimation(mover);
        }
        else if (!now && was) {
            stopMoving();
        }
    }

    private void stopMoving() {
        moveX = 0f;
        moveY = 0f;
        if (view != null) {
            view.removeCallbacks(mover);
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
        movesOn();
        if (x != 0) {
            view.moveH(x);
        }
        if (y != 0) {
            view.moveV(y);
        }
        click(AudioManager.FX_FOCUS_NAVIGATION_UP);
        return true;
    }

    /** The light goes on to another key: A, still down, is not a hold on the last one any more. */
    private void movesOn() {
        if (!view.formsOpen()) {
            main.removeCallbacks(held);
        }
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
            if (Build.VERSION.SDK_INT >= 29) {
                w.setNavigationBarContrastEnforced(false);
            }
            if (Build.VERSION.SDK_INT >= 30) {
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

    /** What the settings say (they can change between two times it comes up). */
    private void readSettings() {
        SharedPreferences p = prefs(this);
        int suggest = p.getInt(KEY_SUGGEST, SUGGEST_LEARN);
        suggests = suggest != SUGGEST_OFF;
        learns = suggest == SUGGEST_LEARN;
        boolean keeps = p.getBoolean(KEY_CLIPS, true);
        if (keeps && !keepsClips) {
            keepsClips = true;
            readClipboard(false);
        }
        keepsClips = keeps;
        if (suggests && !reading) {
            // The word lists, read once, beside everything else
            reading = true;
            Thread reader = new Thread(() -> {
                try {
                    suggester.read(name -> getAssets().open("keyboard/" + name));
                } catch (IOException | RuntimeException ignored) {
                    // (they are part of the app; without them it types as before)
                }
                main.post(this::refresh);
            }, "keyboard words");
            reader.setPriority(Thread.NORM_PRIORITY - 1);
            reader.start();
        }
    }

    @Override
    public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        if (!restarting) {
            names = Collections.emptyList();
        }
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (view == null) {
            return;
        }
        readSettings();
        view.reloadPrefs();
        Field was = field;
        field = new Field(this, info, getPackageName());
        boolean again = was != null && was.same(info);
        if (again) {
            field.keep(was);
        }
        else {
            spaced = false;
            taken = null;
            if (field.kind == Field.NUMBER) {
                view.showNumbers();
            }
            else {
                view.showLetters();
            }
            int greeted = own(this).getInt(KEY_GREETED, 0);
            view.setGreeting(greeted < GREETINGS);
            if (greeted < GREETINGS) {
                own(this).edit().putInt(KEY_GREETED, greeted + 1).apply();
            }
        }
        view.setKind(field.kind);
        view.setEnterLabel(enterLabel(info));
        view.setPlaceholder(info != null ? info.hintText : null);
        view.setOffers((suggests && field.words) || field.kind == Field.EMAIL || field.kind == Field.SITE);
        view.setClips(clips.shown(System.currentTimeMillis()));
        // A sentence starts with a capital where the field asks for it
        view.setShift(field.capital());
        refresh();
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        stickX = 0;
        stickY = 0;
        hatX = 0;
        hatY = 0;
        main.removeCallbacks(stickRepeat);
        main.removeCallbacks(held);
        pressed = null;
        if (view != null) {
            view.closeForms();
        }
        stopMoving();
        doneSizing();
        field = null;
        taken = null;
        saveWords();
    }

    private void saveWords() {
        if (suggester.learned.changed()) {
            save(OWN_WORDS, suggester.learned.save());
        }
    }

    @Override
    public void onUpdateSelection(int oldSelStart, int oldSelEnd, int newSelStart, int newSelEnd,
                                  int candidatesStart, int candidatesEnd) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd);
        if (view != null && field != null && (oldSelStart != newSelStart || oldSelEnd != newSelEnd)) {
            view.setShift(field.capital());
        }
        refresh();
    }

    /** The app's own suggestions for its box (Android's "completions"): our search offers its games so. */
    @Override
    public void onDisplayCompletions(CompletionInfo[] completions) {
        List<String> all = new ArrayList<>();
        if (completions != null) {
            for (CompletionInfo one : completions) {
                if (one != null && one.getText() != null) {
                    all.add(one.getText().toString());
                }
            }
        }
        names = all;
        refresh();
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

    /** It is on the screen: the controller is its own. */
    boolean up() {
        return isInputViewShown();
    }

    /** The word lists are read. */
    boolean wordsReady() {
        return suggester.ready();
    }

    // ---- What the box says, and what could come next ------------------------------------------

    @Override
    public InputConnection connection() {
        return getCurrentInputConnection();
    }

    @Override
    public void key(int code) {
        sendDownUpKeyEvents(code);
    }

    /** The text and the suggestions, as they are now. */
    private void refresh() {
        if (view == null) {
            return;
        }
        if (field == null || !field.there()) {
            view.setPreview("", "", false);
            view.setSuggestions(Collections.emptyList());
            return;
        }
        String before = field.before();
        String after = field.after();
        view.setSuggestions(think(before, after));
        if (field.secret) {
            // A password shows as dots here too
            before = dots(before.length());
            after = dots(after.length());
        }
        view.setPreview(before, after, true);
    }

    private List<Suggestion> think(String before, String after) {
        List<Suggestion> list = new ArrayList<>();
        boolean inside = !after.isEmpty() && Words.inWord(after.charAt(0));
        if (field.kind == Field.EMAIL) {
            if (after.isEmpty()) {
                list.addAll(Suggester.mail(before));
            }
        }
        else if (field.kind == Field.SITE) {
            if (after.isEmpty()) {
                list.addAll(Suggester.site(before));
            }
        }
        else if (!inside) {
            if (!names.isEmpty() && after.isEmpty()) {
                list.addAll(Suggester.names(names, before));
            }
            int action = field.info.imeOptions & EditorInfo.IME_MASK_ACTION;
            boolean silent = before.isEmpty() && (field.blind || action == EditorInfo.IME_ACTION_SEARCH
                    || action == EditorInfo.IME_ACTION_GO);
            if (suggests && field.words && !silent) {
                list.addAll(suggester.suggest(before, view.language(), view.shifted()));
            }
        }
        // Something copied just now: to paste it is what it was copied for
        Clips.Clip clip = keepsClips ? clips.fresh(System.currentTimeMillis()) : null;
        if (clip != null && Words.chunk(before).isEmpty()) {
            Suggestion paste = Suggestion.clip(clip.text, clip.hidden || field.secret);
            if (before.isEmpty() || list.isEmpty()) {
                list.add(0, paste);
            }
            else {
                list.add(Math.min(list.size(), Suggester.MOST - 1), paste);
            }
        }
        return list.size() > Suggester.MOST ? new ArrayList<>(list.subList(0, Suggester.MOST)) : list;
    }

    /** Types something that was offered. */
    private void accept(Suggestion s) {
        if (s == null || field == null) {
            return;
        }
        String before = field.before();
        String after = field.after();
        String typed = before.substring(before.length() - Math.min(before.length(), s.over));
        String puts = s.text;
        boolean space = false;
        switch (s.kind) {
            case Suggestion.WORD:
                space = after.isEmpty() || !Character.isWhitespace(after.charAt(0));
                puts = space ? s.text + " " : s.text;
                field.over(s.over, puts);
                if (learns && field.learns) {
                    suggester.picked(before, s.text);
                }
                break;
            case Suggestion.EMOJI:
                field.over(s.over, puts);
                Emoji.used(this, puts);
                break;
            case Suggestion.CLIP:
                field.type(puts);
                clips.passed();
                break;
            case Suggestion.APP:
                typed = before + after;
                field.replaceAll(puts);
                break;
            default:
                field.over(s.over, puts);
                break;
        }
        spaced = space;
        taken = new Taken(s, puts, typed, before);
        typedAt = SystemClock.uptimeMillis();
        view.setGreeting(false);
        view.setShift(field.capital());
        click(AudioManager.FX_KEYPRESS_STANDARD);
    }

    /** Delete right after a suggestion was taken: what was typed comes back in its place. */
    private boolean takeBack() {
        Taken last = taken;
        if (last == null || !field.before().endsWith(last.puts)) {
            return false;
        }
        if (last.what.kind == Suggestion.APP) {
            field.replaceAll(last.typed);
        }
        else {
            field.over(last.puts.length(), last.typed);
        }
        if (last.what.kind == Suggestion.WORD && learns && field.learns) {
            suggester.unpicked(last.before, last.what.text);
        }
        return true;
    }

    /** The word before the cursor is finished: it is one of yours, if words are learned here. */
    private void learn() {
        if (learns && field.learns) {
            suggester.finished(field.before());
        }
    }

    // ---- What was copied -----------------------------------------------------------------------

    /** Reads what is on Android's clipboard (now: it has just been copied). */
    private void readClipboard(boolean now) {
        if (!keepsClips || clipboard == null) {
            return;
        }
        try {
            ClipData data = clipboard.getPrimaryClip();
            CharSequence text = data != null && data.getItemCount() > 0 ? data.getItemAt(0).getText() : null;
            if (text == null || text.length() == 0) {
                clips.emptied();
            }
            else {
                ClipDescription about = data.getDescription();
                boolean hidden = false;
                long at = System.currentTimeMillis();
                if (Build.VERSION.SDK_INT >= 24) {
                    PersistableBundle extras = about.getExtras();
                    // (ClipDescription.EXTRA_IS_SENSITIVE; apps set it on older versions too)
                    hidden = extras != null && extras.getBoolean("android.content.extra.IS_SENSITIVE", false);
                }
                if (!now) {
                    at = Build.VERSION.SDK_INT >= 26 ? Math.min(at, about.getTimestamp()) : 0;
                }
                boolean pc = com.limelight.Game.CLIPBOARD_IDENTIFIER.contentEquals(
                        about.getLabel() != null ? about.getLabel() : "");
                clips.copied(text.toString(), hidden, pc, at);
            }
        } catch (RuntimeException ignored) {
            // (Android only lets the keyboard that is in use read it)
        }
        clipsChanged();
        refresh();
    }

    private void clipsChanged() {
        if (view != null) {
            view.setClips(clips.shown(System.currentTimeMillis()));
        }
    }

    private void paste(Clips.Clip clip) {
        if (clip == null) {
            return;
        }
        field.type(clip.text);
        clips.passed();
        spaced = false;
        taken = null;
        view.showLetters();
        click(AudioManager.FX_KEYPRESS_STANDARD);
    }

    private void pin(Clips.Clip clip) {
        if (clip != null) {
            clips.pin(clip);
            save(OWN_CLIPS, clips.save());
            clipsChanged();
            click(AudioManager.FX_KEYPRESS_STANDARD);
        }
    }

    private void remove(Clips.Clip clip) {
        if (clip != null) {
            clips.remove(clip);
            save(OWN_CLIPS, clips.save());
            clipsChanged();
            click(AudioManager.FX_KEYPRESS_DELETE);
        }
    }

    /** The card the light is on; null: it is on something else. */
    private Clips.Clip card() {
        KeyboardView.Key k = view.onClips() ? view.selected() : null;
        return k != null && k.type == KeyboardView.CLIP ? k.clip : null;
    }

    /** Select all, copy, cut, paste. */
    private void edit(int action) {
        field.edit(action);
        spaced = false;
        taken = null;
        if (field.pc && (action == android.R.id.copy || action == android.R.id.cut)) {
            // The PC copies it on its side: the stream brings it here
            sendBroadcast(new Intent(ACTION_PC_COPIED).setPackage(getPackageName()));
        }
        click(AudioManager.FX_KEYPRESS_STANDARD);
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
        if (field == null) {
            return;
        }
        try {
            type(key);
        } catch (RuntimeException e) {
            // A field that went away mid-press: nothing to do (never a crash)
        }
    }

    /** A finger held a letter and chose another form of it. */
    @Override
    public void onForm(String form) {
        if (field != null) {
            character(form);
            refresh();
        }
    }

    /** A finger held something that was copied: it is pinned. */
    @Override
    public void onHeld(KeyboardView.Key key) {
        pin(key.clip);
    }

    private void type(KeyboardView.Key key) {
        boolean answered = false;
        switch (key.type) {
            case KeyboardView.CHAR:
                character(key.text);
                break;
            case KeyboardView.SPACE:
                space();
                break;
            case KeyboardView.DELETE:
                delete(false);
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
                view.press(KeyboardView.EMOJI);
                answered = true;
                click(AudioManager.FX_KEYPRESS_STANDARD);
                break;
            case KeyboardView.CLIPBOARD:
                clipsChanged();
                view.toggleClips();
                view.press(KeyboardView.CLIPBOARD);
                answered = true;
                click(AudioManager.FX_KEYPRESS_STANDARD);
                break;
            case KeyboardView.GROUP:
                view.openGroup(key.index);
                answered = true;
                click(AudioManager.FX_KEYPRESS_STANDARD);
                break;
            case KeyboardView.LANGUAGE:
                switchLanguage();
                break;
            case KeyboardView.LEFT:
                move(-1);
                break;
            case KeyboardView.RIGHT:
                move(1);
                break;
            case KeyboardView.CHIP:
                accept(view.suggestion(key.index));
                refresh();
                break;
            case KeyboardView.CLIP:
                paste(key.clip);
                answered = true;
                break;
            case KeyboardView.EDIT:
                edit(key.index);
                break;
            default:
                break;
        }
        if (!answered) {
            view.press();
        }
        refresh();
    }

    /** What it typed into a box that can't be read is only good for so long (someone clicked elsewhere). */
    private void typing() {
        long now = SystemClock.uptimeMillis();
        if (field.blind && now - typedAt > 45000) {
            field.forget();
        }
        typedAt = now;
    }

    /** A letter, a number, a mark or an emoji. */
    private void character(String s) {
        typing();
        boolean emoji = view.onEmoji();
        char first = s.charAt(0);
        if (!emoji && !Words.inWord(first) && !Character.isDigit(first)) {
            learn();
        }
        if (spaced && ".,!?:;)\u2026\u060C\u061B\u061F".indexOf(first) >= 0 && field.before().endsWith(" ")) {
            // The space that came with the suggestion goes after the mark, not before it
            field.over(1, s);
        }
        else {
            field.type(s);
        }
        spaced = false;
        taken = null;
        if (emoji) {
            Emoji.used(this, s);
        }
        view.typed();
        view.setShift(field.capital());
        click(AudioManager.FX_KEYPRESS_STANDARD);
    }

    /** A space; twice after a word, a full stop and a space (as on the iPhone). */
    private void space() {
        typing();
        taken = null;
        click(AudioManager.FX_KEYPRESS_SPACEBAR);
        if (spaced) {
            // The suggestion brought it already
            spaced = false;
            return;
        }
        learn();
        String before = field.before();
        int n = before.length();
        if (n >= 2 && before.charAt(n - 1) == ' ' && Character.isLetterOrDigit(before.charAt(n - 2))
                && !field.secret && field.kind == Field.TEXT) {
            field.over(1, ". ");
        }
        else {
            field.type(" ");
        }
        view.setGreeting(false);
        view.setShift(field.capital());
    }

    private void delete(boolean word) {
        typing();
        if (word) {
            field.deleteWord();
        }
        else if (!takeBack()) {
            field.delete();
        }
        spaced = false;
        taken = null;
        view.setShift(field.capital());
        click(AudioManager.FX_KEYPRESS_DELETE);
    }

    private void enter() {
        learn();
        click(AudioManager.FX_KEYPRESS_RETURN);
        field.enter();
        spaced = false;
        taken = null;
        view.setShift(field.capital());
    }

    /** The cursor. */
    private void move(int way) {
        field.move(way);
        spaced = false;
        taken = null;
    }

    private void switchLanguage() {
        String next = "ar".equals(view.language()) ? "en" : "ar";
        view.setLanguage(next);
        if (field != null) {
            view.setShift(field.capital());
        }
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
        if (view == null || field == null || !up()) {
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
        if (keyCode >= KeyEvent.KEYCODE_DPAD_UP && keyCode <= KeyEvent.KEYCODE_DPAD_RIGHT) {
            movesOn();
        }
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
                if (k == null || view.formsOpen()) {
                    break;
                }
                if (first) {
                    main.removeCallbacks(held);
                    pressed = k;
                    onKey(k);
                    if (view.hasForms(k)) {
                        main.postDelayed(held, HOLD_MS);
                    }
                }
                else if (k.type == KeyboardView.DELETE) {
                    hold(event);
                }
                else if (k.type == KeyboardView.SPACE || k.type == KeyboardView.LEFT || k.type == KeyboardView.RIGHT
                        || (k.type == KeyboardView.CHAR && !view.hasForms(k))) {
                    onKey(k);
                }
                break;
            }
            case KeyEvent.KEYCODE_BUTTON_X:
                if (card() != null) {
                    if (first) {
                        remove(card());
                    }
                }
                else if (first) {
                    delete(false);
                    view.press(KeyboardView.DELETE);
                    refresh();
                }
                else {
                    hold(event);
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_Y:
                if (card() != null) {
                    if (first) {
                        pin(card());
                    }
                }
                else {
                    space();
                    view.press(KeyboardView.SPACE);
                    refresh();
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_L1:
            case KeyEvent.KEYCODE_BUTTON_R1: {
                int way = keyCode == KeyEvent.KEYCODE_BUTTON_L1 ? -1 : 1;
                if (view.onEmoji()) {
                    view.jumpGroup(way);
                    click(AudioManager.FX_FOCUS_NAVIGATION_RIGHT);
                }
                else {
                    move(way);
                    refresh();
                }
                break;
            }
            case KeyEvent.KEYCODE_BUTTON_THUMBL:
                if (first && view.best() != null) {
                    // The likeliest suggestion
                    accept(view.best());
                    refresh();
                    view.press(KeyboardView.CHIP);
                    break;
                }
                // (nothing is offered: shift, as L2)
            case KeyEvent.KEYCODE_BUTTON_L2:
                if (first) {
                    view.toggleShift();
                    view.press(KeyboardView.SHIFT);
                    refresh();
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_R2:
                if (first) {
                    view.toggleSymbols();
                    view.press(KeyboardView.SYMBOLS);
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_THUMBR:
                if (first && view.sizing()) {
                    doneSizing();
                }
                else if (first) {
                    // Let go, it goes back to its usual spot; held, the stick changes its size
                    r3 = true;
                    main.postDelayed(sizer, SIZE_MS);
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
                    refresh();
                }
                break;
            case KeyEvent.KEYCODE_BUTTON_B:
                if (first) {
                    back();
                }
                break;
            default:
                break;
        }
        return true;
    }

    /** Delete is held: letter after letter, then whole words. */
    private void hold(KeyEvent event) {
        int n = event.getRepeatCount();
        if (n < WORDS_AFTER || n % 4 == 0) {
            delete(n >= WORDS_AFTER);
            view.press(KeyboardView.DELETE);
            refresh();
        }
    }

    /** B: what is open over the letters closes first, then the keyboard. */
    private void back() {
        if (view.sizing()) {
            doneSizing();
        }
        else if (view.formsOpen()) {
            view.closeForms();
        }
        else if (view.onEmoji() || view.onClips()) {
            view.showLetters();
        }
        else {
            requestHideSelf(0);
        }
    }

    /** A was let go: the form that was chosen takes the place of the letter that was typed. */
    private void letGo() {
        main.removeCallbacks(held);
        String form = view != null ? view.takeForm() : null;
        if (form != null && field != null && pressed != null) {
            field.over(pressed.text.length(), form);
            click(AudioManager.FX_KEYPRESS_STANDARD);
            refresh();
        }
        pressed = null;
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BUTTON_A || keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
            try {
                letGo();
            } catch (RuntimeException ignored) {
                // (the field went away)
            }
        }
        if (keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR && r3) {
            main.removeCallbacks(sizer);
            r3 = false;
            if (view != null) {
                view.recenter();
                view.post(this::refreshInsets);
                view.postDelayed(this::refreshInsets, 380);
            }
        }
        if (ours(keyCode, event)) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    /** The left stick moves round the keys too (and keeps moving while it's held); the right one moves the keyboard. */
    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (view == null || !up()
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
