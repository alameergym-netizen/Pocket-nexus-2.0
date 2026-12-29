package com.limelight.pocket.keyboard;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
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
import com.limelight.pocket.ui.PocketTheme;
import com.limelight.pocket.ui.Spring;

import java.util.ArrayList;
import java.util.List;

/**
 * The controller keyboard itself: a floating frosted panel, laid out like the iPhone's keyboard
 * (English, and Arabic in the iPhone's order), with the text being typed in a slim box at its
 * top. The chosen key is lit white and the light glides from key to key; a key pressed gives a
 * little and springs back, with a light tap of haptics. Pages: letters, 123, #+= and emoji. It
 * is sized for a handheld held sideways (never more than about half the screen's height) and can
 * sit in the middle, on the left or on the right (R3), so the app's own text box stays in view.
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
    private final Path path = new Path();
    private final RectF tmp = new RectF();
    private final RectF panel = new RectF();
    private final int accent;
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
        accent = PocketTheme.accent(c);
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
        int saved = p.getInt(PocketKeyboardService.KEY_DOCK, DOCK_CENTER);
        if (saved != dock) {
            dock = Math.max(DOCK_CENTER, Math.min(DOCK_RIGHT, saved));
            laidOut = false;
            litSet = false;
        }
        requestLayout();
        invalidate();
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

    /** R3: the panel moves on (middle, left, right) and the choice is kept. */
    public void cycleDock() {
        dock = (dock + 1) % 3;
        PocketKeyboardService.prefs(getContext()).edit().putInt(PocketKeyboardService.KEY_DOCK, dock).apply();
        laidOut = false;
        litSet = false;
        haptic(true);
        if (animations) {
            float from = dock == DOCK_LEFT ? 40 * d : dock == DOCK_RIGHT ? -40 * d : 0;
            setTranslationX(from);
            animate().translationX(0).setDuration(200).setInterpolator(new DecelerateInterpolator(1.8f)).start();
        }
        invalidate();
    }

    public int dock() {
        return dock;
    }

    private void changedPage() {
        pageChangedAt = animations ? SystemClock.uptimeMillis() : 0;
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
        layoutPanel(getWidth(), getHeight());
        return new RectF(panel);
    }

    /** Coming up: the panel rises into place. */
    public void animateIn() {
        if (!animations) {
            setTranslationY(0);
            setAlpha(1f);
            return;
        }
        setTranslationY(28 * d);
        setAlpha(0f);
        animate().translationY(0).alpha(1f).setDuration(190)
                .setInterpolator(new DecelerateInterpolator(2f)).start();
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
        Key k = selected();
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
        return 8 * d;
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
        float h = fixedHeight() + rows.size() * keyH + (rows.size() - 1) * gap();
        setMeasuredDimension(w, Math.round(h));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        laidOut = false;
        litSet = false;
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
        layoutPanel(getWidth(), getHeight());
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

    @Override
    protected void onDraw(Canvas c) {
        if (!laidOut) {
            layoutKeys();
        }
        Key sel = selected();
        if (!litSet && sel != null) {
            lit.set(sel.r);
            litSet = true;
        }
        float r = 22 * d;
        // A floating panel (round corners all round, the app showing round it)
        path.reset();
        path.addRoundRect(panel, r, r, Path.Direction.CW);
        // Its soft shadow
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x40000000);
        tmp.set(panel.left - 3 * d, panel.top + 3 * d, panel.right + 3 * d, panel.bottom + 5 * d);
        c.drawRoundRect(tmp, r + 3 * d, r + 3 * d, paint);
        paint.setShader(new LinearGradient(0, panel.top, 0, panel.bottom, 0xF51C1C24, 0xFC09090D, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        // The accent, faint, glowing up from the bottom
        paint.setShader(new android.graphics.RadialGradient(panel.centerX(), panel.bottom * 1.15f, panel.width() * 0.55f,
                (accent & 0x00FFFFFF) | 0x26000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawPath(path, paint);
        // A hairline rim, brighter at the top
        paint.setShader(new LinearGradient(0, panel.top, 0, panel.bottom, 0x33FFFFFF, 0x0DFFFFFF, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, 1f * d));
        c.drawPath(path, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);

        drawField(c);

        // A new page: its keys come in (a fade and a little rise)
        float enter = 1f;
        long sincePage = SystemClock.uptimeMillis() - pageChangedAt;
        if (pageChangedAt > 0 && sincePage < 160) {
            enter = new DecelerateInterpolator(1.8f).getInterpolation(sincePage / 160f);
        }
        int saved = c.save();
        if (enter < 1f) {
            c.translate(0, (1f - enter) * 6 * d);
        }

        // The light under the chosen key (gliding), a soft glow round it
        if (sel != null) {
            float pressed = pressScale(sel);
            tmp.set(lit);
            float dx = tmp.width() * (1 - pressed) / 2f;
            float dy = tmp.height() * (1 - pressed) / 2f;
            tmp.inset(dx, dy);
            for (int i = 3; i >= 1; i--) {
                glow.setColor((accent & 0x00FFFFFF) | ((0x1C - i * 4) << 24));
                tmp.inset(-i * 2.5f * d, -i * 2.5f * d);
                c.drawRoundRect(tmp, 11 * d + i * 2.5f * d, 11 * d + i * 2.5f * d, glow);
                tmp.inset(i * 2.5f * d, i * 2.5f * d);
            }
            tmp.inset(-1.5f * d, -1.5f * d);
            paint.setColor(0xFFFFFFFF);
            c.drawRoundRect(tmp, 11 * d, 11 * d, paint);
        }
        int alpha = Math.round(255 * enter);
        for (List<Key> line : rows) {
            for (Key k : line) {
                drawKey(c, k, k == sel, alpha);
            }
        }
        c.restoreToCount(saved);
        drawHints(c);
        boolean pressing = sel != null && SystemClock.uptimeMillis() - sel.pressedAt < 260;
        if (enter < 1f || pressing) {
            postInvalidateOnAnimation();
        }
        else if (hasText) {
            // The cursor blinks
            postInvalidateDelayed(120);
        }
    }

    /** A key pressed shrinks to 0.9 and springs back in a quarter of a second. */
    private float pressScale(Key k) {
        long t = SystemClock.uptimeMillis() - k.pressedAt;
        if (t >= 240 || !animations) {
            return 1f;
        }
        float f = t / 240f;
        return 0.9f + 0.1f * Spring.POP.getInterpolation(f);
    }

    /** The slim box with what's typed: the language, the text, the cursor. */
    private void drawField(Canvas c) {
        float left = panel.left + sidePad();
        float maxW = panel.width() - 2 * sidePad();
        float top = fieldTop();
        float bh = fieldH();
        tmp.set(left, top, left + maxW, top + bh);
        paint.setColor(0x14FFFFFF);
        c.drawRoundRect(tmp, bh / 2f, bh / 2f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, d));
        paint.setColor(hasText ? (accent & 0x00FFFFFF) | 0x80000000 : 0x1FFFFFFF);
        c.drawRoundRect(tmp, bh / 2f, bh / 2f, paint);
        paint.setStyle(Paint.Style.FILL);
        float cy = top + bh / 2f;

        // The language (and shift), as small lit badges inside the box
        String badge = page == PAGE_EMOJI ? "☺" : page != PAGE_LETTERS ? "#+=" : "ar".equals(lang) ? "ع" : "EN";
        text.setTextSize(10.5f * d);
        text.setTypeface(PocketFonts.bold());
        float half = bh / 2f - 4 * d;
        float bw = Math.max(28 * d, text.measureText(badge) + 14 * d);
        RectF b = new RectF(left + 4 * d, cy - half, left + 4 * d + bw, cy + half);
        paint.setColor(accent);
        c.drawRoundRect(b, half, half, paint);
        text.setColor(isLight(accent) ? 0xFF111114 : 0xFFFFFFFF);
        c.drawText(badge, b.centerX(), cy - (text.descent() + text.ascent()) / 2f, text);
        float tx = b.right + 10 * d;
        if (shifted() && page == PAGE_LETTERS) {
            RectF s = new RectF(b.right + 5 * d, cy - half, b.right + 5 * d + 26 * d, cy + half);
            paint.setColor(caps ? 0xFFFFFFFF : 0x33FFFFFF);
            c.drawRoundRect(s, half, half, paint);
            drawShift(c, s.centerX(), cy, 11 * d, caps ? 0xFF111114 : 0xFFFFFFFF, true);
            tx = s.right + 10 * d;
        }
        text.setTypeface(PocketFonts.medium());

        float room = left + maxW - tx - 14 * d;
        small.setTextSize(14 * d);
        small.setTextAlign(Paint.Align.LEFT);
        float base = cy - (small.descent() + small.ascent()) / 2f;
        if (!hasText) {
            small.setColor(0x80FFFFFF);
            c.drawText(getContext().getString(R.string.pocket_kb_no_field), tx, base, small);
            return;
        }
        String bs = before.toString().replace('\n', ' ');
        String as = after.toString().replace('\n', ' ');
        if (bs.isEmpty() && as.isEmpty() && placeholder.length() > 0) {
            small.setColor(0x66FFFFFF);
            String ph = TextUtils.ellipsize(placeholder, small, room, TextUtils.TruncateAt.END).toString();
            c.drawText(ph, tx + 6 * d, base, small);
        }
        // Keep the cursor in view: as much of what's before it as fits in two thirds
        small.setColor(0xFFFFFFFF);
        String shownB = TextUtils.ellipsize(bs, small, room * 0.7f, TextUtils.TruncateAt.START).toString();
        float bW = small.measureText(shownB);
        c.drawText(shownB, tx, base, small);
        float cx = tx + bW + 2 * d;
        // The cursor: solid while typing, blinking after
        long since = SystemClock.uptimeMillis() - lastTyped;
        boolean on = since < 500 || (since / 530) % 2 == 0;
        if (on) {
            paint.setColor(accent);
            c.drawRoundRect(new RectF(cx, cy - 9 * d, cx + 2.2f * d, cy + 9 * d), d, d, paint);
        }
        small.setColor(0x99FFFFFF);
        String shownA = TextUtils.ellipsize(as, small, Math.max(0, room - bW - 8 * d), TextUtils.TruncateAt.END).toString();
        c.drawText(shownA, cx + 6 * d, base, small);
    }

    private static boolean isLight(int color) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 160;
    }

    private static int withAlpha(int color, int alpha) {
        int a = ((color >>> 24) * alpha) / 255;
        return (a << 24) | (color & 0x00FFFFFF);
    }

    private void drawKey(Canvas c, Key k, boolean sel, int alpha) {
        float rad = 10 * d;
        tmp.set(k.r);
        float pressed = pressScale(k);
        if (pressed < 1f) {
            float dx = tmp.width() * (1 - pressed) / 2f;
            float dy = tmp.height() * (1 - pressed) / 2f;
            tmp.inset(dx, dy);
        }
        boolean special = k.type != CHAR;
        boolean on = (k.type == SHIFT && shifted()) || (k.type == EMOJI && page == PAGE_EMOJI);
        if (!sel) {
            if (on) {
                paint.setColor(withAlpha((accent & 0x00FFFFFF) | 0xD9000000, alpha));
                c.drawRoundRect(tmp, rad, rad, paint);
            }
            else {
                // Glass keys (the special ones a shade darker, like the iPhone's)
                paint.setShader(new LinearGradient(0, tmp.top, 0, tmp.bottom,
                        withAlpha(special ? 0x17FFFFFF : 0x30FFFFFF, alpha),
                        withAlpha(special ? 0x0BFFFFFF : 0x19FFFFFF, alpha), Shader.TileMode.CLAMP));
                c.drawRoundRect(tmp, rad, rad, paint);
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, 0.8f * d));
                paint.setColor(withAlpha(0x14FFFFFF, alpha));
                c.drawRoundRect(tmp, rad, rad, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
        int ink = withAlpha(sel ? 0xFF111114 : on && isLight(accent) ? 0xFF111114 : 0xF2FFFFFF, alpha);
        float cx = tmp.centerX();
        float cy = tmp.centerY();
        float glyph = Math.min(tmp.height() * 0.46f, 16 * d);
        switch (k.type) {
            case SHIFT:
                drawShift(c, cx, cy, glyph, ink, caps);
                return;
            case DELETE:
                drawDelete(c, cx, cy, glyph, ink);
                return;
            case LEFT:
                drawChevron(c, cx, cy, glyph * 0.8f, ink, -1);
                return;
            case RIGHT:
                drawChevron(c, cx, cy, glyph * 0.8f, ink, 1);
                return;
            case EMOJI:
                drawSmiley(c, cx, cy, glyph, ink);
                return;
            case LANGUAGE:
                drawGlobe(c, cx - glyph * 0.55f, cy, glyph * 0.9f, ink);
                text.setTextSize(10.5f * d);
                text.setTypeface(PocketFonts.semibold());
                text.setColor(ink);
                c.drawText(k.label, cx + glyph * 0.6f, cy - (text.descent() + text.ascent()) / 2f, text);
                return;
            case ENTER:
                if (k.text.isEmpty()) {
                    drawEnter(c, cx, cy, glyph, ink);
                    return;
                }
                break;
            default:
                break;
        }
        boolean arabic = k.type == CHAR && !k.text.isEmpty() && k.text.charAt(0) >= 0x0600 && k.text.charAt(0) <= 0x06FF;
        boolean emoji = page == PAGE_EMOJI && k.type == CHAR;
        float size = emoji ? 18 : k.type == CHAR ? (arabic ? 19 : 17) : (k.type == SPACE || k.type == ENTER
                || k.type == SYMBOLS || k.type == MORE ? 12.5f : 15f);
        text.setTextSize(Math.min(size * d, tmp.height() * 0.62f));
        text.setTypeface(k.type == CHAR ? PocketFonts.medium() : PocketFonts.semibold());
        text.setColor(ink);
        if (k.type == SPACE) {
            // A space bar: its language, small
            text.setColor(withAlpha(sel ? 0xB3111114 : 0x99FFFFFF, alpha));
            c.drawText(k.label, cx, cy - (text.descent() + text.ascent()) / 2f, text);
            return;
        }
        c.drawText(k.label, cx, cy - (text.descent() + text.ascent()) / 2f, text);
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

    /** The buttons' jobs: the controller's glyphs and words, as many as fit, most useful first. */
    private void drawHints(Canvas c) {
        Context ctx = getContext();
        String[][] hints = {
                {"A", ctx.getString(R.string.pocket_kb_h_type)},
                {"X", ctx.getString(R.string.pocket_kb_h_delete)},
                {"Y", ctx.getString(R.string.pocket_kb_h_space)},
                {"START", ctx.getString(R.string.pocket_kb_h_enter)},
                {"B", ctx.getString(R.string.pocket_kb_h_close)},
                {"L1 R1", ctx.getString(R.string.pocket_kb_h_cursor)},
                {"L2", ctx.getString(R.string.pocket_kb_h_shift)},
                {"R2", ctx.getString(R.string.pocket_kb_h_symbols)},
                {"SELECT", ctx.getString(R.string.pocket_kb_h_language)},
                {"R3", ctx.getString(R.string.pocket_kb_h_move)},
        };
        small.setTextSize(9f * d);
        small.setTextAlign(Paint.Align.LEFT);
        text.setTypeface(PocketFonts.bold());
        text.setTextSize(7f * d);
        float gh = 12 * d;
        float space = 9 * d;
        float room = panel.width() - 2 * sidePad();
        float total = 0;
        int shown = 0;
        float[] widths = new float[hints.length];
        for (int i = 0; i < hints.length; i++) {
            float gw = hints[i][0].length() == 1 ? gh : text.measureText(hints[i][0]) + 9 * d;
            widths[i] = gw + 4 * d + small.measureText(hints[i][1]);
            float next = total + widths[i] + (i > 0 ? space : 0);
            if (next > room) {
                break;
            }
            total = next;
            shown++;
        }
        float x = panel.centerX() - total / 2f;
        float cy = panel.bottom - 4 * d - hintBar() / 2f;
        for (int i = 0; i < shown; i++) {
            String g = hints[i][0];
            float gw = g.length() == 1 ? gh : text.measureText(g) + 9 * d;
            paint.setColor(0xE6FFFFFF);
            c.drawRoundRect(new RectF(x, cy - gh / 2, x + gw, cy + gh / 2), gh / 2, gh / 2, paint);
            text.setColor(0xFF0B0B0D);
            c.drawText(g, x + gw / 2f, cy - (text.descent() + text.ascent()) / 2f, text);
            small.setColor(0x99FFFFFF);
            c.drawText(hints[i][1], x + gw + 4 * d, cy - (small.descent() + small.ascent()) / 2f, small);
            x += widths[i] + space;
        }
        text.setTypeface(PocketFonts.medium());
    }

    // ---- Touch --------------------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
            pick(e.getX(), e.getY());
            return true;
        }
        if (e.getAction() == MotionEvent.ACTION_UP) {
            if (pick(e.getX(), e.getY())) {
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
