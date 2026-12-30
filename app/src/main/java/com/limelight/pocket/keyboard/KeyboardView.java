package com.limelight.pocket.keyboard;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import com.limelight.R;
import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketMotion;
import com.limelight.pocket.ui.Skin;
import com.limelight.pocket.ui.Spring;

import java.util.ArrayList;
import java.util.List;

/**
 * The controller keyboard itself: a floating panel of heavy frost (solid: the game never shows
 * through the letters) in the theme's own colours, laid out like the iPhone's keyboard (English,
 * and Arabic in the iPhone's order), with the text being typed in a slim box at its top. The
 * chosen key stands up in the theme's light, which glides from key to key; a key pressed gives a
 * little, sends a ring of light out and springs back, with a light tap of haptics. The keys that
 * a button does too wear that button's name (X delete, Y space, L2 shift...). Pages: letters,
 * 123, #+= and emoji. It is sized for a handheld held sideways (never more than about half the
 * screen's height) and can be moved anywhere (the right stick, or a finger on its top).
 */
public final class KeyboardView extends View {

    public interface Listener {
        void onKey(Key key);
    }

    public static final int CHAR = 0;
    public static final int SHIFT = 1;
    public static final int SYMBOLS = 2;
    public static final int LANGUAGE = 3;
    public static final int SPACE = 4;
    public static final int DELETE = 5;
    public static final int ENTER = 6;
    public static final int LEFT = 7;
    public static final int RIGHT = 8;
    public static final int EMOJI = 9;
    public static final int MORE = 10;

    static final int PAGE_LETTERS = 0;
    static final int PAGE_SYMBOLS = 1;
    static final int PAGE_MORE = 2;
    static final int PAGE_EMOJI = 3;

    /** Where the panel sits: in the middle, on the left, on the right. */
    public static final int DOCK_CENTER = 0;
    public static final int DOCK_LEFT = 1;
    public static final int DOCK_RIGHT = 2;

    public static final class Key {
        public final int type;
        /** What it types. */
        public final String text;
        /** What it shows (Arabic's marks are shown on a stretch line). */
        final String label;
        final float weight;
        final RectF r = new RectF();
        /** When it was last pressed (it gives a little, then springs back). */
        long pressedAt;

        Key(int type, String text, float weight) {
            this(type, text, text, weight);
        }

        Key(int type, String text, String label, float weight) {
            this.type = type;
            this.text = text;
            this.label = label;
            this.weight = weight;
        }
    }

    // ---- The layouts (the iPhone's) -------------------------------------------------------

    static final String[][] EN = {
            {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
            {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
            {"z", "x", "c", "v", "b", "n", "m"},
    };
    static final String[][] AR = {
            {"ض", "ص", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"},
            {"ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ة"},
            {"ء", "ظ", "ط", "ذ", "د", "ز", "ر", "و", "ى", "ث"},
    };
    /** Arabic on shift: the hamza forms, the marks, its punctuation. */
    static final String[][] AR_SHIFT = {
            {"أ", "إ", "آ", "ؤ", "ئ", "ء", "لا", "ـ", "«", "»"},
            {"َ", "ً", "ُ", "ٌ", "ِ", "ٍ", "ّ", "ْ", "ٰ"},
            {"،", "؛", "؟", "!", ".", ":", "…"},
    };
    static final String[][] SYM_EN = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"-", "/", ":", ";", "(", ")", "$", "&", "@", "\""},
            {".", ",", "?", "!", "'"},
    };
    static final String[][] SYM_AR = {
            {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"},
            {"-", "/", ":", "؛", "(", ")", "$", "&", "@", "\""},
            {".", "،", "؟", "!", "'"},
    };
    static final String[][] MORE_KEYS = {
            {"[", "]", "{", "}", "#", "%", "^", "*", "+", "="},
            {"_", "\\", "|", "~", "<", ">", "€", "£", "¥", "•"},
            {".", ",", "?", "!", "'"},
    };
    static final String[][] EMOJIS = {
            {"😀", "😂", "🥹", "😍", "😎", "🤔", "😅", "😭", "😡", "👍"},
            {"🙏", "👏", "🔥", "❤️", "💯", "✨", "🎮", "🏆", "🎉", "👀"},
            {"😴", "🤯", "🥳", "😱", "💀", "🤝", "👋", "✅"},
    };

    private final float d;
    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint keyFace = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specialFace = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint colourFace = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint keyEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pool = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Matrix stretched = new android.graphics.Matrix();
    private final Path path = new Path();
    private final RectF tmp = new RectF();
    private final RectF panel = new RectF();
    /** The look that is on in the app (read again each time the keyboard shows). */
    private Skin skin;
    /** The panel's glass. */
    private Skin.Face glass;
    /** One unit wide (or tall), stretched over whatever wears them. */
    private LinearGradient bothColours;
    private LinearGradient enterColours;
    private LinearGradient litColours;
    private int enterInk;
    private float facesH = -1f;
    private final RectF poolsFor = new RectF();
    private Shader poolA;
    private Shader poolB;
    /** The letter on its way from its key up to the text. */
    private String flyText;
    private float flyX;
    private float flyY;
    private long flyAt;
    private float cursorX;
    /** Where a page change spreads from. */
    private float pageFromX;
    private final List<List<Key>> rows = new ArrayList<>();
    /** Rows whose keys stretch to the panel's width (the others keep the letters' width, centred). */
    private final List<Boolean> stretch = new ArrayList<>();
    private int row = 0;
    private int col = 0;
    private boolean shift;
    private boolean caps;
    private int page = PAGE_LETTERS;
    private String lang = "en";
    private String enterLabel = "";
    private CharSequence before = "";
    private CharSequence after = "";
    private CharSequence placeholder = "";
    private boolean hasText;
    private float keyH;
    private boolean laidOut;
    private int dock = DOCK_CENTER;
    /** Moved freely with the right stick (px from its usual spot), and kept. */
    private float offX;
    private float offY;
    /** The keyboard's own height (its window is taller: the panel moves round in it). */
    private float contentH;
    /** Being moved now: its rim lights up. */
    private boolean moving;
    private ValueAnimator homeAnim;
    /** A finger on the grip, moving the panel. */
    private boolean dragging;
    private float dragX;
    private float dragY;
    private boolean haptics = true;
    private boolean animations = true;

    /** The light under the chosen key, gliding from the last one. */
    private final RectF lit = new RectF();
    private final RectF litFrom = new RectF();
    private final RectF litTo = new RectF();
    private ValueAnimator litAnim;
    private boolean litSet;
    private long lastTyped;
    /** A page change: the keys come in (fade and a little rise). */
    private long pageChangedAt;

    public KeyboardView(Context c, Listener listener) {
        super(c);
        this.listener = listener;
        d = c.getResources().getDisplayMetrics().density;
        lip.setColor(0xFF000000);
        ring.setStyle(Paint.Style.STROKE);
        keyEdge.setStyle(Paint.Style.STROKE);
        keyEdge.setStrokeWidth(Math.max(1f, 0.8f * d));
        Typeface medium = PocketFonts.medium();
        text.setTypeface(medium != null ? medium : Typeface.DEFAULT);
        text.setTextAlign(Paint.Align.CENTER);
        small.setTypeface(PocketFonts.regular() != null ? PocketFonts.regular() : Typeface.DEFAULT);
        setHapticFeedbackEnabled(true);
        lang = PocketKeyboardService.prefs(c).getString(PocketKeyboardService.KEY_LANG, "en");
        reloadPrefs();
        build();
    }

    /** Its settings, read again each time it shows (they live in the app's own process). */
    public void reloadPrefs() {
        android.content.SharedPreferences p = PocketKeyboardService.prefs(getContext());
        haptics = p.getBoolean(PocketPrefs.KEY_HAPTICS, true);
        animations = p.getBoolean(PocketPrefs.KEY_ANIMATIONS, true);
        wear(Skin.of(getContext()));
        int saved = p.getInt(PocketKeyboardService.KEY_DOCK, DOCK_CENTER);
        if (saved != dock) {
            dock = Math.max(DOCK_CENTER, Math.min(DOCK_RIGHT, saved));
            laidOut = false;
            litSet = false;
        }
        if (!moving) {
            offX = p.getFloat(PocketKeyboardService.KEY_OFF_X, 0f) * d;
            offY = p.getFloat(PocketKeyboardService.KEY_OFF_Y, 0f) * d;
            clampOffset();
        }
        requestLayout();
        invalidate();
    }

    /** Puts a look on: the panel, the keys and the light. */
    void wear(Skin look) {
        skin = look;
        glass = look.panelFace(getContext(), 20, false, true);
        // Solid whatever the glass setting says: letters are read here, not the game behind them
        glass.setVeil(0xFF);
        glass.setEdge(moving ? look.accent : 0);
        glass.setCallback(this);
        bothColours = new LinearGradient(0, 0, 1, 0, look.accent, look.accent2, Shader.TileMode.CLAMP);
        litColours = Skin.SELECT_WHITE.equals(look.select)
                ? new LinearGradient(0, 0, 0, 1, look.primaryA, look.primaryB, Shader.TileMode.CLAMP)
                : new LinearGradient(0, 0, 1, 0, look.primaryA, look.primaryB, Shader.TileMode.CLAMP);
        // Enter wears both colours, a shade down (the lit key is always the brightest)
        int[] enter = Skin.enterFace(look);
        enterColours = new LinearGradient(0, 0, 1, 0, enter[0], enter[1], Shader.TileMode.CLAMP);
        enterInk = enter[2];
        facesH = -1f;
        poolsFor.setEmpty();
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable who) {
        return who == glass || super.verifyDrawable(who);
    }

    // ---- State --------------------------------------------------------------------------

    public String language() {
        return lang;
    }

    public void setLanguage(String l) {
        lang = "ar".equals(l) ? "ar" : "en";
        shift = false;
        caps = false;
        if (page == PAGE_MORE) {
            page = PAGE_SYMBOLS;
        }
        changedPage();
        build();
    }

    public boolean shifted() {
        return shift || caps;
    }

    /** One capital (or Arabic's marks) for the next key; twice: stays on. */
    public void toggleShift() {
        if (page != PAGE_LETTERS) {
            return;
        }
        if (caps) {
            caps = false;
            shift = false;
        }
        else if (shift) {
            caps = true;
        }
        else {
            shift = true;
        }
        if ("ar".equals(lang)) {
            changedPage();
        }
        build();
    }

    public void setShift(boolean on) {
        if (caps || page != PAGE_LETTERS) {
            return;
        }
        if (shift != on) {
            shift = on;
            build();
        }
    }

    /** After a letter: a one-time shift goes back off. */
    public void typed() {
        lastTyped = SystemClock.uptimeMillis();
        Key k = selected();
        if (animations && laidOut && k != null && k.type == CHAR) {
            flyText = k.label;
            flyX = k.r.centerX();
            flyY = k.r.centerY();
            flyAt = lastTyped;
        }
        if (shift && !caps) {
            shift = false;
            if ("ar".equals(lang)) {
                changedPage();
            }
            build();
        }
    }

    /** Letters and 123 (R2, and the 123 / ABC key). */
    public void toggleSymbols() {
        page = page == PAGE_LETTERS ? PAGE_SYMBOLS : PAGE_LETTERS;
        changedPage();
        build();
    }

    /** 123 and #+=. */
    public void toggleMore() {
        page = page == PAGE_MORE ? PAGE_SYMBOLS : PAGE_MORE;
        changedPage();
        build();
    }

    public void toggleEmoji() {
        page = page == PAGE_EMOJI ? PAGE_LETTERS : PAGE_EMOJI;
        changedPage();
        build();
    }

    /** R3: the panel glides back to its usual spot (the one picked in the settings). */
    public void recenter() {
        final float fromX = offX;
        final float fromY = offY;
        if (homeAnim != null) {
            homeAnim.cancel();
        }
        haptic(true);
        PocketKeyboardService.prefs(getContext()).edit()
                .remove(PocketKeyboardService.KEY_OFF_X).remove(PocketKeyboardService.KEY_OFF_Y).apply();
        if (!animations || (fromX == 0 && fromY == 0)) {
            offX = 0;
            offY = 0;
            invalidate();
            return;
        }
        homeAnim = ValueAnimator.ofFloat(1f, 0f);
        homeAnim.setDuration(340);
        homeAnim.setInterpolator(Spring.POP);
        homeAnim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            offX = fromX * f;
            offY = fromY * f;
            invalidate();
        });
        homeAnim.start();
    }

    /** The right stick: the panel moves by this much (px), never off the screen. */
    public void nudge(float dx, float dy) {
        if (homeAnim != null) {
            homeAnim.cancel();
            homeAnim = null;
        }
        offX += dx;
        offY += dy;
        clampOffset();
        invalidate();
    }

    /** Being moved (its rim lights up); when it stops, the spot is kept for next time. */
    public void setMoving(boolean on) {
        if (moving == on) {
            return;
        }
        moving = on;
        if (!on) {
            PocketKeyboardService.prefs(getContext()).edit()
                    .putFloat(PocketKeyboardService.KEY_OFF_X, offX / d)
                    .putFloat(PocketKeyboardService.KEY_OFF_Y, offY / d).apply();
        }
        else {
            haptic(false);
        }
        glass.setEdge(on ? skin.accent : 0);
        invalidate();
    }

    /** Where the panel's top is at its usual spot (the app makes room for that much only). */
    public float homeTop() {
        layoutPanel(getWidth(), contentH);
        return baseY() + panel.top;
    }

    /** How far down the keyboard's own box starts in its (taller) window. */
    private float baseY() {
        return Math.max(0f, getHeight() - contentH);
    }

    /** Keeps the panel on the screen, never lower than its usual spot. */
    private void clampOffset() {
        if (getWidth() == 0 || contentH <= 0) {
            return;
        }
        layoutPanel(getWidth(), contentH);
        float m = 6 * d;
        float minX = m - panel.left;
        float maxX = getWidth() - m - panel.right;
        offX = minX > maxX ? 0f : Math.max(minX, Math.min(maxX, offX));
        float minY = Math.min(0f, m - (baseY() + panel.top));
        offY = Math.max(minY, Math.min(0f, offY));
    }

    public int dock() {
        return dock;
    }

    private void changedPage() {
        pageChangedAt = animations ? SystemClock.uptimeMillis() : 0;
        Key k = selected();
        pageFromX = laidOut && k != null ? k.r.centerX() : panel.centerX();
    }

    public void setEnterLabel(String label) {
        enterLabel = label != null ? label : "";
        build();
    }

    /** The field's own hint ("Search games"), shown while it's empty. */
    public void setPlaceholder(CharSequence hint) {
        placeholder = hint != null ? hint : "";
        invalidate();
    }

    /** What's around the cursor in the field (shown in the box at the top). */
    public void setPreview(CharSequence before, CharSequence after, boolean hasField) {
        this.before = before != null ? before : "";
        this.after = after != null ? after : "";
        this.hasText = hasField;
        lastTyped = SystemClock.uptimeMillis();
        invalidate();
    }

    public Key selected() {
        if (row < 0 || row >= rows.size() || rows.get(row).isEmpty()) {
            return null;
        }
        List<Key> r = rows.get(row);
        return r.get(Math.max(0, Math.min(r.size() - 1, col)));
    }

    /** The panel on the screen (the rest of the keyboard's window is see-through). */
    public RectF panelRect() {
        layoutPanel(getWidth(), contentH);
        RectF r = new RectF(panel);
        r.offset(offX, baseY() + offY);
        return r;
    }

    /** Coming up: the panel rises into place, and light crosses its glass once. */
    public void animateIn() {
        if (!animations) {
            setTranslationY(0);
            setAlpha(1f);
            setScaleX(1f);
            setScaleY(1f);
            return;
        }
        setPivotX(getWidth() / 2f);
        setPivotY(getHeight());
        setTranslationY(30 * d);
        setAlpha(0f);
        setScaleX(0.97f);
        setScaleY(0.97f);
        animate().translationY(0).alpha(1f).scaleX(1f).scaleY(1f).setDuration(230)
                .setInterpolator(new DecelerateInterpolator(2f)).start();
        PocketMotion.sheen(this, glass, 90);
    }

    // ---- Keys ---------------------------------------------------------------------------

    private void build() {
        Key keep = selected();
        int keepType = keep != null ? keep.type : CHAR;
        rows.clear();
        stretch.clear();
        boolean ar = "ar".equals(lang);
        String[][] grid;
        switch (page) {
            case PAGE_SYMBOLS:
                grid = ar ? SYM_AR : SYM_EN;
                break;
            case PAGE_MORE:
                grid = MORE_KEYS;
                break;
            case PAGE_EMOJI:
                grid = EMOJIS;
                break;
            default:
                grid = ar ? (shifted() ? AR_SHIFT : AR) : EN;
                break;
        }
        for (int i = 0; i < grid.length; i++) {
            List<Key> r = new ArrayList<>();
            boolean last = i == grid.length - 1;
            if (last) {
                // The third row: shift (or #+= / 123) on the left, delete on the right
                if (page == PAGE_LETTERS) {
                    r.add(new Key(SHIFT, "", ar ? 1.2f : 1.5f));
                }
                else if (page == PAGE_SYMBOLS || page == PAGE_MORE) {
                    r.add(new Key(MORE, page == PAGE_MORE ? "123" : "#+=", 1.5f));
                }
            }
            for (String s : grid[i]) {
                String t = page == PAGE_LETTERS && !ar && shifted() ? s.toUpperCase(java.util.Locale.ROOT) : s;
                boolean mark = t.length() == 1 && Character.getType(t.charAt(0)) == Character.NON_SPACING_MARK;
                // A mark alone has nothing to sit on: shown on a stretch line
                float weight = last && page != PAGE_LETTERS && page != PAGE_EMOJI ? 1.4f : 1f;
                r.add(new Key(CHAR, t, mark ? "ـ" + t : t, weight));
            }
            if (last) {
                r.add(new Key(DELETE, "", ar && page == PAGE_LETTERS ? 1.2f : 1.5f));
            }
            rows.add(r);
            stretch.add(last);
        }
        List<Key> bottom = new ArrayList<>();
        Context c = getContext();
        bottom.add(new Key(SYMBOLS, page == PAGE_LETTERS ? "123" : (ar ? "أبج" : "ABC"), 1.4f));
        bottom.add(new Key(EMOJI, "", 1.1f));
        bottom.add(new Key(LANGUAGE, ar ? "EN" : "ع", 1.1f));
        bottom.add(new Key(SPACE, " ", c.getString(ar ? R.string.pocket_kb_arabic : R.string.pocket_kb_english), 4.6f));
        bottom.add(new Key(ENTER, enterLabel, 2.0f));
        rows.add(bottom);
        stretch.add(true);
        if (keep != null && keep.type != CHAR) {
            // Still on the same special key after the page changed
            for (int i = 0; i < rows.size(); i++) {
                List<Key> line = rows.get(i);
                for (int j = 0; j < line.size(); j++) {
                    if (line.get(j).type == keepType) {
                        row = i;
                        col = j;
                    }
                }
            }
        }
        row = Math.max(0, Math.min(rows.size() - 1, row));
        col = Math.max(0, Math.min(rows.get(row).size() - 1, col));
        laidOut = false;
        litSet = false;
        requestLayout();
        invalidate();
    }

    // ---- Moving -------------------------------------------------------------------------

    public void moveH(int dir) {
        List<Key> r = rows.get(row);
        col = (col + dir + r.size()) % r.size();
        glide();
    }

    public void moveV(int dir) {
        if (!laidOut) {
            layoutKeys();
        }
        Key s = selected();
        float x = s != null ? s.r.centerX() : 0;
        row = (row + dir + rows.size()) % rows.size();
        List<Key> r = rows.get(row);
        int best = 0;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < r.size(); i++) {
            float dd = Math.abs(r.get(i).r.centerX() - x);
            if (dd < bestD) {
                bestD = dd;
                best = i;
            }
        }
        col = best;
        glide();
    }

    /** The key of this kind, selected. */
    public void selectType(int type) {
        for (int i = rows.size() - 1; i >= 0; i--) {
            List<Key> line = rows.get(i);
            for (int j = 0; j < line.size(); j++) {
                if (line.get(j).type == type) {
                    row = i;
                    col = j;
                    glide();
                    return;
                }
            }
        }
    }

    /** The chosen key was pressed: it gives a little and springs back, with a light tap. */
    public void press() {
        press(selected());
    }

    /** A button did what this key does (X: delete...): that key answers, wherever the light is. */
    public void press(int type) {
        Key answer = null;
        for (List<Key> line : rows) {
            for (Key k : line) {
                if (k.type == type) {
                    answer = k;
                }
            }
        }
        press(answer != null ? answer : selected());
    }

    private void press(Key k) {
        if (k != null) {
            k.pressedAt = SystemClock.uptimeMillis();
        }
        haptic(true);
        postInvalidateOnAnimation();
    }

    private void haptic(boolean press) {
        if (haptics) {
            performHapticFeedback(press ? HapticFeedbackConstants.KEYBOARD_TAP : HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    /** The light moves to the chosen key (a short glide, not a jump). */
    private void glide() {
        haptic(false);
        Key k = selected();
        if (k == null || !laidOut) {
            invalidate();
            return;
        }
        if (!animations) {
            lit.set(k.r);
            invalidate();
            return;
        }
        litFrom.set(lit);
        litTo.set(k.r);
        if (litAnim != null) {
            litAnim.cancel();
        }
        litAnim = ValueAnimator.ofFloat(0f, 1f);
        litAnim.setDuration(95);
        litAnim.setInterpolator(new DecelerateInterpolator(1.6f));
        litAnim.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            lit.set(litFrom.left + (litTo.left - litFrom.left) * t, litFrom.top + (litTo.top - litFrom.top) * t,
                    litFrom.right + (litTo.right - litFrom.right) * t, litFrom.bottom + (litTo.bottom - litFrom.bottom) * t);
            invalidate();
        });
        litAnim.start();
    }

    // ---- Size and layout ----------------------------------------------------------------

    private float fieldTop() {
        // Room above for the grip
        return 13 * d;
    }

    private float fieldH() {
        return 30 * d;
    }

    private float keysTop() {
        return fieldTop() + fieldH() + 7 * d;
    }

    private float hintBar() {
        return 20 * d;
    }

    private float gap() {
        return 5 * d;
    }

    /** Room under the panel (it floats). */
    private float floatGap() {
        return 8 * d;
    }

    private float sidePad() {
        return 14 * d;
    }

    /**
     * The keys' height: the size picked in the settings, but never so tall that the keyboard
     * takes more than about half of the screen (a handheld held sideways is short).
     */
    static float keyHeightPx(int sizeDp, float density, int screenHeightPx, int rowCount, float fixedPx, float gapPx) {
        float wanted = sizeDp * density;
        float most = (screenHeightPx * 0.48f - fixedPx - (rowCount - 1) * gapPx) / rowCount;
        return Math.max(22 * density, Math.min(wanted, most));
    }

    private float fixedHeight() {
        return keysTop() + 6 * d + hintBar() + 4 * d + floatGap();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int screenH = getResources().getDisplayMetrics().heightPixels;
        keyH = keyHeightPx(PocketKeyboardService.keySizeDp(getContext()), d, screenH, rows.size(), fixedHeight(), gap());
        contentH = fixedHeight() + rows.size() * keyH + (rows.size() - 1) * gap();
        // The window takes the screen's height (only the panel takes touches), so the panel
        // can be moved anywhere in it
        int room = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED
                ? screenH : Math.min(screenH, MeasureSpec.getSize(heightMeasureSpec));
        setMeasuredDimension(w, Math.round(Math.max(contentH, room)));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        laidOut = false;
        litSet = false;
        clampOffset();
    }

    /** The panel: compact like a console's keyboard; narrower when it sits to one side. */
    private void layoutPanel(float width, float height) {
        float margin = 12 * d;
        float most = dock == DOCK_CENTER ? 660 * d : Math.min(600 * d, width * 0.64f);
        float pw = Math.max(Math.min(width - 2 * margin, most), Math.min(width, 280 * d));
        float left;
        switch (dock) {
            case DOCK_LEFT:
                left = margin;
                break;
            case DOCK_RIGHT:
                left = width - pw - margin;
                break;
            default:
                left = (width - pw) / 2f;
                break;
        }
        panel.set(left, 0, left + pw, Math.max(0, height - floatGap()));
    }

    private void layoutKeys() {
        if (getWidth() == 0) {
            // Not measured yet: laid out once it is
            return;
        }
        layoutPanel(getWidth(), contentH);
        float maxW = panel.width() - 2 * sidePad();
        float left = panel.left + sidePad();
        // The letters' width: from the widest row that doesn't stretch
        float refCount = 10;
        for (int i = 0; i < rows.size(); i++) {
            if (!stretch.get(i)) {
                float total = 0;
                for (Key k : rows.get(i)) {
                    total += k.weight;
                }
                refCount = Math.max(refCount, total);
            }
        }
        float refUnit = (maxW - (refCount - 1) * gap()) / refCount;
        float y = keysTop();
        for (int i = 0; i < rows.size(); i++) {
            List<Key> r = rows.get(i);
            float total = 0;
            for (Key k : r) {
                total += k.weight;
            }
            float unit;
            float x;
            if (stretch.get(i)) {
                unit = (maxW - (r.size() - 1) * gap()) / total;
                x = left;
            }
            else {
                unit = refUnit;
                float rowW = total * unit + (r.size() - 1) * gap();
                x = left + (maxW - rowW) / 2f;
            }
            for (Key k : r) {
                float kw = unit * k.weight;
                k.r.set(x, y, x + kw, y + keyH);
                x += kw + gap();
            }
            y += keyH + gap();
        }
        laidOut = true;
    }

    // ---- Drawing ------------------------------------------------------------------------

    private static final long PRESS_MS = 240;
    private static final long RING_MS = 320;
    private static final long FLY_MS = 230;
    private static final long PAGE_MS = 170;
    private static final long PAGE_SPREAD_MS = 90;

    /** The keys' faces, made once for a height: each key is drawn from its own corner. */
    private void makeFaces() {
        if (facesH != keyH) {
            facesH = keyH;
            float h = Math.max(1f, keyH);
            keyFace.setShader(new LinearGradient(0, 0, 0, h, skin.keyHi, skin.key, Shader.TileMode.CLAMP));
            specialFace.setShader(new LinearGradient(0, 0, 0, h, skin.specialHi, skin.special, Shader.TileMode.CLAMP));
            keyEdge.setShader(new LinearGradient(0, 0, 0, h * 0.65f, 0x38FFFFFF, 0x05FFFFFF, Shader.TileMode.CLAMP));
        }
        if (!poolsFor.equals(panel) && panel.width() > 0) {
            poolsFor.set(panel);
            float reach = panel.width() * 0.5f;
            poolA = new RadialGradient(panel.left + panel.width() * 0.12f, panel.bottom * 1.08f, reach,
                    Skin.withAlpha(skin.accent, 0x30), Skin.withAlpha(skin.accent, 0), Shader.TileMode.CLAMP);
            poolB = new RadialGradient(panel.right - panel.width() * 0.12f, panel.bottom * 1.08f, reach,
                    Skin.withAlpha(skin.accent2, 0x2B), Skin.withAlpha(skin.accent2, 0), Shader.TileMode.CLAMP);
        }
    }

    /** Lays a one-unit gradient over a box. */
    private Shader over(LinearGradient unit, RectF box) {
        stretched.setScale(Math.max(1f, box.width()), Math.max(1f, box.height()));
        stretched.postTranslate(box.left, box.top);
        unit.setLocalMatrix(stretched);
        return unit;
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!laidOut) {
            layoutKeys();
        }
        makeFaces();
        long now = SystemClock.uptimeMillis();
        Key sel = selected();
        if (!litSet && sel != null) {
            lit.set(sel.r);
            litSet = true;
        }
        int placed = c.save();
        c.translate(offX, baseY() + offY);
        drawPanel(c);
        drawField(c, now);

        // The keys (a new page's come in as a wave, from the key that was pressed)
        boolean busy = false;
        for (List<Key> line : rows) {
            for (Key k : line) {
                float in = comeIn(k, now);
                busy |= in < 1f || now - k.pressedAt < RING_MS;
                drawFace(c, k, in, now);
                if (k != sel) {
                    drawGlyph(c, k, in, false, now);
                }
            }
        }
        // The light stands over the chosen key (gliding there), with what the key says on it
        if (sel != null) {
            float in = comeIn(sel, now);
            drawRing(c, sel, now);
            drawLight(c, pressScale(sel, now), in);
            boolean there = Math.abs(lit.centerX() - sel.r.centerX()) < sel.r.width() * 0.45f
                    && Math.abs(lit.centerY() - sel.r.centerY()) < sel.r.height() * 0.45f;
            drawGlyph(c, sel, in, there, now);
        }
        drawFlying(c, now);
        drawHints(c);
        c.restoreToCount(placed);
        if (busy || flyText != null) {
            postInvalidateOnAnimation();
        }
        else if (hasText) {
            // The cursor blinks
            postInvalidateDelayed(120);
        }
    }

    /** The panel: a deep shadow, heavy frost, a breath of both colours from below, a grip on top. */
    private void drawPanel(Canvas c) {
        float r = skin.corner(20) * d;
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        for (int i = 5; i >= 1; i--) {
            float spread = i * 2.8f * d;
            paint.setColor((0x0C + (5 - i) * 0x09) << 24);
            tmp.set(panel.left - spread, panel.top - spread * 0.4f, panel.right + spread, panel.bottom + spread * 1.5f);
            c.drawRoundRect(tmp, r + spread, r + spread, paint);
        }
        glass.setBounds(Math.round(panel.left), Math.round(panel.top), Math.round(panel.right), Math.round(panel.bottom));
        glass.draw(c);
        if (poolA != null) {
            pool.setShader(poolA);
            c.drawRoundRect(panel, r, r, pool);
            pool.setShader(poolB);
            c.drawRoundRect(panel, r, r, pool);
        }
        // The grip: it can be moved (the right stick, or a finger here)
        float gw = moving ? 48 * d : 32 * d;
        tmp.set(panel.centerX() - gw / 2f, panel.top + 5 * d, panel.centerX() + gw / 2f, panel.top + 8.5f * d);
        if (moving) {
            colourFace.setShader(over(bothColours, tmp));
            colourFace.setAlpha(255);
            c.drawRoundRect(tmp, 2 * d, 2 * d, colourFace);
        }
        else {
            paint.setColor(0x40FFFFFF);
            c.drawRoundRect(tmp, 2 * d, 2 * d, paint);
        }
    }

    /** How far a key of a new page has come in (0..1): nearest to where it began, first. */
    private float comeIn(Key k, long now) {
        if (pageChangedAt == 0 || !animations) {
            return 1f;
        }
        long since = now - pageChangedAt;
        if (since >= PAGE_MS + PAGE_SPREAD_MS) {
            return 1f;
        }
        float away = Math.min(1f, Math.abs(k.r.centerX() - pageFromX) / Math.max(1f, panel.width() * 0.7f));
        float f = (since - away * PAGE_SPREAD_MS) / PAGE_MS;
        if (f <= 0f) {
            return 0f;
        }
        return f >= 1f ? 1f : 1f - (1f - f) * (1f - f);
    }

    /** A key pressed shrinks to 0.9 and springs back in a quarter of a second. */
    private float pressScale(Key k, long now) {
        long t = now - k.pressedAt;
        if (t >= PRESS_MS || !animations) {
            return 1f;
        }
        return 0.9f + 0.1f * Spring.POP.getInterpolation(t / (float) PRESS_MS);
    }

    /** A key's own face, with a little depth, like a real one. */
    private void drawFace(Canvas c, Key k, float in, long now) {
        if (in <= 0f) {
            return;
        }
        float w = k.r.width();
        float h = k.r.height();
        float rad = skin.corner(10) * d;
        int alpha = Math.round(255 * in);
        int at = c.save();
        c.translate(k.r.left, k.r.top + (1f - in) * 9 * d);
        float pressed = pressScale(k, now);
        if (pressed != 1f) {
            c.scale(pressed, pressed, w / 2f, h / 2f);
        }
        // The lip under it
        lip.setAlpha(Math.round(0x80 * in));
        tmp.set(0, 1.8f * d, w, h + 1.8f * d);
        c.drawRoundRect(tmp, rad, rad, lip);
        tmp.set(0, 0, w, h);
        Paint face;
        if (isOn(k)) {
            colourFace.setShader(over(bothColours, tmp));
            face = colourFace;
        }
        else if (k.type == ENTER) {
            colourFace.setShader(over(enterColours, tmp));
            face = colourFace;
        }
        else {
            face = k.type == CHAR || k.type == SPACE ? keyFace : specialFace;
        }
        face.setAlpha(alpha);
        c.drawRoundRect(tmp, rad, rad, face);
        // Its button was pressed: it lights up, and the light goes
        float since = (now - k.pressedAt) / (float) RING_MS;
        if (since < 1f && animations) {
            colourFace.setShader(over(bothColours, tmp));
            colourFace.setAlpha(Math.round(0xB3 * (1f - since) * in));
            c.drawRoundRect(tmp, rad, rad, colourFace);
        }
        // A fine light along its top edge
        keyEdge.setAlpha(alpha);
        float edge = keyEdge.getStrokeWidth() / 2f;
        tmp.inset(edge, edge);
        c.drawRoundRect(tmp, rad, rad, keyEdge);
        c.restoreToCount(at);
    }

    /** Shift while it's on, the emoji key on its own page. */
    private boolean isOn(Key k) {
        return (k.type == SHIFT && shifted()) || (k.type == EMOJI && page == PAGE_EMOJI);
    }

    /** A key pressed sends a ring of light out. */
    private void drawRing(Canvas c, Key k, long now) {
        float f = (now - k.pressedAt) / (float) RING_MS;
        if (f >= 1f || !animations) {
            return;
        }
        float out = (3f + 11f * (1f - (1f - f) * (1f - f))) * d;
        tmp.set(k.r);
        tmp.inset(-out, -out);
        float rad = skin.corner(12) * d + out;
        ring.setShader(over(bothColours, tmp));
        ring.setAlpha(Math.round(0xCC * (1f - f) * (1f - f)));
        ring.setStrokeWidth((2.4f - 1.6f * f) * d);
        c.drawRoundRect(tmp, rad, rad, ring);
    }

    /** The chosen key stands up: larger than the others, in the theme's light, glowing round it. */
    private void drawLight(Canvas c, float pressed, float in) {
        tmp.set(lit);
        tmp.inset(-2.5f * d, -2.5f * d);
        tmp.offset(0, -1.5f * d);
        tmp.inset(tmp.width() * (1f - pressed) / 2f, tmp.height() * (1f - pressed) / 2f);
        float rad = skin.corner(12) * d;
        paint.setShader(null);
        paint.setColor(0x66000000);
        tmp.offset(0, 3 * d);
        c.drawRoundRect(tmp, rad, rad, paint);
        tmp.offset(0, -3 * d);
        glow.setShader(over(bothColours, tmp));
        for (int i = 4; i >= 1; i--) {
            float spread = i * 2.3f * d;
            glow.setAlpha(Math.round((0x30 - i * 9) * in));
            tmp.inset(-spread, -spread);
            c.drawRoundRect(tmp, rad + spread, rad + spread, glow);
            tmp.inset(spread, spread);
        }
        paint.setAlpha(255);
        paint.setShader(over(litColours, tmp));
        c.drawRoundRect(tmp, rad, rad, paint);
        paint.setShader(null);
    }

    /** The letter that was just typed goes up to the text. */
    private void drawFlying(Canvas c, long now) {
        if (flyText == null) {
            return;
        }
        float f = (now - flyAt) / (float) FLY_MS;
        if (f >= 1f) {
            flyText = null;
            return;
        }
        float e = 1f - (1f - f) * (1f - f);
        text.setTypeface(PocketFonts.medium());
        text.setTextSize((18f - 5f * e) * d);
        text.setColor(withAlpha(0xFFFFFFFF, Math.round(230 * (1f - f * f))));
        float y = flyY + (fieldTop() + fieldH() / 2f - flyY) * e;
        c.drawText(flyText, flyX + (cursorX - flyX) * e, y - (text.descent() + text.ascent()) / 2f, text);
    }

    /** The slim box with what's typed: the language, the text, the cursor, how to move the panel. */
    private void drawField(Canvas c, long now) {
        float left = panel.left + sidePad();
        float maxW = panel.width() - 2 * sidePad();
        float top = fieldTop();
        float bh = fieldH();
        float rad = Math.min(skin.corner(12) * d, bh / 2f);
        tmp.set(left, top, left + maxW, top + bh);
        paint.setShader(null);
        paint.setColor(skin.well);
        c.drawRoundRect(tmp, rad, rad, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, d));
        paint.setColor(hasText ? Skin.withAlpha(skin.accent, 0x73) : skin.lineHi);
        c.drawRoundRect(tmp, rad, rad, paint);
        paint.setStyle(Paint.Style.FILL);
        float cy = top + bh / 2f;

        // The language (and shift), as small lit badges inside the box
        String badge = page == PAGE_EMOJI ? "\u263A" : page != PAGE_LETTERS ? "#+=" : "ar".equals(lang) ? "\u0639" : "EN";
        text.setTextSize(10.5f * d);
        text.setTypeface(PocketFonts.bold());
        float half = bh / 2f - 4 * d;
        float in = Math.max(3 * d, rad - 4 * d);
        float bw = Math.max(28 * d, text.measureText(badge) + 14 * d);
        RectF b = new RectF(left + 4 * d, cy - half, left + 4 * d + bw, cy + half);
        colourFace.setShader(over(bothColours, b));
        colourFace.setAlpha(255);
        c.drawRoundRect(b, in, in, colourFace);
        text.setColor(skin.onAccent);
        c.drawText(badge, b.centerX(), cy - (text.descent() + text.ascent()) / 2f, text);
        float tx = b.right + 10 * d;
        if (shifted() && page == PAGE_LETTERS) {
            RectF s = new RectF(b.right + 5 * d, cy - half, b.right + 5 * d + 26 * d, cy + half);
            paint.setColor(caps ? 0xFFFFFFFF : skin.tile);
            c.drawRoundRect(s, in, in, paint);
            drawShift(c, s.centerX(), cy, 11 * d, caps ? 0xFF111114 : 0xFFFFFFFF, true);
            tx = s.right + 10 * d;
        }
        text.setTypeface(PocketFonts.medium());

        float end = left + maxW - 10 * d;
        if (maxW > 330 * d) {
            // The right stick moves the keyboard: said here, where the panel is held
            small.setTextSize(9.5f * d);
            small.setTextAlign(Paint.Align.LEFT);
            String words = getContext().getString(R.string.pocket_kb_h_move);
            float ww = small.measureText(words);
            float gw = badgeWidth("RS");
            float x = end - ww - 4 * d - gw;
            drawBadge(c, "RS", x, cy, gw, moving ? 0xFFFFFFFF : 0xB3FFFFFF);
            small.setColor(moving ? 0xFFFFFFFF : skin.faint);
            c.drawText(words, end - ww, cy - (small.descent() + small.ascent()) / 2f, small);
            end = x - 8 * d;
        }

        float room = Math.max(0f, end - tx - 4 * d);
        small.setTextSize(14 * d);
        small.setTextAlign(Paint.Align.LEFT);
        float base = cy - (small.descent() + small.ascent()) / 2f;
        cursorX = tx;
        if (!hasText) {
            small.setColor(0x80FFFFFF);
            c.drawText(TextUtils.ellipsize(getContext().getString(R.string.pocket_kb_no_field), small, room,
                    TextUtils.TruncateAt.END).toString(), tx, base, small);
            return;
        }
        String bs = before.toString().replace('\n', ' ');
        String as = after.toString().replace('\n', ' ');
        // Arabic starts at the other end, with the cursor to the left of what is written
        String all = bs + as;
        boolean rtl = all.trim().isEmpty() ? "ar".equals(lang)
                : android.text.TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(all, 0, all.length());
        float from = rtl ? tx + room : tx;
        float way = rtl ? -1f : 1f;
        small.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
        if (bs.isEmpty() && as.isEmpty() && placeholder.length() > 0) {
            small.setColor(skin.faint);
            String ph = TextUtils.ellipsize(placeholder, small, Math.max(0f, room - 6 * d), TextUtils.TruncateAt.END).toString();
            c.drawText(ph, from + way * 6 * d, base, small);
        }
        // Keep the cursor in view: as much of what's before it as fits in two thirds
        small.setColor(0xFFFFFFFF);
        String shownB = TextUtils.ellipsize(bs, small, room * 0.7f, TextUtils.TruncateAt.START).toString();
        float bW = small.measureText(shownB);
        c.drawText(shownB, from, base, small);
        float cx = from + way * (bW + 2 * d);
        cursorX = cx;
        // The cursor: solid while typing, blinking after
        long since = now - lastTyped;
        boolean on = since < 500 || (since / 530) % 2 == 0;
        if (on) {
            float far = cx + way * 2.2f * d;
            paint.setColor(skin.accent);
            c.drawRoundRect(new RectF(Math.min(cx, far), cy - 9 * d, Math.max(cx, far), cy + 9 * d), d, d, paint);
        }
        small.setColor(0x99FFFFFF);
        String shownA = TextUtils.ellipsize(as, small, Math.max(0, room - bW - 8 * d), TextUtils.TruncateAt.END).toString();
        c.drawText(shownA, cx + way * 6 * d, base, small);
        small.setTextAlign(Paint.Align.LEFT);
    }

    private static int withAlpha(int color, int alpha) {
        int a = ((color >>> 24) * alpha) / 255;
        return (a << 24) | (color & 0x00FFFFFF);
    }

    /** The button that does what a key does, or null. */
    private static String buttonOf(int type) {
        switch (type) {
            case SHIFT:
                return "L2";
            case DELETE:
                return "X";
            case SYMBOLS:
                return "R2";
            case LANGUAGE:
                return "SEL";
            case SPACE:
                return "Y";
            case ENTER:
                return "START";
            default:
                return null;
        }
    }

    private float badgeWidth(String name) {
        text.setTypeface(PocketFonts.bold());
        text.setTextSize(7f * d);
        return Math.max(11.5f * d, text.measureText(name) + 7 * d);
    }

    /** A button's name in a small outlined pill (x: its left edge). */
    private void drawBadge(Canvas c, String name, float x, float cy, float w, int ink) {
        float half = 5.75f * d;
        RectF pill = new RectF(x, cy - half, x + w, cy + half);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 0.8f * d));
        paint.setColor(withAlpha(ink, 0x80));
        c.drawRoundRect(pill, half, half, paint);
        paint.setStyle(Paint.Style.FILL);
        text.setTypeface(PocketFonts.bold());
        text.setTextSize(7f * d);
        text.setColor(ink);
        c.drawText(name, pill.centerX(), cy - (text.descent() + text.ascent()) / 2f, text);
    }

    /** What a key says, and beside it the button that does the same. raised: it stands in the light. */
    private void drawGlyph(Canvas c, Key k, float in, boolean raised, long now) {
        if (in <= 0f) {
            return;
        }
        int alpha = Math.round(255 * in);
        float w = k.r.width();
        float h = k.r.height();
        int at = c.save();
        c.translate(k.r.left, k.r.top + (1f - in) * 9 * d - (raised ? 1.5f * d : 0f));
        float scale = pressScale(k, now) * (raised ? 1.1f : 1f);
        if (scale != 1f) {
            c.scale(scale, scale, w / 2f, h / 2f);
        }
        int full = raised ? skin.onPrimary : isOn(k) ? skin.onAccent : k.type == ENTER ? enterInk : 0xF2FFFFFF;
        int ink = withAlpha(full, alpha);
        float cy = h / 2f;
        float glyph = Math.min(h * 0.46f, 16 * d);

        boolean words = k.type == CHAR || k.type == SPACE || k.type == SYMBOLS || k.type == MORE
                || (k.type == ENTER && !k.text.isEmpty());
        float size = 0f;
        float own;
        if (words) {
            boolean arabic = k.type == CHAR && !k.text.isEmpty() && k.text.charAt(0) >= 0x0600 && k.text.charAt(0) <= 0x06FF;
            boolean emoji = page == PAGE_EMOJI && k.type == CHAR;
            size = Math.min((emoji ? 18 : k.type == CHAR ? (arabic ? 19 : 17) : 12.5f) * d, h * 0.62f);
            text.setTypeface(k.type == CHAR ? PocketFonts.medium() : PocketFonts.semibold());
            text.setTextSize(size);
            own = text.measureText(k.label);
        }
        else {
            own = k.type == LANGUAGE ? glyph * 2.1f : glyph * 1.2f;
        }

        // The button beside it, when there's room for both
        String button = buttonOf(k.type);
        float cx = w / 2f;
        if (button != null) {
            float bw = badgeWidth(button);
            float gap = 5 * d;
            int faded = withAlpha(full, Math.round(alpha * (raised ? 0.8f : 0.68f)));
            if (k.type == SPACE) {
                if (own / 2f + gap + bw + 7 * d < w / 2f) {
                    drawBadge(c, button, w - bw - 7 * d, cy, bw, faded);
                }
            }
            else if (own + gap + bw <= w - 9 * d) {
                cx = (w - gap - bw) / 2f;
                drawBadge(c, button, cx + own / 2f + gap, cy, bw, faded);
            }
        }

        if (words) {
            text.setTypeface(k.type == CHAR ? PocketFonts.medium() : PocketFonts.semibold());
            text.setTextSize(size);
            // The space bar only says its language, quietly
            text.setColor(k.type == SPACE ? withAlpha(full, Math.round(alpha * 0.65f)) : ink);
            c.drawText(k.label, cx, cy - (text.descent() + text.ascent()) / 2f, text);
        }
        else {
            switch (k.type) {
                case SHIFT:
                    drawShift(c, cx, caps ? cy - 1.5f * d : cy, glyph, ink, shifted());
                    if (caps) {
                        // It stays on: a line under the arrow
                        strokeIcon(ink, 1.7f);
                        c.drawLine(cx - glyph * 0.26f, cy + glyph * 0.56f, cx + glyph * 0.26f, cy + glyph * 0.56f, icon);
                        icon.setStyle(Paint.Style.FILL);
                    }
                    break;
                case DELETE:
                    drawDelete(c, cx, cy, glyph, ink);
                    break;
                case LEFT:
                    drawChevron(c, cx, cy, glyph * 0.8f, ink, -1);
                    break;
                case RIGHT:
                    drawChevron(c, cx, cy, glyph * 0.8f, ink, 1);
                    break;
                case EMOJI:
                    drawSmiley(c, cx, cy, glyph, ink);
                    break;
                case LANGUAGE:
                    drawGlobe(c, cx - glyph * 0.55f, cy, glyph * 0.9f, ink);
                    text.setTextSize(10.5f * d);
                    text.setTypeface(PocketFonts.semibold());
                    text.setColor(ink);
                    c.drawText(k.label, cx + glyph * 0.6f, cy - (text.descent() + text.ascent()) / 2f, text);
                    break;
                default:
                    drawEnter(c, cx, cy, glyph, ink);
                    break;
            }
        }
        c.restoreToCount(at);
    }

    private void strokeIcon(int color, float width) {
        icon.setColor(color);
        icon.setStrokeWidth(width * d);
        icon.setStrokeJoin(Paint.Join.ROUND);
        icon.setStrokeCap(Paint.Cap.ROUND);
        icon.setStyle(Paint.Style.STROKE);
    }

    private void drawShift(Canvas c, float cx, float cy, float s, int color, boolean filled) {
        strokeIcon(color, 1.7f);
        icon.setStyle(filled ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
        path.reset();
        float h = s / 2f;
        path.moveTo(cx, cy - h);
        path.lineTo(cx + h, cy);
        path.lineTo(cx + h * 0.45f, cy);
        path.lineTo(cx + h * 0.45f, cy + h * 0.8f);
        path.lineTo(cx - h * 0.45f, cy + h * 0.8f);
        path.lineTo(cx - h * 0.45f, cy);
        path.lineTo(cx - h, cy);
        path.close();
        c.drawPath(path, icon);
        icon.setStyle(Paint.Style.FILL);
    }

    private void drawDelete(Canvas c, float cx, float cy, float s, int color) {
        strokeIcon(color, 1.7f);
        float h = s / 2f;
        path.reset();
        path.moveTo(cx - h * 1.2f, cy);
        path.lineTo(cx - h * 0.5f, cy - h * 0.75f);
        path.lineTo(cx + h * 1.1f, cy - h * 0.75f);
        path.lineTo(cx + h * 1.1f, cy + h * 0.75f);
        path.lineTo(cx - h * 0.5f, cy + h * 0.75f);
        path.close();
        c.drawPath(path, icon);
        c.drawLine(cx - h * 0.05f, cy - h * 0.32f, cx + h * 0.6f, cy + h * 0.32f, icon);
        c.drawLine(cx + h * 0.6f, cy - h * 0.32f, cx - h * 0.05f, cy + h * 0.32f, icon);
        icon.setStyle(Paint.Style.FILL);
    }

    private void drawEnter(Canvas c, float cx, float cy, float s, int color) {
        strokeIcon(color, 1.8f);
        float h = s / 2f;
        path.reset();
        path.moveTo(cx + h, cy - h * 0.8f);
        path.lineTo(cx + h, cy + h * 0.2f);
        path.lineTo(cx - h, cy + h * 0.2f);
        c.drawPath(path, icon);
        path.reset();
        path.moveTo(cx - h * 0.45f, cy - h * 0.35f);
        path.lineTo(cx - h, cy + h * 0.2f);
        path.lineTo(cx - h * 0.45f, cy + h * 0.75f);
        c.drawPath(path, icon);
        icon.setStyle(Paint.Style.FILL);
    }

    private void drawChevron(Canvas c, float cx, float cy, float s, int color, int dir) {
        strokeIcon(color, 2f);
        float h = s / 2f;
        path.reset();
        path.moveTo(cx - dir * h * 0.4f, cy - h);
        path.lineTo(cx + dir * h * 0.4f, cy);
        path.lineTo(cx - dir * h * 0.4f, cy + h);
        c.drawPath(path, icon);
        icon.setStyle(Paint.Style.FILL);
    }

    /** The emoji key: a round face. */
    private void drawSmiley(Canvas c, float cx, float cy, float s, int color) {
        strokeIcon(color, 1.6f);
        float h = s / 2f;
        c.drawCircle(cx, cy, h, icon);
        tmp.set(cx - h * 0.55f, cy - h * 0.5f, cx + h * 0.55f, cy + h * 0.6f);
        c.drawArc(tmp, 25, 130, false, icon);
        icon.setStyle(Paint.Style.FILL);
        c.drawCircle(cx - h * 0.35f, cy - h * 0.25f, 1.3f * d, icon);
        c.drawCircle(cx + h * 0.35f, cy - h * 0.25f, 1.3f * d, icon);
    }

    /** The language key: a globe. */
    private void drawGlobe(Canvas c, float cx, float cy, float s, int color) {
        strokeIcon(color, 1.4f);
        float h = s / 2f;
        c.drawCircle(cx, cy, h, icon);
        c.drawLine(cx - h, cy, cx + h, cy, icon);
        tmp.set(cx - h * 0.45f, cy - h, cx + h * 0.45f, cy + h);
        c.drawOval(tmp, icon);
        icon.setStyle(Paint.Style.FILL);
    }

    /** What the other buttons do (the keys say their own button's name): as many as fit. */
    private void drawHints(Canvas c) {
        Context ctx = getContext();
        String[][] hints = {
                {"A", ctx.getString(R.string.pocket_kb_h_type)},
                {"B", ctx.getString(R.string.pocket_kb_h_close)},
                {"L1 R1", ctx.getString(R.string.pocket_kb_h_cursor)},
                {"R3", ctx.getString(R.string.pocket_kb_h_home)},
        };
        small.setTextSize(9.5f * d);
        small.setTextAlign(Paint.Align.LEFT);
        float space = 13 * d;
        float room = panel.width() - 2 * sidePad();
        float total = 0;
        int shown = 0;
        float[] pills = new float[hints.length];
        for (int i = 0; i < hints.length; i++) {
            pills[i] = badgeWidth(hints[i][0]);
            float next = total + pills[i] + 4 * d + small.measureText(hints[i][1]) + (i > 0 ? space : 0);
            if (next > room) {
                break;
            }
            total = next;
            shown++;
        }
        float x = panel.centerX() - total / 2f;
        float cy = panel.bottom - 4 * d - hintBar() / 2f;
        for (int i = 0; i < shown; i++) {
            if (i == 0) {
                // A, the one that types, in the look's own light
                float half = 5.75f * d;
                tmp.set(x, cy - half, x + pills[i], cy + half);
                paint.setColor(0xFFFFFFFF);
                paint.setShader(over(litColours, tmp));
                c.drawRoundRect(tmp, half, half, paint);
                paint.setShader(null);
                text.setTypeface(PocketFonts.bold());
                text.setTextSize(7f * d);
                text.setColor(skin.onPrimary);
                c.drawText(hints[i][0], tmp.centerX(), cy - (text.descent() + text.ascent()) / 2f, text);
            }
            else {
                drawBadge(c, hints[i][0], x, cy, pills[i], 0xD9FFFFFF);
            }
            small.setColor(skin.soft);
            c.drawText(hints[i][1], x + pills[i] + 4 * d, cy - (small.descent() + small.ascent()) / 2f, small);
            x += pills[i] + 4 * d + small.measureText(hints[i][1]) + space;
        }
        text.setTypeface(PocketFonts.medium());
    }

    // ---- Touch --------------------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX() - offX;
        float y = e.getY() - baseY() - offY;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN && x >= panel.left && x <= panel.right
                && y >= panel.top && y < keysTop() - 2 * d) {
            // The grip and the text box at the top: the panel follows the finger
            dragging = true;
            dragX = e.getX();
            dragY = e.getY();
            setMoving(true);
            return true;
        }
        if (dragging) {
            if (action == MotionEvent.ACTION_MOVE) {
                nudge(e.getX() - dragX, e.getY() - dragY);
                dragX = e.getX();
                dragY = e.getY();
            }
            else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                setMoving(false);
            }
            // Android asks again where the panel takes touches
            requestLayout();
            if (getRootView() != null) {
                getRootView().requestLayout();
            }
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
            pick(x, y);
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_UP) {
            if (pick(x, y)) {
                Key k = selected();
                if (k != null && listener != null) {
                    listener.onKey(k);
                }
            }
            return true;
        }
        return true;
    }

    private boolean pick(float x, float y) {
        for (int i = 0; i < rows.size(); i++) {
            List<Key> line = rows.get(i);
            for (int j = 0; j < line.size(); j++) {
                if (line.get(j).r.contains(x, y)) {
                    if (row != i || col != j) {
                        row = i;
                        col = j;
                        glide();
                    }
                    return true;
                }
            }
        }
        return false;
    }

}
