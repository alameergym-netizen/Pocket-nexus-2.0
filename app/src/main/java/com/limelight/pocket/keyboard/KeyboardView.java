package com.limelight.pocket.keyboard;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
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
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The controller keyboard itself: a floating panel (solid: the game never shows through the
 * letters) in the theme's own colours, laid out like the iPhone's keyboard. Along its top the text
 * being typed and what could come next; under it the letters, and in their place the numbers, the
 * emoji or what was copied. The chosen key stands up in the theme's light, which glides from key to
 * key; a key pressed gives a little and springs back. A key held opens its other forms over it. The
 * keys that a button does too wear that button's name. It is sized for a handheld held sideways
 * (never more than about half the screen's height) and can be moved anywhere (the right stick, or a
 * finger on its top).
 */
public final class KeyboardView extends View {

    public interface Listener {
        void onKey(Key key);

        /** Another form of a letter was chosen (a finger held it). */
        default void onForm(String form) {
        }

        /** A finger stayed on something that was copied. */
        default void onHeld(Key key) {
        }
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
    /** Opens what was copied. */
    public static final int CLIPBOARD = 11;
    /** Something offered over the keys. */
    public static final int CHIP = 12;
    /** Something that was copied. */
    public static final int CLIP = 13;
    /** Select all, copy, cut, paste (its index: android.R.id). */
    public static final int EDIT = 14;
    /** A group of emoji. */
    public static final int GROUP = 15;

    static final int PAGE_LETTERS = 0;
    static final int PAGE_SYMBOLS = 1;
    static final int PAGE_MORE = 2;
    static final int PAGE_EMOJI = 3;
    static final int PAGE_CLIPS = 4;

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
        /** Which one it is among its kind. */
        public int index;
        /** The number in its corner (held, it types that), or null. */
        String number;
        Clips.Clip clip;
        /** A card's words, laid out for its width. */
        Layout body;
        /** It is on the part that scrolls. */
        boolean scrolls;
        final RectF r = new RectF();
        /** When it was last pressed (it gives a little, then springs back). */
        long pressedAt;
        /** When it came (a suggestion that wasn't there before). */
        long cameAt;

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

    /** A row of keys. */
    private static final class Line {
        final List<Key> keys = new ArrayList<>();
        /** Its keys fill the panel's width (the others keep the letters' width, in the middle). */
        boolean wide;
        boolean scrolls;
        /** Which group of emoji it belongs to. */
        int group;
        float top;
        float height;
    }

    static final String[][] EN = KeyGrids.EN;
    static final String[][] AR = KeyGrids.AR;
    static final String[][] AR_SHIFT = KeyGrids.AR_SHIFT;

    /** Rows of keys under the strip (what scrolls takes the room of all but the last). */
    private static final int ROWS = 4;
    /** The letters' size on the panel as it is drawn. */
    private static final float LETTER = 20f;

    /** The screen's own: how many pixels a dp is. */
    private final float density;
    /** How many pixels a dp of the panel is: it is drawn for one size, and larger or smaller for others. */
    private float d;
    private final Listener listener;
    private KeyIcons icons;
    /** How large it is and where it sits. */
    private KeyboardPlace place;
    /** The panel's size (px). */
    private float panelW;
    private float panelH;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint cardText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint keyFace = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint specialFace = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint colourFace = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint keyEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pool = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fade = new Paint();
    private final Matrix stretched = new Matrix();
    private final RectF tmp = new RectF();
    private final Path corners = new Path();
    /** The box a letter's ink fills. */
    private final Rect inkBox = new Rect();
    /** How large Arabic letters are drawn, for the Latin ones' size. */
    private float arabicSize = 1f;
    private final RectF at = new RectF();
    private final RectF pill = new RectF();
    private final RectF panel = new RectF();
    /** The box with the text being typed. */
    private final RectF field = new RectF();
    /** What scrolls is seen here. */
    private final RectF area = new RectF();
    /** It fades out at its top and its foot, where there is more of it. */
    private Shader fadeUp;
    private Shader fadeDown;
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

    /** The strip at the top (0), the rows under it, the bottom row. */
    private final List<Line> lines = new ArrayList<>();
    private Line strip = new Line();
    private int row = 2;
    private int col = 4;
    /** Where the letters were left for the strip (-1: they weren't). */
    private float fromX = -1f;
    /** How many keys across what scrolls is. */
    private int across = 1;
    private boolean shift;
    private boolean caps;
    /** Shift went on by itself (a sentence begins): pressing it takes it off. */
    private boolean byItself;
    private int page = PAGE_LETTERS;
    private String lang = "en";
    private int kind = Field.TEXT;
    private String enterLabel = "";
    private CharSequence before = "";
    private CharSequence after = "";
    private CharSequence placeholder = "";
    /** The first few times: what the buttons do shows where the suggestions will be. */
    private boolean greeting;
    private boolean hasText;
    /** Words can be offered in this field: the strip keeps their room. */
    private boolean offers;
    private List<Suggestion> suggestions = Collections.emptyList();
    private List<Clips.Clip> clips = Collections.emptyList();
    private float keyH;
    private boolean laidOut;
    /** Its size is being changed: its corners show, and what does it. */
    private boolean sizing;
    private String sizingHint;
    /** Moved freely with the right stick (px from its usual spot), and kept. */
    private float offX;
    private float offY;
    /** The keyboard's own height (its window is taller: the panel moves round in it). */
    private float contentH;
    /** Being moved now: its rim lights up. */
    private boolean moving;
    private ValueAnimator homeAnim;
    private boolean haptics = true;
    private boolean animations = true;

    /** The light under the chosen key, gliding from the last one. */
    private final RectF lit = new RectF();
    private final RectF litFrom = new RectF();
    private long litAt;
    private boolean litSet;
    private long lastTyped;
    /** A page change: the keys come in (fade and a little rise). */
    private long pageChangedAt;

    /** How far what scrolls is scrolled, and where to. */
    private float scroll;
    private float scrollTo;
    private float scrollMost;
    private long scrolledAt;

    /** The other forms of a key that is held, over it; null: none are open. */
    private String[] forms;
    private int formAt;
    private final RectF formsBox = new RectF();
    private long formsAt;
    private float formW = 1f;
    /** Which side of the key they go on to: 1 right, -1 left. */
    private int formsWay = 1;

    /** A finger on the grip, moving the panel. */
    private boolean dragging;
    /** A finger on what scrolls, moving that. */
    private boolean flicking;
    private float downY;
    private float lastY;
    private long lastMove;
    /** How fast it was pushed (px a ms). */
    private float flick;
    private float dragX;
    private float dragY;
    /** The finger's long press did something: lifting it doesn't. */
    private boolean heldDone;
    private final Runnable fingerHeld = this::held;

    public KeyboardView(Context c, Listener listener) {
        super(c);
        this.listener = listener;
        density = c.getResources().getDisplayMetrics().density;
        d = density;
        icons = new KeyIcons(d);
        ring.setStyle(Paint.Style.STROKE);
        keyEdge.setStyle(Paint.Style.STROKE);
        text.setTextAlign(Paint.Align.CENTER);
        fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        setHapticFeedbackEnabled(true);
        lang = PocketKeyboardService.language(c);
        reloadPrefs();
        build();
    }

    private static Typeface plain(Typeface face) {
        return face != null ? face : Typeface.DEFAULT;
    }

    /** Its settings, read again each time it shows (they live in the app's own process). */
    public void reloadPrefs() {
        SharedPreferences p = PocketKeyboardService.prefs(getContext());
        haptics = p.getBoolean(PocketPrefs.KEY_HAPTICS, true);
        animations = p.getBoolean(PocketPrefs.KEY_ANIMATIONS, true);
        small.setTypeface(plain(PocketFonts.medium()));
        cardText.setTypeface(plain(PocketFonts.regular()));
        arabicSize = arabicSize();
        wear(Skin.of(getContext()));
        String picked = PocketKeyboardService.language(getContext());
        if (!picked.equals(lang)) {
            // (picked in the settings since)
            setLanguage(picked);
        }
        if (!moving && !sizing) {
            usePlace(KeyboardPlace.now(getContext()));
        }
        requestLayout();
        invalidate();
    }

    /** Puts it there, that large. */
    public void usePlace(KeyboardPlace where) {
        if (homeAnim != null) {
            homeAnim.cancel();
            homeAnim = null;
        }
        place = where;
        fit();
        if (getWidth() > 0) {
            place.move(0f, 0f, screenDpW(), screenDpH());
        }
        offX = place.x() * density;
        offY = place.y() * density;
        requestLayout();
        invalidate();
    }

    public KeyboardPlace place() {
        return place;
    }

    /** Keeps where it is and how large, for next time. */
    public void savePlace() {
        SharedPreferences.Editor e = PocketKeyboardService.prefs(getContext()).edit();
        place.save(e);
        e.apply();
    }

    private float screenDpW() {
        return screenWidth() / density;
    }

    /** (its window is as tall as the screen; before it is measured, the screen itself) */
    private float screenDpH() {
        return (getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels) / density;
    }

    /** Everything that goes by the panel's size. */
    private void fit() {
        float w = place.width(screenDpW(), screenDpH()) * density;
        float h = place.height(screenDpW(), screenDpH()) * density;
        contentH = h + floatGap();
        if (w == panelW && h == panelH) {
            return;
        }
        panelW = w;
        panelH = h;
        float was = d;
        d = density * KeyboardPlace.scale(w / density, h / density);
        if (was != d || keyH == 0f) {
            icons = new KeyIcons(d);
            keyEdge.setStrokeWidth(Math.max(1f, 0.8f * d));
            cardText.setTextSize(12.5f * d);
        }
        keyH = (h - keysTop() - 8 * d - (ROWS - 1) * gap()) / ROWS;
        laidOut = false;
        litSet = false;
    }

    /** Its size changed while it shows. */
    private void refit() {
        if (homeAnim != null) {
            homeAnim.cancel();
            homeAnim = null;
        }
        fit();
        offX = place.x() * density;
        offY = place.y() * density;
        if (page == PAGE_EMOJI || page == PAGE_CLIPS) {
            // As many across as there is room for now
            build();
        }
        invalidate();
    }

    /** An edge or a corner is dragged by this much (px). */
    public void dragEdges(int edges, float dx, float dy) {
        place.drag(edges, dx / density, dy / density, screenDpW(), screenDpH());
        refit();
    }

    /** Wider and taller by this much (px), from where it stands. */
    public void grow(float dw, float dh) {
        place.grow(dw / density, dh / density, screenDpW(), screenDpH());
        refit();
    }

    /** Its size is being changed: its corners show. When that ends, the size is kept. */
    public void setSizing(boolean on) {
        if (sizing == on) {
            return;
        }
        sizing = on;
        haptic(on);
        glass.setEdge(on || moving ? skin.accent : 0);
        if (!on) {
            savePlace();
        }
        invalidate();
    }

    public boolean sizing() {
        return sizing;
    }

    /** What ends it, said beside the size (null: nothing). */
    void setSizingHint(String hint) {
        sizingHint = hint;
    }

    /** Puts a look on: the panel, the keys and the light. */
    void wear(Skin look) {
        skin = look;
        glass = look.panelFace(getContext(), 20, false, true);
        // Solid whatever the glass setting says: letters are read here, not the game behind them
        glass.setVeil(0xFF);
        glass.setEdge(moving || sizing ? look.accent : 0);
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
    protected boolean verifyDrawable(Drawable who) {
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

    /** The page with the letters (or with their capitals, or Arabic's marks). */
    boolean onLetters() {
        return page == PAGE_LETTERS;
    }

    boolean onEmoji() {
        return page == PAGE_EMOJI;
    }

    boolean onClips() {
        return page == PAGE_CLIPS;
    }

    /** One capital (or Arabic's marks) for the next key; twice: stays on. */
    public void toggleShift() {
        if (page != PAGE_LETTERS) {
            return;
        }
        if (caps || (shift && byItself)) {
            caps = false;
            shift = false;
        }
        else if (shift) {
            caps = true;
        }
        else {
            shift = true;
        }
        byItself = false;
        if ("ar".equals(lang)) {
            changedPage();
        }
        build();
    }

    /** A sentence begins here (or doesn't): the next letter is a big one. Arabic has none. */
    public void setShift(boolean on) {
        if (caps || page != PAGE_LETTERS || "ar".equals(lang) || shift == on || (!on && !byItself)) {
            return;
        }
        shift = on;
        byItself = on;
        build();
    }

    /** After a letter: a one-time shift goes back off. */
    public void typed() {
        lastTyped = PocketMotion.now();
        Key k = selected();
        if (animations && laidOut && k != null && k.type == CHAR) {
            place(k, at);
            flyText = k.label;
            flyX = at.centerX();
            flyY = at.centerY();
            flyAt = lastTyped;
        }
        greeting = false;
        if (shift && !caps) {
            shift = false;
            byItself = false;
            if ("ar".equals(lang)) {
                changedPage();
            }
            build();
        }
    }

    /** Letters and 123 (R2, and the 123 / ABC key). */
    public void toggleSymbols() {
        show(page == PAGE_LETTERS ? PAGE_SYMBOLS : PAGE_LETTERS);
    }

    /** 123 and #+=. */
    public void toggleMore() {
        show(page == PAGE_MORE ? PAGE_SYMBOLS : PAGE_MORE);
    }

    public void toggleEmoji() {
        show(page == PAGE_EMOJI ? PAGE_LETTERS : PAGE_EMOJI);
    }

    public void toggleClips() {
        show(page == PAGE_CLIPS ? PAGE_LETTERS : PAGE_CLIPS);
    }

    void showLetters() {
        show(PAGE_LETTERS);
    }

    void showNumbers() {
        show(PAGE_SYMBOLS);
    }

    private void show(int which) {
        if (page == which) {
            return;
        }
        boolean lists = page == PAGE_EMOJI || page == PAGE_CLIPS;
        closeForms();
        changedPage();
        page = which;
        scroll = 0;
        scrollTo = 0;
        if (which == PAGE_EMOJI || which == PAGE_CLIPS) {
            // Straight to what it was opened for
            row = 1;
            col = 0;
        }
        else if (lists) {
            row = 2;
            col = 4;
        }
        build(!lists && which != PAGE_EMOJI && which != PAGE_CLIPS);
    }

    /** The kind of text box (an address gets its signs in the bottom row). */
    void setKind(int kind) {
        if (this.kind != kind) {
            this.kind = kind;
            build();
        }
    }

    /** Whether words can be offered in this box (their room stays, so nothing jumps). */
    public void setOffers(boolean on) {
        if (offers != on) {
            offers = on;
            laidOut = false;
            invalidate();
        }
    }

    /** What could come next, the likeliest first (three at the most). */
    public void setSuggestions(List<Suggestion> list) {
        suggestions = list;
        if (page == PAGE_EMOJI || page == PAGE_CLIPS) {
            return;
        }
        boolean there = row == 0;
        buildStrip();
        if (there && strip.keys.isEmpty()) {
            row = 1;
            col = 0;
            glide();
        }
        else if (there) {
            col = Math.min(col, strip.keys.size() - 1);
        }
        if (laidOut) {
            layoutStrip();
        }
        invalidate();
    }

    /** One of them; null: it isn't there any more. */
    Suggestion suggestion(int index) {
        return index >= 0 && index < suggestions.size() ? suggestions.get(index) : null;
    }

    /** What was copied, as the page shows it. */
    public void setClips(List<Clips.Clip> list) {
        clips = list;
        if (page == PAGE_CLIPS) {
            build();
        }
    }

    /** The likeliest suggestion, if it shows (L3 takes it); null: there is none. */
    Suggestion best() {
        return !strip.keys.isEmpty() && strip.keys.get(0).type == CHIP ? suggestion(0) : null;
    }

    /** What the buttons do shows beside the text box until something is typed. */
    void setGreeting(boolean on) {
        greeting = on;
        invalidate();
    }

    /** R3: the panel glides back to its usual spot (the one picked in the settings). */
    public void recenter() {
        final float fromX = offX;
        final float fromY = offY;
        if (homeAnim != null) {
            homeAnim.cancel();
        }
        haptic(true);
        place.home();
        savePlace();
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
            place.at(offX / density, offY / density);
        }
        place.move(dx / density, dy / density, screenDpW(), screenDpH());
        offX = place.x() * density;
        offY = place.y() * density;
        invalidate();
    }

    /** Being moved (its rim lights up); when it stops, the spot is kept for next time. */
    public void setMoving(boolean on) {
        if (moving == on) {
            return;
        }
        moving = on;
        if (!on) {
            savePlace();
        }
        else {
            haptic(false);
        }
        glass.setEdge(on || sizing ? skin.accent : 0);
        invalidate();
    }

    /** Where the panel's top is at its usual spot (the app makes room for that much only). */
    public float homeTop() {
        layoutPanel(contentH);
        return baseY() + panel.top;
    }

    /** How far down the keyboard's own box starts in its (taller) window. */
    private float baseY() {
        return Math.max(0f, getHeight() - contentH);
    }

    private void changedPage() {
        pageChangedAt = animations ? PocketMotion.now() : 0;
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
        lastTyped = PocketMotion.now();
        invalidate();
    }

    public Key selected() {
        if (row < 0 || row >= lines.size() || lines.get(row).keys.isEmpty()) {
            return null;
        }
        List<Key> r = lines.get(row).keys;
        return r.get(Math.max(0, Math.min(r.size() - 1, col)));
    }

    /** The panel on the screen (the rest of the keyboard's window is see-through). */
    public RectF panelRect() {
        layoutPanel(contentH);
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
        build(true);
    }

    /** stay: the light stays on the same special key, wherever the new page has it. */
    private void build(boolean stay) {
        Key keep = stay ? selected() : null;
        lines.clear();
        buildStrip();
        lines.add(strip);
        switch (page) {
            case PAGE_EMOJI:
                buildEmoji();
                break;
            case PAGE_CLIPS:
                buildClips();
                break;
            default:
                buildLetters();
                break;
        }
        lines.add(bottom());
        if (keep != null && row > 0 && keep.type != CHAR && keep.type != CLIP && page != PAGE_EMOJI) {
            // Still on the same special key after the page changed
            for (int i = 1; i < lines.size(); i++) {
                List<Key> keys = lines.get(i).keys;
                for (int j = 0; j < keys.size(); j++) {
                    if (keys.get(j).type == keep.type) {
                        row = i;
                        col = j;
                    }
                }
            }
        }
        row = Math.max(0, Math.min(lines.size() - 1, row));
        if (lines.get(row).keys.isEmpty()) {
            row = lines.size() - 1;
        }
        col = Math.max(0, Math.min(lines.get(row).keys.size() - 1, col));
        laidOut = false;
        litSet = false;
        requestLayout();
        invalidate();
    }

    /** What is along the top beside the text: suggestions, the groups of emoji, or copy and paste. */
    private void buildStrip() {
        List<Key> old = new ArrayList<>(strip.keys);
        strip.keys.clear();
        Context c = getContext();
        if (page == PAGE_EMOJI) {
            strip.keys.add(group(Emoji.RECENT, 0));
            List<Emoji.Group> groups = Emoji.groups(c);
            for (int i = 0; i < groups.size(); i++) {
                strip.keys.add(group(groups.get(i).sign, i + 1));
            }
        }
        else if (page == PAGE_CLIPS) {
            int[] does = {android.R.id.selectAll, android.R.id.copy, android.R.id.cut, android.R.id.paste};
            int[] says = {R.string.pocket_kb_all, R.string.pocket_kb_copy, R.string.pocket_kb_cut, R.string.pocket_kb_paste};
            for (int i = 0; i < does.length; i++) {
                Key k = new Key(EDIT, "", c.getString(says[i]), 1f);
                k.index = does[i];
                strip.keys.add(k);
            }
        }
        else if (!greeting || (!suggestions.isEmpty() && suggestions.get(0).kind != Suggestion.WORD)) {
            long now = PocketMotion.now();
            for (int i = 0; i < suggestions.size(); i++) {
                Suggestion s = suggestions.get(i);
                Key k = new Key(CHIP, s.text, s.shown, 1f);
                k.index = i;
                k.cameAt = now;
                for (Key o : old) {
                    if (o.type == CHIP && o.label.equals(k.label)) {
                        k.cameAt = o.cameAt;
                        k.pressedAt = o.pressedAt;
                    }
                }
                strip.keys.add(k);
            }
        }
    }

    private static Key group(String sign, int index) {
        Key k = new Key(GROUP, sign, 1f);
        k.index = index;
        return k;
    }

    private void buildLetters() {
        boolean ar = "ar".equals(lang);
        String[][] grid = page == PAGE_SYMBOLS ? (ar ? KeyGrids.SYM_AR : KeyGrids.SYM_EN) : page == PAGE_MORE ? KeyGrids.MORE
                : ar ? (shifted() ? AR_SHIFT : AR) : EN;
        boolean letters = page == PAGE_LETTERS;
        for (int i = 0; i < grid.length; i++) {
            Line line = new Line();
            boolean last = i == grid.length - 1;
            if (last) {
                // The third row: shift (or #+= / 123) on the left, delete on the right
                line.keys.add(letters ? new Key(SHIFT, "", ar ? 1.2f : 1.5f)
                        : new Key(MORE, page == PAGE_MORE ? "123" : "#+=", 1.5f));
            }
            for (int j = 0; j < grid[i].length; j++) {
                String s = grid[i][j];
                String t = letters && !ar && shifted() ? s.toUpperCase(Locale.ROOT) : s;
                boolean mark = t.length() == 1 && Character.getType(t.charAt(0)) == Character.NON_SPACING_MARK;
                // A mark alone has nothing to sit on: shown on a stretch line
                Key k = new Key(CHAR, t, mark ? "\u0640" + t : t, last && !letters ? 1.4f : 1f);
                if (letters && i == 0 && !(ar && shifted())) {
                    k.number = KeyGrids.DIGITS.substring(j, j + 1);
                }
                line.keys.add(k);
            }
            if (last) {
                line.keys.add(new Key(DELETE, "", ar && letters ? 1.2f : 1.5f));
            }
            line.wide = last;
            lines.add(line);
        }
    }

    private void buildEmoji() {
        across = Math.max(6, Math.min(13, (int) ((panelW - 2 * sidePad()) / (47 * d))));
        cells(Emoji.recent(getContext()), 0);
        List<Emoji.Group> groups = Emoji.groups(getContext());
        for (int i = 0; i < groups.size(); i++) {
            cells(groups.get(i).all, i + 1);
        }
    }

    private void cells(List<String> all, int group) {
        int most = group == 0 ? Math.min(all.size(), across) : all.size();
        for (int i = 0; i < most; i += across) {
            Line line = new Line();
            line.scrolls = true;
            line.group = group;
            for (int j = i; j < Math.min(most, i + across); j++) {
                Key k = new Key(CHAR, all.get(j), 1f);
                k.scrolls = true;
                line.keys.add(k);
            }
            lines.add(line);
        }
    }

    private void buildClips() {
        across = panelW > 440 * d ? 3 : 2;
        for (int i = 0; i < clips.size(); i += across) {
            Line line = new Line();
            line.scrolls = true;
            for (int j = i; j < Math.min(clips.size(), i + across); j++) {
                Clips.Clip clip = clips.get(j);
                Key k = new Key(CLIP, clip.text, 1f);
                k.index = j;
                k.clip = clip;
                k.scrolls = true;
                line.keys.add(k);
            }
            lines.add(line);
        }
    }

    /** The bottom row, the same on every page (delete joins it where the letters aren't). */
    private Line bottom() {
        boolean ar = "ar".equals(lang);
        boolean lists = page == PAGE_EMOJI || page == PAGE_CLIPS;
        Line line = new Line();
        line.wide = true;
        line.keys.add(new Key(SYMBOLS, page == PAGE_LETTERS ? "123" : ar ? "أبج" : "ABC", 1.5f));
        line.keys.add(new Key(EMOJI, "", 0.95f));
        line.keys.add(new Key(CLIPBOARD, "", 0.95f));
        line.keys.add(new Key(LANGUAGE, ar ? "EN" : "ع", 1.4f));
        if (!lists && kind == Field.EMAIL) {
            line.keys.add(new Key(CHAR, "@", 0.8f));
            line.keys.add(new Key(CHAR, ".", 0.8f));
        }
        else if (!lists && kind == Field.SITE) {
            line.keys.add(new Key(CHAR, "/", 0.8f));
            line.keys.add(new Key(CHAR, ".", 0.8f));
        }
        line.keys.add(new Key(SPACE, " ", getContext().getString(ar ? R.string.pocket_kb_arabic : R.string.pocket_kb_english),
                lists ? 2.5f : kind == Field.EMAIL || kind == Field.SITE ? 2.2f : 3.6f));
        if (lists) {
            line.keys.add(new Key(DELETE, "", 1.3f));
        }
        line.keys.add(new Key(ENTER, enterLabel, 2.05f));
        return line;
    }

    // ---- Moving -------------------------------------------------------------------------

    public void moveH(int dir) {
        if (forms != null) {
            moveForm(dir);
            return;
        }
        fromX = -1f;
        Line line = lines.get(row);
        int to = Math.min(col, line.keys.size() - 1) + dir;
        if (line.scrolls && to < 0 && lines.get(row - 1).scrolls) {
            // Past the end of a line of emoji: on to the next one
            row--;
            to = lines.get(row).keys.size() - 1;
        }
        else if (line.scrolls && to >= line.keys.size() && lines.get(row + 1).scrolls) {
            row++;
            to = 0;
        }
        int n = lines.get(row).keys.size();
        col = n == 0 ? 0 : (to + n) % n;
        glide();
    }

    public void moveV(int dir) {
        if (forms != null) {
            return;
        }
        if (!laidOut) {
            layoutKeys();
        }
        Key s = selected();
        float x = s != null ? s.r.centerX() : 0;
        if (row == 0 && fromX >= 0) {
            // Back from the strip to where the letters were left
            x = fromX;
        }
        fromX = -1f;
        do {
            row = (row + dir + lines.size()) % lines.size();
        }
        while (lines.get(row).keys.isEmpty());
        if (row == 0) {
            fromX = x;
        }
        col = nearest(lines.get(row), x);
        glide();
    }

    private static int nearest(Line line, float x) {
        int best = 0;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < line.keys.size(); i++) {
            float dd = Math.abs(line.keys.get(i).r.centerX() - x);
            if (dd < bestD) {
                bestD = dd;
                best = i;
            }
        }
        return best;
    }

    /** The key of this kind, selected. */
    public void selectType(int type) {
        for (int i = lines.size() - 1; i >= 0; i--) {
            List<Key> line = lines.get(i).keys;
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

    /** The next (or the last) group of emoji. */
    void jumpGroup(int way) {
        openGroup(Math.max(0, Math.min(Emoji.groups(getContext()).size(), groupNow() + way)));
    }

    /** The emoji of one group (0: the ones used last). */
    void openGroup(int group) {
        if (!laidOut) {
            layoutKeys();
        }
        for (int i = 1; i < lines.size(); i++) {
            Line line = lines.get(i);
            if (line.scrolls && line.group == group) {
                row = i;
                col = 0;
                scrollTo = Math.max(0f, Math.min(scrollMost, line.top - area.top));
                glide();
                return;
            }
        }
    }

    /** The group the light is in, or else the one that is seen. */
    private int groupNow() {
        if (row > 0 && row < lines.size() && lines.get(row).scrolls) {
            return lines.get(row).group;
        }
        for (Line line : lines) {
            if (line.scrolls && line.top + line.height - scrollTo > area.top) {
                return line.group;
            }
        }
        return 0;
    }

    /** The chosen key was pressed: it gives a little and springs back, with a light tap. */
    public void press() {
        press(selected());
    }

    /** A button did what this key does (X: delete...): that key answers, wherever the light is. */
    public void press(int type) {
        Key answer = null;
        for (Line line : lines) {
            for (Key k : line.keys) {
                if (k.type == type && answer == null) {
                    answer = k;
                }
            }
        }
        press(answer != null ? answer : selected());
    }

    private void press(Key k) {
        if (k != null) {
            k.pressedAt = PocketMotion.now();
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
        if (animations && laidOut && litSet) {
            litFrom.set(lit);
            litAt = PocketMotion.now();
        }
        else {
            litAt = 0;
        }
        follow();
        invalidate();
    }

    /** What scrolls follows the chosen key: a little of the next line always shows. */
    private void follow() {
        if (!laidOut || row >= lines.size() || !lines.get(row).scrolls) {
            return;
        }
        Line line = lines.get(row);
        float peek = Math.min(line.height * 0.4f, (area.height() - line.height) / 2f);
        scrollTo = Math.min(scrollTo, line.top - peek - area.top);
        scrollTo = Math.max(scrollTo, line.top + line.height + peek - area.bottom);
        scrollTo = Math.max(0f, Math.min(scrollMost, scrollTo));
    }

    /** Where a key is seen (what scrolls moves under the rest). */
    private void place(Key k, RectF out) {
        out.set(k.r);
        if (k.scrolls) {
            out.offset(0, -scroll);
        }
    }

    // ---- The other forms of a held key -----------------------------------------------------

    /** Opens a key's other forms over it (its number, the accents, the hamzas); false: it has none. */
    boolean openForms(Key k) {
        if (k == null || !hasForms(k)) {
            return false;
        }
        if (!laidOut) {
            layoutKeys();
        }
        String[] all = KeyGrids.held(k.text, k.number);
        forms = all;
        formAt = 0;
        formsAt = PocketMotion.now();
        formW = Math.max(32 * d, Math.min(42 * d, k.r.width()));
        float pad = 4 * d;
        float w = all.length * formW + 2 * pad;
        float edge = 6 * d;
        // The first one straight over the key, the others where there is room for them
        float first = k.r.centerX() - formW / 2f - pad;
        float other = k.r.centerX() + formW / 2f + pad - w;
        formsWay = first + w <= panel.right - edge || other < panel.left + edge ? 1 : -1;
        float left = formsWay > 0 ? first : other;
        left = Math.max(panel.left + edge, Math.min(panel.right - edge - w, left));
        float h = 38 * d;
        float top = Math.max(2 * d, k.r.top - h - 5 * d);
        formsBox.set(left, top, left + w, top + h);
        haptic(true);
        invalidate();
        return true;
    }

    /** Held, it gives something else than itself again and again. */
    boolean hasForms(Key k) {
        return k.type == CHAR && !k.scrolls && KeyGrids.held(k.text, k.number).length > 0;
    }

    boolean formsOpen() {
        return forms != null;
    }

    private void moveForm(int dir) {
        chooseForm(formAt + dir * formsWay);
    }

    private void chooseForm(int which) {
        int to = Math.max(0, Math.min(forms.length - 1, which));
        if (to != formAt) {
            formAt = to;
            haptic(false);
            invalidate();
        }
    }

    /** The chosen form, and the bubble closes; null: none was open. */
    String takeForm() {
        String form = forms != null ? forms[formAt] : null;
        closeForms();
        return form;
    }

    void closeForms() {
        if (forms != null) {
            forms = null;
            invalidate();
        }
    }

    // ---- Size and layout ----------------------------------------------------------------

    private float fieldTop() {
        // Room above for the grip
        return 9 * d;
    }

    private float fieldH() {
        return 30 * d;
    }

    private float keysTop() {
        return fieldTop() + fieldH() + 6 * d;
    }

    private float gap() {
        return 5 * d;
    }

    /** Room under the panel: it floats, and a TV may cut off the picture's foot. */
    private float floatGap() {
        return place.under() * density;
    }

    private float sidePad() {
        return 10 * d;
    }

    private float screenWidth() {
        return getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int screenH = getResources().getDisplayMetrics().heightPixels;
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
        fit();
        place.move(0f, 0f, screenDpW(), screenDpH());
        offX = place.x() * density;
        offY = place.y() * density;
        if (page == PAGE_EMOJI || page == PAGE_CLIPS) {
            // As many across as there is room for now
            post(this::build);
        }
    }

    private void layoutPanel(float height) {
        float left = place.homeLeft(panelW / density, screenDpW()) * density;
        panel.set(left, 0, left + panelW, Math.max(0, height - floatGap()));
    }

    private static float weights(Line line) {
        float total = 0;
        for (Key k : line.keys) {
            total += k.weight;
        }
        return total;
    }

    private void layoutKeys() {
        if (getWidth() == 0) {
            // Not measured yet: laid out once it is
            return;
        }
        layoutPanel(contentH);
        layoutStrip();
        float g = gap();
        float left = panel.left + sidePad();
        float width = panel.width() - 2 * sidePad();
        float foot = keysTop() + (ROWS - 1) * (keyH + g);
        area.set(left, keysTop(), left + width, foot - g);
        fadeUp = new LinearGradient(0, area.top - 3 * d, 0, area.top + 11 * d, 0xFF000000, 0, Shader.TileMode.CLAMP);
        fadeDown = new LinearGradient(0, area.bottom + 2.5f * d, 0, area.bottom - 11 * d, 0xFF000000, 0, Shader.TileMode.CLAMP);
        // The letters' width: from the widest row that doesn't fill the panel
        float most = 10;
        for (Line line : lines) {
            if (line != strip && !line.wide && !line.scrolls) {
                most = Math.max(most, weights(line));
            }
        }
        float letter = (width - (most - 1) * g) / most;
        float y = area.top;
        float end = area.top;
        for (int i = 1; i < lines.size(); i++) {
            Line line = lines.get(i);
            int n = line.keys.size();
            line.top = i == lines.size() - 1 ? foot : y;
            line.height = line.scrolls && page == PAGE_CLIPS ? (area.height() - g) / 2f : keyH;
            float unit = line.wide ? (width - (n - 1) * g) / weights(line)
                    : line.scrolls ? (width - (across - 1) * g) / across : letter;
            float x = line.wide || line.scrolls ? left : left + (width - weights(line) * unit - (n - 1) * g) / 2f;
            for (Key k : line.keys) {
                float w = unit * k.weight;
                k.r.set(x, line.top, x + w, line.top + line.height);
                x += w + g;
                if (k.clip != null) {
                    // (room at its end for what X and Y do with it)
                    k.body = card(k.clip, w - 49 * d);
                }
            }
            if (line.scrolls) {
                end = line.top + line.height;
            }
            y += line.height + g;
        }
        scrollMost = Math.max(0f, end - area.bottom);
        scrollTo = Math.min(scrollMost, scrollTo);
        scroll = Math.min(scrollMost, scroll);
        laidOut = true;
        follow();
    }

    /** Everything in its place now (it is otherwise once it is drawn, or moved round in). */
    void layNow() {
        if (!laidOut) {
            layoutKeys();
        }
    }

    /** The text box, and beside it what the strip offers. */
    private void layoutStrip() {
        float left = panel.left + sidePad();
        float right = panel.right - sidePad();
        float width = right - left;
        float top = fieldTop();
        List<Key> keys = strip.keys;
        int n = keys.size();
        float g = (page == PAGE_EMOJI ? 2 : 5) * d;
        float beside;
        if (page == PAGE_EMOJI) {
            beside = Math.min(width * 0.68f, n * 38 * d);
        }
        else if (page == PAGE_CLIPS) {
            beside = 0;
            for (Key k : keys) {
                beside += chipWidth(k) + g;
            }
            beside = Math.min(width * 0.62f, beside);
        }
        else {
            // The suggestions' room stays while there are none, so the box keeps its size
            beside = width * (offers || n > 0 ? 0.62f : width > 420 * d ? 0.46f : 0f);
        }
        field.set(left, top, right - beside, top + fieldH());
        if (n == 0) {
            return;
        }
        float room = beside - n * g;
        float x = field.right + g;
        if (page == PAGE_EMOJI) {
            for (Key k : keys) {
                k.r.set(x, top, x + room / n, field.bottom);
                x += room / n + g;
            }
            return;
        }
        // An equal share each; a long one takes what the short ones leave
        int shares = page == PAGE_CLIPS ? n : Math.max(n, Suggester.MOST);
        float each = (beside - shares * g) / shares;
        float wanted = 0;
        float spare = page == PAGE_CLIPS ? 0 : (shares - n) * (each + g);
        for (Key k : keys) {
            float more = chipWidth(k) - each;
            wanted += Math.max(0f, more);
            spare += Math.max(0f, -more);
        }
        float given = Math.min(wanted, spare);
        // (the empty places are used up first)
        float empty = page == PAGE_CLIPS ? 0 : (shares - n) * (each + g);
        float taken = Math.max(0f, given - empty);
        for (Key k : keys) {
            float more = chipWidth(k) - each;
            float w = each;
            if (more > 0) {
                w += more * (wanted > 0 ? given / wanted : 0f);
            }
            else if (spare - empty > 0) {
                w += more * (taken / (spare - empty));
            }
            k.r.set(x, top, x + w, field.bottom);
            x += w + g;
        }
    }

    /** How wide it would like to be. */
    private float chipWidth(Key k) {
        chipText(k);
        float w = text.measureText(k.label) + 22 * d;
        Suggestion s = k.type == CHIP ? suggestion(k.index) : null;
        if (s != null && s.kind == Suggestion.CLIP) {
            w += 17 * d;
        }
        return k.type == CHIP && k.index == 0 ? w + badgeWidth("L3") + 5 * d : w;
    }

    private void chipText(Key k) {
        Suggestion s = k.type == CHIP ? suggestion(k.index) : null;
        text.setTypeface(k.type == EDIT ? PocketFonts.semibold() : PocketFonts.medium());
        text.setTextSize((k.type == GROUP ? 16f : k.type == EDIT ? 12.5f : s != null && s.kind == Suggestion.EMOJI ? 18f : 14.5f) * d);
    }

    /** A copied text's first two lines. */
    private Layout card(Clips.Clip clip, float width) {
        String words = clip.hidden ? "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022"
                : clip.text.substring(0, Math.min(300, clip.text.length())).trim().replaceAll("\\s+", " ");
        int w = Math.max(1, Math.round(width));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return StaticLayout.Builder.obtain(words, 0, words.length(), cardText, w)
                    .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setEllipsizedWidth(w).setIncludePad(false)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR).build();
        }
        return new StaticLayout(TextUtils.ellipsize(words, cardText, w * 1.8f, TextUtils.TruncateAt.END), cardText, w,
                Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
    }

    // ---- Drawing ------------------------------------------------------------------------

    private static final long PRESS_MS = 240;
    private static final long RING_MS = 320;
    private static final long FLY_MS = 230;
    private static final long PAGE_MS = 170;
    private static final long PAGE_SPREAD_MS = 90;
    private static final long GLIDE_MS = 95;
    private static final long CHIP_MS = 130;
    private static final long FORMS_MS = 130;
    private static final long BLINK_MS = 530;
    private static final int WHITE = 0xFFFFFFFF;

    /** The keys' faces, made once for a height: each key is drawn from its own corner. */
    private void makeFaces() {
        if (facesH != keyH) {
            facesH = keyH;
            float h = Math.max(1f, keyH);
            keyFace.setShader(new LinearGradient(0, 0, 0, h, skin.keyHi, skin.key, Shader.TileMode.CLAMP));
            specialFace.setShader(new LinearGradient(0, 0, 0, h, skin.specialHi, skin.special, Shader.TileMode.CLAMP));
            keyEdge.setShader(new LinearGradient(0, 0, 0, h * 0.7f, 0x42FFFFFF, 0x06FFFFFF, Shader.TileMode.CLAMP));
        }
        if (!poolsFor.equals(panel) && panel.width() > 0) {
            poolsFor.set(panel);
            float reach = panel.width() * 0.5f;
            poolA = new RadialGradient(panel.left + panel.width() * 0.12f, panel.bottom * 1.08f, reach,
                    Skin.withAlpha(skin.accent, 0x2A), Skin.withAlpha(skin.accent, 0), Shader.TileMode.CLAMP);
            poolB = new RadialGradient(panel.right - panel.width() * 0.12f, panel.bottom * 1.08f, reach,
                    Skin.withAlpha(skin.accent2, 0x26), Skin.withAlpha(skin.accent2, 0), Shader.TileMode.CLAMP);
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
        long now = PocketMotion.now();
        boolean busy = scrollOn(now);
        Key sel = selected();
        busy |= glideOn(sel, now);
        int placed = c.save();
        c.translate(offX, baseY() + offY);
        drawPanel(c);
        drawField(c, now);
        if (strip.keys.isEmpty()) {
            drawHints(c);
        }
        // The keys (a new page's come in as a wave, from the key that was pressed)
        for (Line line : lines) {
            if (!line.scrolls) {
                for (Key k : line.keys) {
                    busy |= drawKey(c, k, k == sel, now);
                }
            }
        }
        if (page == PAGE_EMOJI || page == PAGE_CLIPS) {
            busy |= drawScrolled(c, sel, now);
            if (page == PAGE_CLIPS && clips.isEmpty()) {
                drawNothing(c);
            }
        }
        // The light stands over the chosen key (gliding there), with what the key says on it
        if (sel != null && !sel.scrolls) {
            drawChosen(c, sel, now);
        }
        drawFlying(c, now);
        if (forms != null) {
            busy |= drawForms(c, now);
        }
        if (sizing) {
            drawCorners(c);
        }
        c.restoreToCount(placed);
        if (busy || flyText != null) {
            postInvalidateOnAnimation();
        }
        else if (hasText) {
            // The cursor blinks
            postInvalidateDelayed(BLINK_MS - Math.max(0, now - lastTyped) % BLINK_MS);
        }
    }

    /** What scrolls, fading where there is more of it, and the light over the chosen one. True while it moves. */
    private boolean drawScrolled(Canvas c, Key sel, long now) {
        boolean busy = false;
        float left = area.left - 5 * d;
        float top = area.top - 3 * d;
        float right = area.right + 5 * d;
        float bottom = area.bottom + 2.5f * d;
        boolean above = scroll > 0.5f;
        boolean below = scroll < scrollMost - 0.5f;
        tmp.set(left, top, right, bottom);
        int saved = above || below ? c.saveLayer(tmp, null) : c.save();
        c.clipRect(left, top, right, bottom);
        for (Line line : lines) {
            if (line.scrolls && line.top - scroll < bottom + 2 * d && line.top + line.height - scroll > top - 2 * d) {
                for (Key k : line.keys) {
                    busy |= drawKey(c, k, k == sel, now);
                }
            }
        }
        if (above) {
            fade.setShader(fadeUp);
            c.drawRect(left, top, right, area.top + 11 * d, fade);
        }
        if (below) {
            fade.setShader(fadeDown);
            c.drawRect(left, area.bottom - 11 * d, right, bottom, fade);
        }
        c.restoreToCount(saved);
        if (sel != null && sel.scrolls) {
            place(sel, at);
            saved = c.save();
            if (at.top < area.top - d || at.bottom > area.bottom + d) {
                // (on its way in or out; at rest all of its light shows)
                c.clipRect(left, top, right, bottom);
            }
            drawChosen(c, sel, now);
            c.restoreToCount(saved);
        }
        return busy;
    }

    /** One step of the scrolling; false when it is where it goes. */
    private boolean scrollOn(long now) {
        if (scroll == scrollTo) {
            scrolledAt = 0;
            return false;
        }
        float dt = scrolledAt == 0 ? 16 : Math.max(0, Math.min(50, now - scrolledAt));
        scrolledAt = now;
        scroll += (scrollTo - scroll) * (1f - (float) Math.exp(-dt / 55f));
        if (!animations || Math.abs(scrollTo - scroll) < 0.5f) {
            scroll = scrollTo;
        }
        return true;
    }

    /** Where the light is now, on its way to the chosen key; false when it is there. */
    private boolean glideOn(Key sel, long now) {
        if (sel == null) {
            return false;
        }
        place(sel, at);
        float t = Math.max(0f, (now - litAt) / (float) GLIDE_MS);
        if (!litSet || t >= 1f || !animations) {
            lit.set(at);
            litSet = true;
            return false;
        }
        float e = 1f - (1f - t) * (1f - t) * (1f - t);
        lit.set(litFrom.left + (at.left - litFrom.left) * e, litFrom.top + (at.top - litFrom.top) * e,
                litFrom.right + (at.right - litFrom.right) * e, litFrom.bottom + (at.bottom - litFrom.bottom) * e);
        return true;
    }

    private void fill(int color) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
    }

    private void outline(int color, float width) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, width * d));
        paint.setColor(color);
    }

    private static float middle(float cy, Paint p) {
        return cy - (p.descent() + p.ascent()) / 2f;
    }

    /**
     * The line a text stands on to be in the middle of cy. Arabic letters reach further down than
     * Latin ones, so its words stand a little higher; and a letter alone on its key goes half the
     * way to its own middle (or ya would touch the key's foot, and alef its head).
     */
    private float middle(float cy, Paint p, String s) {
        if (!arabic(s)) {
            return middle(cy, p);
        }
        float words = cy + 0.25f * p.getTextSize();
        if (s.length() > 1) {
            return words;
        }
        p.getTextBounds(s, 0, 1, inkBox);
        return inkBox.isEmpty() ? words : (words + cy + 0.02f * p.getTextSize() - inkBox.exactCenterY()) / 2f;
    }

    /** Arabic letters are as tall as the capitals, whatever font they come from. */
    private float arabicSize() {
        text.setTypeface(PocketFonts.medium());
        text.setTextSize(100f);
        text.getTextBounds("\u0627", 0, 1, inkBox);
        float alef = inkBox.height();
        text.getTextBounds("H", 0, 1, inkBox);
        return alef > 0 && inkBox.height() > 0 ? Math.max(0.9f, Math.min(1.2f, inkBox.height() / alef)) : 1f;
    }

    /** The size of a key's letter (or its emoji), on a key this tall. */
    private float letterSize(Key k, float h) {
        return Math.min((k.scrolls ? 21f : LETTER * (arabic(k.text) ? arabicSize : 1f)) * d, h * (k.scrolls ? 0.72f : 0.68f));
    }

    /** Where the ink of a letter is on its key, from the key's top (0) to its foot (1): for the tests. */
    float[] inkOf(Key k) {
        text.setTypeface(PocketFonts.medium());
        text.setTextSize(letterSize(k, k.r.height()));
        float base = middle(k.r.height() / 2f, text, k.label);
        text.getTextBounds(k.label, 0, k.label.length(), inkBox);
        return new float[]{(base + inkBox.top) / k.r.height(), (base + inkBox.bottom) / k.r.height()};
    }

    /** The keys of the strip along the top, for the tests. */
    List<Key> onStrip() {
        return strip.keys;
    }

    /** How wide a word stands on a key of the strip, for the tests. */
    float widthOn(Key k) {
        return text.measureText(shownOn(k, k.r.width(), 0f));
    }

    /** The letters there are now, for the tests. */
    List<Key> letters() {
        List<Key> all = new ArrayList<>();
        for (Line line : lines) {
            for (Key k : line.keys) {
                if (k.type == CHAR && !k.scrolls) {
                    all.add(k);
                }
            }
        }
        return all;
    }

    /** The panel: a deep shadow, solid glass, a breath of both colours from below, a grip on top. */
    private void drawPanel(Canvas c) {
        float r = skin.corner(20) * d;
        for (int i = 5; i >= 1; i--) {
            float spread = i * 2.8f * d;
            fill((0x0C + (5 - i) * 0x09) << 24);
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
        float gw = moving ? 48 * d : 30 * d;
        tmp.set(panel.centerX() - gw / 2f, panel.top + 3.4f * d, panel.centerX() + gw / 2f, panel.top + 6.2f * d);
        if (moving) {
            colourFace.setShader(over(bothColours, tmp));
            colourFace.setAlpha(255);
            c.drawRoundRect(tmp, 2 * d, 2 * d, colourFace);
        }
        else {
            fill(0x3DFFFFFF);
            c.drawRoundRect(tmp, 2 * d, 2 * d, paint);
        }
    }

    /** Its size is being changed: a bracket at each corner, a bar on each edge, and how large it is. */
    private void drawCorners(Canvas c) {
        float r = skin.corner(20) * d;
        float out = 3f * density;
        tmp.set(panel);
        tmp.inset(-out, -out);
        ring.setShader(over(bothColours, tmp));
        ring.setAlpha(255);
        ring.setStrokeWidth(3.2f * density);
        ring.setStrokeCap(Paint.Cap.ROUND);
        float arm = Math.min(30f * density, panel.height() * 0.2f);
        float bend = r + out;
        int saved = c.save();
        // The rim shows at the corners and in the middle of each edge
        corners.rewind();
        corners.addRect(tmp.left - out, tmp.top - out, tmp.left + arm, tmp.top + arm, Path.Direction.CW);
        corners.addRect(tmp.right - arm, tmp.top - out, tmp.right + out, tmp.top + arm, Path.Direction.CW);
        corners.addRect(tmp.left - out, tmp.bottom - arm, tmp.left + arm, tmp.bottom + out, Path.Direction.CW);
        corners.addRect(tmp.right - arm, tmp.bottom - arm, tmp.right + out, tmp.bottom + out, Path.Direction.CW);
        float half = arm * 0.55f;
        corners.addRect(tmp.centerX() - half, tmp.top - out, tmp.centerX() + half, tmp.top + out, Path.Direction.CW);
        corners.addRect(tmp.centerX() - half, tmp.bottom - out, tmp.centerX() + half, tmp.bottom + out, Path.Direction.CW);
        corners.addRect(tmp.left - out, tmp.centerY() - half, tmp.left + out, tmp.centerY() + half, Path.Direction.CW);
        corners.addRect(tmp.right - out, tmp.centerY() - half, tmp.right + out, tmp.centerY() + half, Path.Direction.CW);
        c.clipPath(corners);
        c.drawRoundRect(tmp, bend, bend, ring);
        c.restoreToCount(saved);
        ring.setStrokeCap(Paint.Cap.BUTT);

        String says = getContext().getString(R.string.pocket_kb_sizing,
                Math.round(100f * panelW / Math.max(1f, screenWidth())),
                Math.round(100f * panelH / (screenDpH() * density)));
        if (sizingHint != null) {
            says = says + "  \u00b7  " + sizingHint;
        }
        text.setTypeface(PocketFonts.semibold());
        text.setTextSize(13f * density);
        float w = text.measureText(says) + 28f * density;
        float h = 30f * density;
        tmp.set(panel.centerX() - w / 2f, panel.centerY() - h / 2f, panel.centerX() + w / 2f, panel.centerY() + h / 2f);
        fill(0xF0101014);
        c.drawRoundRect(tmp, h / 2f, h / 2f, paint);
        outline(0x4DFFFFFF, 1f);
        c.drawRoundRect(tmp, h / 2f, h / 2f, paint);
        text.setColor(WHITE);
        c.drawText(says, tmp.centerX(), middle(tmp.centerY(), text), text);
    }

    /** How far a key of a new page has come in (0..1): nearest to where it began, first. */
    private float comeIn(Key k, long now) {
        if (!animations) {
            return 1f;
        }
        float f = 1f;
        if (pageChangedAt != 0 && now - pageChangedAt < PAGE_MS + PAGE_SPREAD_MS) {
            float away = Math.min(1f, Math.abs(k.r.centerX() - pageFromX) / Math.max(1f, panel.width() * 0.7f));
            f = (now - pageChangedAt - away * PAGE_SPREAD_MS) / PAGE_MS;
        }
        if (k.type == CHIP) {
            f = Math.min(f, (now - k.cameAt) / (float) CHIP_MS);
        }
        return f <= 0f ? 0f : f >= 1f ? 1f : 1f - (1f - f) * (1f - f);
    }

    /** A key pressed shrinks to 0.9 and springs back in a quarter of a second. */
    private float pressScale(Key k, long now) {
        long t = now - k.pressedAt;
        if (t >= PRESS_MS || t < 0 || !animations) {
            return 1f;
        }
        return 0.9f + 0.1f * Spring.POP.getInterpolation(t / (float) PRESS_MS);
    }

    /** A key where it is seen; the chosen one gets its light and its words later. True while it moves. */
    private boolean drawKey(Canvas c, Key k, boolean chosen, long now) {
        float in = comeIn(k, now);
        if (in > 0f) {
            place(k, at);
            drawFace(c, k, in, now);
            if (!chosen) {
                drawGlyph(c, k, in, false, now);
            }
        }
        return in < 1f || now - k.pressedAt < RING_MS;
    }

    private void drawChosen(Canvas c, Key sel, long now) {
        float in = comeIn(sel, now);
        place(sel, at);
        drawRing(c, sel, now);
        drawLight(c, pressScale(sel, now), in);
        boolean there = Math.abs(lit.centerX() - at.centerX()) < at.width() * 0.45f
                && Math.abs(lit.centerY() - at.centerY()) < at.height() * 0.45f;
        drawGlyph(c, sel, in, there, now);
    }

    private float radius(Key k) {
        return skin.corner(k.type == CLIP ? 11 : k.type == CHIP || k.type == EDIT || k.type == GROUP ? 10 : 9) * d;
    }

    /** A key's own face, with a little depth, like a real one (at: where it is). */
    private void drawFace(Canvas c, Key k, float in, long now) {
        float w = at.width();
        float h = at.height();
        float rad = Math.min(radius(k), h / 2f);
        int alpha = Math.round(255 * in);
        int saved = c.save();
        c.translate(at.left, at.top + (1f - in) * (k.type == CHIP ? 4 : 9) * d);
        float pressed = pressScale(k, now);
        if (pressed != 1f) {
            c.scale(pressed, pressed, w / 2f, h / 2f);
        }
        tmp.set(0, 0, w, h);
        boolean flat = k.type == CHIP || k.type == GROUP || (k.type == CHAR && k.scrolls);
        if (flat) {
            boolean best = k.type == CHIP && k.index == 0;
            if (best) {
                // The likeliest: L3 takes it
                fill(withAlpha(Skin.withAlpha(skin.accent, 0x38), alpha));
                c.drawRoundRect(tmp, rad, rad, paint);
                outline(withAlpha(Skin.withAlpha(skin.accent, 0x8C), alpha), 1f);
                tmp.inset(d / 2f, d / 2f);
                c.drawRoundRect(tmp, rad, rad, paint);
                tmp.inset(-d / 2f, -d / 2f);
            }
            else if (k.type == CHIP || (k.type == GROUP && k.index == groupNow())) {
                fill(withAlpha(k.type == CHIP ? 0x17FFFFFF : 0x2EFFFFFF, alpha));
                c.drawRoundRect(tmp, rad, rad, paint);
            }
        }
        else {
            // The lip under it
            fill(withAlpha(0x8C000000, alpha));
            tmp.offset(0, 1.6f * d);
            c.drawRoundRect(tmp, rad, rad, paint);
            tmp.offset(0, -1.6f * d);
            Paint face = k.type == CHAR || k.type == SPACE ? keyFace : specialFace;
            if (isOn(k)) {
                colourFace.setShader(over(bothColours, tmp));
                face = colourFace;
            }
            else if (k.type == ENTER) {
                colourFace.setShader(over(enterColours, tmp));
                face = colourFace;
            }
            face.setAlpha(alpha);
            c.drawRoundRect(tmp, rad, rad, face);
        }
        // Its button was pressed: it lights up, and the light goes
        float since = (now - k.pressedAt) / (float) RING_MS;
        if (since < 1f && since >= 0f && animations) {
            colourFace.setShader(over(bothColours, tmp));
            colourFace.setAlpha(Math.round(0xB3 * (1f - since) * in));
            c.drawRoundRect(tmp, rad, rad, colourFace);
        }
        if (!flat) {
            // A fine light along its top edge
            keyEdge.setAlpha(alpha);
            float edge = keyEdge.getStrokeWidth() / 2f;
            tmp.inset(edge, edge);
            c.drawRoundRect(tmp, rad, rad, keyEdge);
        }
        c.restoreToCount(saved);
    }

    /** Shift while it's on, the emoji and clipboard keys on their own pages. */
    private boolean isOn(Key k) {
        return (k.type == SHIFT && shifted()) || (k.type == EMOJI && page == PAGE_EMOJI)
                || (k.type == CLIPBOARD && page == PAGE_CLIPS);
    }

    /** A key pressed sends a ring of light out. */
    private void drawRing(Canvas c, Key k, long now) {
        float f = (now - k.pressedAt) / (float) RING_MS;
        if (f >= 1f || f < 0f || !animations) {
            return;
        }
        float out = (3f + 11f * (1f - (1f - f) * (1f - f))) * d;
        tmp.set(at);
        tmp.inset(-out, -out);
        float rad = radius(k) + out;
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
        float rad = skin.corner(11) * d;
        fill(0x66000000);
        tmp.offset(0, 3 * d);
        c.drawRoundRect(tmp, rad, rad, paint);
        tmp.offset(0, -3 * d);
        glow.setShader(over(bothColours, tmp));
        for (int i = 4; i >= 1; i--) {
            float spread = i * 2.3f * d;
            glow.setAlpha(Math.round((0x34 - i * 9) * in));
            tmp.inset(-spread, -spread);
            c.drawRoundRect(tmp, rad + spread, rad + spread, glow);
            tmp.inset(spread, spread);
        }
        fill(WHITE);
        paint.setShader(over(litColours, tmp));
        c.drawRoundRect(tmp, rad, rad, paint);
        paint.setShader(null);
    }

    /** The letter that was just typed goes up to the text. */
    private void drawFlying(Canvas c, long now) {
        if (flyText == null) {
            return;
        }
        float f = Math.max(0f, (now - flyAt) / (float) FLY_MS);
        if (f >= 1f) {
            flyText = null;
            return;
        }
        float e = 1f - (1f - f) * (1f - f);
        text.setTypeface(PocketFonts.medium());
        text.setTextSize((19f - 5f * e) * d);
        text.setColor(withAlpha(WHITE, Math.round(230 * (1f - f * f))));
        float y = flyY + (field.centerY() - flyY) * e;
        c.drawText(flyText, flyX + (cursorX - flyX) * e, middle(y, text, flyText), text);
    }

    /** The box with what's typed: the language, the text, the cursor. */
    private void drawField(Canvas c, long now) {
        float rad = Math.min(skin.corner(11) * d, field.height() / 2f);
        fill(skin.well);
        c.drawRoundRect(field, rad, rad, paint);
        outline(hasText ? Skin.withAlpha(skin.accent, 0x66) : skin.lineHi, 1f);
        c.drawRoundRect(field, rad, rad, paint);
        float cy = field.centerY();

        // The language (and shift), as small badges inside the box
        float half = field.height() / 2f - 4.5f * d;
        float in = Math.max(3 * d, rad - 4.5f * d);
        String badge = "ar".equals(lang) ? "\u0639" : "EN";
        text.setTextSize(10.5f * d);
        text.setTypeface(PocketFonts.bold());
        float bw = Math.max(26 * d, text.measureText(badge) + 13 * d);
        pill.set(field.left + 4.5f * d, cy - half, field.left + 4.5f * d + bw, cy + half);
        fill(skin.tile);
        c.drawRoundRect(pill, in, in, paint);
        text.setColor(skin.text);
        c.drawText(badge, pill.centerX(), middle(cy, text, badge), text);
        if (shifted() && page == PAGE_LETTERS) {
            pill.set(pill.right + 4 * d, cy - half, pill.right + 28 * d, cy + half);
            fill(caps ? WHITE : skin.tile);
            c.drawRoundRect(pill, in, in, paint);
            icons.shift(c, pill.centerX(), cy, 11 * d, caps ? 0xFF111114 : WHITE, true, false);
        }
        float tx = pill.right + 9 * d;
        float room = Math.max(0f, field.right - 9 * d - tx);
        small.setTextSize(14.5f * d);
        small.setTextAlign(Paint.Align.LEFT);
        float base = middle(cy, small);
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
        boolean rtl = all.trim().isEmpty() ? "ar".equals(lang) : TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(all, 0, all.length());
        float from = rtl ? tx + room : tx;
        float way = rtl ? -1f : 1f;
        small.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
        if (all.isEmpty() && placeholder.length() > 0) {
            small.setColor(skin.faint);
            String ph = TextUtils.ellipsize(placeholder, small, Math.max(0f, room - 6 * d), TextUtils.TruncateAt.END).toString();
            c.drawText(ph, from + way * 6 * d, base, small);
        }
        // Keep the cursor in view: as much of what's before it as fits
        small.setColor(WHITE);
        String shownB = TextUtils.ellipsize(bs, small, room * (as.isEmpty() ? 0.86f : 0.7f), TextUtils.TruncateAt.START).toString();
        float bW = small.measureText(shownB);
        c.drawText(shownB, from, base, small);
        float cx = from + way * (bW + 1.5f * d);
        cursorX = cx;
        // The cursor: solid while typing, blinking after
        if ((Math.max(0, now - lastTyped) / BLINK_MS) % 2 == 0) {
            float far = cx + way * 2f * d;
            fill(skin.accent);
            tmp.set(Math.min(cx, far), cy - 9 * d, Math.max(cx, far), cy + 9 * d);
            c.drawRoundRect(tmp, d, d, paint);
        }
        float left = Math.max(0, room - bW - 6 * d);
        String rest = as.isEmpty() && !rtl ? ghost(bs) : "";
        if (!rest.isEmpty() && small.measureText(rest) <= left) {
            // The rest of the likeliest word, faint: what L3 would type
            small.setColor(0x59FFFFFF);
            c.drawText(rest, cx + 2.5f * d, base, small);
        }
        else if (!as.isEmpty()) {
            small.setColor(0x99FFFFFF);
            String shownA = TextUtils.ellipsize(as, small, left, TextUtils.TruncateAt.END).toString();
            c.drawText(shownA, cx + way * 4 * d, base, small);
        }
        small.setTextAlign(Paint.Align.LEFT);
    }

    /** What the likeliest word adds to what is typed ("" when it is not simply more letters). */
    private String ghost(String typedSoFar) {
        Suggestion best = best();
        if (best == null || best.kind != Suggestion.WORD || best.over == 0 || best.over >= best.text.length()
                || best.over > typedSoFar.length()
                || !best.text.startsWith(typedSoFar.substring(typedSoFar.length() - best.over))) {
            return "";
        }
        return best.text.substring(best.over);
    }

    private static int withAlpha(int color, int alpha) {
        int a = ((color >>> 24) * alpha) / 255;
        return (a << 24) | (color & 0x00FFFFFF);
    }

    /** The button that does what a key does, or null. */
    private String buttonOf(Key k) {
        switch (k.type) {
            case SHIFT:
                return "L2";
            case DELETE:
                return page == PAGE_CLIPS && selected() != null && selected().type == CLIP ? null : "X";
            case SYMBOLS:
                return "R2";
            case LANGUAGE:
                return "SEL";
            case SPACE:
                return page == PAGE_CLIPS && selected() != null && selected().type == CLIP ? null : "Y";
            case ENTER:
                return "START";
            case CHIP:
                return k.index == 0 ? "L3" : null;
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
        pill.set(x, cy - half, x + w, cy + half);
        outline(withAlpha(ink, 0x80), 0.8f);
        c.drawRoundRect(pill, half, half, paint);
        text.setTypeface(PocketFonts.bold());
        text.setTextSize(7f * d);
        text.setColor(ink);
        c.drawText(name, pill.centerX(), middle(cy, text), text);
    }

    private static boolean arabic(String s) {
        return !s.isEmpty() && s.charAt(0) >= 0x0600 && s.charAt(0) <= 0x06FF;
    }

    /** What a key says, and beside it the button that does the same. raised: it stands in the light. */
    private void drawGlyph(Canvas c, Key k, float in, boolean raised, long now) {
        if (in <= 0f) {
            return;
        }
        int alpha = Math.round(255 * in);
        float w = at.width();
        float h = at.height();
        int saved = c.save();
        c.translate(at.left, at.top + (1f - in) * (k.type == CHIP ? 4 : 9) * d - (raised ? 1.5f * d : 0f));
        boolean large = raised && k.type != CLIP && k.type != CHIP && k.type != EDIT;
        float scale = pressScale(k, now) * (large ? 1.1f : 1f);
        if (scale != 1f) {
            c.scale(scale, scale, w / 2f, h / 2f);
        }
        int full = raised ? skin.onPrimary : isOn(k) ? skin.onAccent : k.type == ENTER ? enterInk : 0xF7FFFFFF;
        int ink = withAlpha(full, alpha);
        int faded = withAlpha(full, Math.round(alpha * (raised ? 0.8f : 0.62f)));
        float cy = h / 2f;
        float cx = w / 2f;
        switch (k.type) {
            case CLIP:
                drawCard(c, k, w, h, ink, faded, raised);
                break;
            case CHIP:
            case EDIT:
            case GROUP:
                drawChip(c, k, w, cy, ink, faded);
                break;
            case CHAR: {
                text.setTypeface(PocketFonts.medium());
                text.setTextSize(letterSize(k, h));
                text.setColor(ink);
                c.drawText(k.label, cx, middle(cy, text, k.label), text);
                if (k.number != null) {
                    // Held, it types its number
                    text.setTypeface(PocketFonts.semibold());
                    text.setTextSize(7.5f * d);
                    text.setColor(withAlpha(full, Math.round(alpha * 0.55f)));
                    c.drawText(k.number, w - 6.5f * d, 9.2f * d, text);
                }
                break;
            }
            default:
                drawSpecial(c, k, w, h, ink, faded, alpha, full);
                break;
        }
        c.restoreToCount(saved);
    }

    /** The keys that do something: their word or sign, and their button's name. */
    private void drawSpecial(Canvas c, Key k, float w, float h, int ink, int faded, int alpha, int full) {
        float cy = h / 2f;
        float cx = w / 2f;
        float glyph = Math.min(h * 0.5f, 16 * d);
        boolean words = k.type == SPACE || k.type == SYMBOLS || k.type == MORE || (k.type == ENTER && !k.text.isEmpty());
        float size = Math.min(13f * d, h * 0.5f);
        text.setTypeface(PocketFonts.semibold());
        text.setTextSize(size);
        float own = words ? text.measureText(k.label) : glyph * 1.2f;
        float letters = 0f;
        if (k.type == LANGUAGE) {
            text.setTextSize(11f * d);
            letters = text.measureText(k.label);
            own = glyph * 0.9f + 4.5f * d + letters;
        }

        // The button beside it, when there's room for both
        String button = buttonOf(k);
        boolean globe = true;
        if (button != null) {
            float bw = badgeWidth(button);
            float gap = 5 * d;
            if (k.type == LANGUAGE && own + gap + bw > w - 9 * d) {
                // (the globe makes room: the letters say it too)
                globe = false;
                own = letters;
            }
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
            text.setTypeface(PocketFonts.semibold());
            text.setTextSize(size);
            // The space bar only says its language, quietly
            text.setColor(k.type == SPACE ? withAlpha(full, Math.round(alpha * 0.6f)) : ink);
            c.drawText(k.label, cx, middle(cy, text, k.label), text);
            return;
        }
        switch (k.type) {
            case SHIFT:
                icons.shift(c, cx, caps ? cy - 1.5f * d : cy, glyph, ink, shifted(), caps);
                break;
            case DELETE:
                icons.delete(c, cx, cy, glyph, ink);
                break;
            case LEFT:
                icons.chevron(c, cx, cy, glyph * 0.8f, ink, -1);
                break;
            case RIGHT:
                icons.chevron(c, cx, cy, glyph * 0.8f, ink, 1);
                break;
            case EMOJI:
                icons.smiley(c, cx, cy, glyph, ink);
                break;
            case CLIPBOARD:
                icons.clipboard(c, cx, cy, glyph, ink);
                break;
            case LANGUAGE:
                if (globe) {
                    icons.globe(c, cx - own / 2f + glyph * 0.45f, cy, glyph * 0.9f, ink);
                }
                text.setTypeface(PocketFonts.semibold());
                text.setTextSize(11f * d);
                text.setColor(ink);
                c.drawText(k.label, cx + own / 2f - letters / 2f, middle(cy, text, k.label), text);
                break;
            default:
                icons.enter(c, cx, cy, glyph, ink);
                break;
        }
    }

    /** What a key of the strip says in the room it has (beside: what else is on it); the text is set for it. */
    String shownOn(Key k, float w, float beside) {
        chipText(k);
        if (k.type == GROUP) {
            // A sign can't be cut short: with little room it is drawn smaller
            float own = text.measureText(k.label);
            float room = w - 4 * d;
            if (own > room && room > 0f) {
                text.setTextSize(text.getTextSize() * room / own);
            }
            return k.label;
        }
        float room = w - 10 * d - beside;
        if (text.measureText(k.label) <= room) {
            return k.label;
        }
        small.setTypeface(text.getTypeface());
        small.setTextSize(text.getTextSize());
        String cut = TextUtils.ellipsize(k.label, small, Math.max(0f, room), TextUtils.TruncateAt.END).toString();
        small.setTypeface(plain(PocketFonts.medium()));
        return cut;
    }

    /** A suggestion, a group of emoji, or one of copy and paste. */
    private void drawChip(Canvas c, Key k, float w, float cy, int ink, int faded) {
        String button = buttonOf(k);
        float bw = button != null ? badgeWidth(button) : 0f;
        Suggestion s = k.type == CHIP ? suggestion(k.index) : null;
        boolean clip = s != null && s.kind == Suggestion.CLIP;
        float before = clip ? 17 * d : 0f;
        float after = button != null ? bw + 5 * d : 0f;
        String shown = shownOn(k, w, before + after);
        float own = text.measureText(shown);
        text.setColor(ink);
        float cx = (w - after + before) / 2f;
        c.drawText(shown, cx, middle(cy, text, shown), text);
        if (clip) {
            icons.clipboard(c, cx - own / 2f - 10 * d, cy, 12 * d, ink);
        }
        if (button != null) {
            drawBadge(c, button, w - bw - 7 * d, cy, bw, faded);
        }
    }

    /** Something that was copied: its first lines, and what X and Y do with it when it is chosen. */
    private void drawCard(Canvas c, Key k, float w, float h, int ink, int faded, boolean raised) {
        if (k.body != null) {
            cardText.setColor(ink);
            int saved = c.save();
            c.translate(10 * d, (h - k.body.getHeight()) / 2f);
            k.body.draw(c);
            c.restoreToCount(saved);
        }
        float x = w - 13 * d;
        if (raised) {
            if (!k.clip.hidden) {
                // (a private one can't be kept)
                float by = badgeWidth("Y");
                drawBadge(c, "Y", x - by / 2f - 0.5f * d, h * 0.29f, by, faded);
                icons.pin(c, x - by - 5.5f * d, h * 0.29f, 9 * d, k.clip.pinned ? ink : faded);
            }
            float bx = badgeWidth("X");
            drawBadge(c, "X", x - bx / 2f - 0.5f * d, h * 0.71f, bx, faded);
            icons.cross(c, x - bx - 5.5f * d, h * 0.71f, 7.5f * d, faded);
        }
        else if (k.clip.pinned) {
            icons.pin(c, x, h * 0.3f, 10 * d, skin.accent);
        }
        else if (k.clip.pc) {
            text.setTypeface(PocketFonts.bold());
            text.setTextSize(8f * d);
            text.setColor(faded);
            c.drawText("PC", x - d, middle(h * 0.3f, text), text);
        }
    }

    /** Nothing was copied yet: what this page is for. */
    private void drawNothing(Canvas c) {
        float cx = area.centerX();
        icons.clipboard(c, cx, area.top + area.height() * 0.27f, 26 * d, 0x73FFFFFF);
        small.setTextAlign(Paint.Align.CENTER);
        small.setTextSize(14.5f * d);
        small.setColor(skin.text);
        c.drawText(getContext().getString(R.string.pocket_kb_clips_none), cx, area.top + area.height() * 0.65f, small);
        small.setTextSize(12f * d);
        small.setColor(skin.soft);
        c.drawText(TextUtils.ellipsize(getContext().getString(R.string.pocket_kb_clips_none_sub), small, area.width() - 20 * d,
                TextUtils.TruncateAt.END).toString(), cx, area.top + area.height() * 0.87f, small);
        small.setTextAlign(Paint.Align.LEFT);
    }

    /** The other forms of a held key, in a bubble over it: the chosen one in the light. */
    private boolean drawForms(Canvas c, long now) {
        float in = animations ? Math.max(0f, Math.min(1f, (now - formsAt) / (float) FORMS_MS)) : 1f;
        float e = 1f - (1f - in) * (1f - in);
        int saved = c.save();
        c.scale(0.86f + 0.14f * e, 0.86f + 0.14f * e, formsWay > 0 ? formsBox.left + formW / 2f : formsBox.right - formW / 2f,
                formsBox.bottom);
        int alpha = Math.round(255 * e);
        float rad = skin.corner(12) * d;
        for (int i = 3; i >= 1; i--) {
            float spread = i * 2.5f * d;
            fill(withAlpha(0x2B000000, alpha));
            tmp.set(formsBox.left - spread, formsBox.top - spread * 0.3f, formsBox.right + spread, formsBox.bottom + spread * 1.3f);
            c.drawRoundRect(tmp, rad + spread, rad + spread, paint);
        }
        fill(withAlpha(Skin.mix(skin.keyHi, WHITE, 0.06f), alpha));
        c.drawRoundRect(formsBox, rad, rad, paint);
        outline(withAlpha(0x40FFFFFF, alpha), 1f);
        c.drawRoundRect(formsBox, rad, rad, paint);
        float pad = 4 * d;
        for (int i = 0; i < forms.length; i++) {
            float x = formsWay > 0 ? formsBox.left + pad + i * formW : formsBox.right - pad - (i + 1) * formW;
            tmp.set(x + d, formsBox.top + pad, x + formW - d, formsBox.bottom - pad);
            boolean on = i == formAt;
            if (on) {
                fill(withAlpha(WHITE, alpha));
                paint.setShader(over(litColours, tmp));
                c.drawRoundRect(tmp, rad - 3 * d, rad - 3 * d, paint);
                paint.setShader(null);
            }
            text.setTypeface(PocketFonts.medium());
            text.setTextSize((forms[i].length() > 1 ? 17f : 19f) * d);
            text.setColor(withAlpha(on ? skin.onPrimary : 0xF2FFFFFF, alpha));
            c.drawText(forms[i], tmp.centerX(), middle(tmp.centerY(), text, forms[i]), text);
        }
        c.restoreToCount(saved);
        return in < 1f;
    }

    /** What the buttons do that no key wears, beside the text box: as many as fit. */
    private void drawHints(Canvas c) {
        float from = field.right + 12 * d;
        float room = panel.right - sidePad() - from;
        if (room < 60 * d || (offers && !greeting && before.length() + after.length() > 0)) {
            // (not coming and going while words are typed)
            return;
        }
        Context ctx = getContext();
        String[][] hints = {
                {"RS", ctx.getString(R.string.pocket_kb_h_move)},
                {"L1 R1", ctx.getString(R.string.pocket_kb_h_cursor)},
                {"B", ctx.getString(R.string.pocket_kb_h_close)},
                {"A", ctx.getString(R.string.pocket_kb_h_hold)},
                {"R3", ctx.getString(R.string.pocket_kb_h_size)},
        };
        small.setTextSize(11f * d);
        small.setTextAlign(Paint.Align.LEFT);
        float space = 12 * d;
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
        float x = from + (room - total) / 2f;
        float cy = field.centerY();
        for (int i = 0; i < shown; i++) {
            drawBadge(c, hints[i][0], x, cy, pills[i], 0xD9FFFFFF);
            small.setColor(moving && i == 0 ? WHITE : skin.soft);
            c.drawText(hints[i][1], x + pills[i] + 4 * d, middle(cy, small), small);
            x += pills[i] + 4 * d + small.measureText(hints[i][1]) + space;
        }
    }

    // ---- Touch --------------------------------------------------------------------------

    /** A finger stays this long on a key for its other forms. */
    private static final long HOLD_MS = 380;

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX() - offX;
        float y = e.getY() - baseY() - offY;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            heldDone = false;
            flicking = false;
            downY = y;
            lastY = y;
            if (x >= panel.left && x <= panel.right && y >= panel.top && y < keysTop() - 2 * d && !onKey(x, y)) {
                // The grip and the text box at the top: the panel follows the finger
                dragging = true;
                dragX = e.getX();
                dragY = e.getY();
                setMoving(true);
                return true;
            }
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
                // Android asks again where the panel takes touches
                requestLayout();
                if (getRootView() != null) {
                    getRootView().requestLayout();
                }
            }
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            if (forms != null) {
                chooseForm((int) Math.floor((formsWay > 0 ? x - formsBox.left : formsBox.right - x) / formW));
                return true;
            }
            if (!flicking && scrollMost > 0 && action == MotionEvent.ACTION_MOVE && area.contains(area.centerX(), downY)
                    && Math.abs(y - downY) > 8 * d) {
                flicking = true;
                lastY = y;
                lastMove = e.getEventTime();
                flick = 0f;
                removeCallbacks(fingerHeld);
            }
            if (flicking) {
                long dt = Math.max(1, e.getEventTime() - lastMove);
                flick = 0.6f * flick + 0.4f * (lastY - y) / dt;
                lastMove = e.getEventTime();
                scrollTo = Math.max(0f, Math.min(scrollMost, scrollTo + lastY - y));
                scroll = scrollTo;
                lastY = y;
                invalidate();
                return true;
            }
            Key was = selected();
            if (pick(x, y) && (action == MotionEvent.ACTION_DOWN || selected() != was)) {
                removeCallbacks(fingerHeld);
                postDelayed(fingerHeld, HOLD_MS);
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(fingerHeld);
            if (flicking) {
                // It runs on a little
                flicking = false;
                scrollTo = Math.max(0f, Math.min(scrollMost, scrollTo + flick * 180f));
                invalidate();
                return true;
            }
            if (forms != null) {
                String form = takeForm();
                if (action == MotionEvent.ACTION_UP && listener != null) {
                    listener.onForm(form);
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP && !heldDone && pick(x, y)) {
                Key k = selected();
                if (k != null && listener != null) {
                    listener.onKey(k);
                }
            }
            return true;
        }
        return true;
    }

    /** A finger stayed on the chosen key: a letter's other forms open; what was copied is pinned. */
    private void held() {
        Key k = selected();
        if (k == null || openForms(k)) {
            return;
        }
        if (k.type == CLIP && listener != null) {
            heldDone = true;
            listener.onHeld(k);
        }
    }

    private boolean under(Line line, Key k, float x, float y) {
        if (!line.scrolls) {
            return k.r.contains(x, y);
        }
        return area.contains(x, y) && k.r.contains(x, y + scroll);
    }

    private boolean onKey(float x, float y) {
        for (Line line : lines) {
            for (Key k : line.keys) {
                if (under(line, k, x, y)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean pick(float x, float y) {
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            for (int j = 0; j < line.keys.size(); j++) {
                if (under(line, line.keys.get(j), x, y)) {
                    if (row != i || col != j) {
                        row = i;
                        col = j;
                        fromX = -1f;
                        glide();
                    }
                    return true;
                }
            }
        }
        return false;
    }
}
