package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.CornerPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.limelight.R;
import com.limelight.pocket.PocketAction;
import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.PocketSounds;

/**
 * The in-stream radial menu: frosted glass over the game itself, a ring of glass slices with
 * line icons, and spring physics on everything (the ring blooms open slice by slice, the chosen
 * slice pops out, a pointer glides after the stick, the centre cross-fades to the choice).
 * Pick with either stick or the D-pad; the host decides what confirms (releasing the held
 * button, or A).
 */
public class RadialMenuView extends FrameLayout {
    private static final float STICK_DEADZONE = 0.45f;
    /** How long the stick rests on a slice that ends the game before letting go does it. */
    private static final long ARM_MS = 600;
    /** A page turn spins the wheel round three chambers, like a cylinder, then it locks. */
    private static final float SPIN_DEGREES = 135f;
    /** The trail behind each icon while the wheel spins: three fainter copies. */
    private static final float[] GHOST = {0.42f, 0.22f, 0.1f};

    /** The look the menus share: the slices are its glass, the chosen one wears its colours. */
    private final Skin skin;
    private final ImageView backdrop;
    private final Ring ring;
    private PocketAction[] slots = new PocketAction[0];
    /** Each slice's icon (PocketIcons' name) and whether it's empty. */
    private String[] icons = new String[0];
    private boolean[] empty = new boolean[0];
    private String[] labels = new String[0];
    private String centerTop = "";
    private String centerBottom = "";
    private int selected = -1;
    private boolean showing;
    /** The ring's pages (L1 / R1 turn them): their names, null for one with nothing on it. */
    private String[] pageNames = new String[0];
    private int page;
    /**
     * The chosen slice ends the game: the stick has to rest on it for ARM_MS (it fills red)
     * before letting go does it; let go sooner and the menu just closes.
     */
    private boolean armed;
    /** When the stick came to rest on such a slice (uptime), or 0. */
    private long armStart;
    /** The light ticks felt while it fills: one at a third, one at two thirds. */
    private int armTicks;
    private float ringScale = 1f;
    /** How far a page turn spins: three chambers (wheel) or one (quick). */
    private float spinDegrees = SPIN_DEGREES;
    /** Slices that are switched on now (the stats, the stick as a mouse): a dot shows it. */
    private boolean[] lit = new boolean[0];
    /** The page before a turn, spinning out as the new one spins in. */
    private String[] oldIcons = new String[0];
    private String[] oldLabels = new String[0];
    private boolean[] oldEmpty = new boolean[0];

    /** What a finger on the ring does: lifted on a slice, on a page chip, or off the ring. */
    public interface TouchActions {
        void choose();

        void turn(int direction);

        void close();
    }

    private TouchActions touchActions;
    /** The page chip the finger went down on (-1 / +1), or 0. */
    private int touchSide;
    private boolean touchOnSlice;

    public RadialMenuView(Context context) {
        super(context);
        setVisibility(GONE);
        setFocusable(false);
        setClickable(true);
        setBackgroundColor(0x00000000);
        skin = Skin.of(context);

        backdrop = new ImageView(context);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        backdrop.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(backdrop, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ring = new Ring(context);
        addView(ring, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public boolean isShowing() {
        return showing;
    }

    /** The frosted game picture behind the ring (from FrostedGlass.snapshot). */
    public void setBackdrop(Bitmap bitmap) {
        if (showing && skin.glass != Skin.GLASS_SOLID) {
            FrostedGlass.update(backdrop, bitmap, skin);
        }
    }

    public void show(PocketAction[] slots, String centerTop, String centerBottom) {
        String[] names = new String[slots.length];
        String[] texts = new String[slots.length];
        boolean[] none = new boolean[slots.length];
        for (int i = 0; i < slots.length; i++) {
            none[i] = slots[i] == PocketAction.NONE;
            names[i] = slots[i].name();
            texts[i] = none[i] ? "" : slots[i].shortLabel(getContext());
        }
        open(slots, names, texts, none, centerTop, centerBottom);
    }

    /**
     * The same ring with slices of anyone's (the menu over every game): each an icon's name and
     * a label; an empty label leaves the slice empty. getSelected() says which was chosen.
     */
    public void showItems(String[] iconNames, String[] texts, String centerTop, String centerBottom) {
        boolean[] none = new boolean[texts.length];
        for (int i = 0; i < texts.length; i++) {
            none[i] = texts[i] == null || texts[i].isEmpty();
        }
        open(null, iconNames, texts, none, centerTop, centerBottom);
    }

    /** How far the open ring reaches from the middle of this view, its outer line included (px). */
    public float ringRadius() {
        return ring.outerRadius() + 12 * getResources().getDisplayMetrics().density;
    }

    private void open(PocketAction[] slots, String[] iconNames, String[] texts, boolean[] none,
                      String centerTop, String centerBottom) {
        this.slots = slots;
        this.icons = iconNames;
        this.labels = texts;
        this.empty = none;
        this.centerTop = centerTop;
        this.centerBottom = centerBottom;
        this.selected = -1;
        this.showing = true;
        this.armed = false;
        this.armStart = 0;
        this.armTicks = 0;
        this.lit = new boolean[0];
        this.oldIcons = new String[0];
        this.oldLabels = new String[0];
        this.oldEmpty = new boolean[0];
        this.pageNames = new String[0];
        this.page = 0;
        backdrop.setImageDrawable(null);
        animate().cancel();
        setAlpha(1f);
        setScaleX(1f);
        setScaleY(1f);
        setVisibility(VISIBLE);
        ring.start(icons.length);
        PocketSounds.play(getContext(), PocketSounds.RADIAL_OPEN);
    }

    /** Closes without choosing. */
    public void hide() {
        if (!showing) {
            return;
        }
        showing = false;
        PocketSounds.play(getContext(), PocketSounds.CLOSE);
        ring.collapse();
        animate().cancel();
        animate().alpha(0f).scaleX(0.94f).scaleY(0.94f).setDuration(150).setInterpolator(PocketUi.EASE)
                .withEndAction(this::gone).start();
    }

    /** Closes with the chosen slice flashing and the ring opening out towards the player. */
    public void confirm() {
        if (!showing) {
            return;
        }
        showing = false;
        PocketSounds.play(getContext(), PocketSounds.RADIAL_SELECT);
        ring.flash();
        animate().cancel();
        animate().alpha(0f).scaleX(1.06f).scaleY(1.06f).setStartDelay(70).setDuration(190)
                .setInterpolator(PocketUi.EASE).withEndAction(this::gone).start();
    }

    private void gone() {
        setVisibility(GONE);
        setScaleX(1f);
        setScaleY(1f);
        backdrop.setImageDrawable(null);
    }

    /** Selected slot, or -1 when the stick is centred / nothing chosen. */
    public int getSelected() {
        if (selected < 0 || selected >= icons.length || empty[selected]) {
            return -1;
        }
        return selected;
    }

    public PocketAction getSelectedAction() {
        int s = getSelected();
        return s < 0 || slots == null ? null : slots[s];
    }

    /** The ring's pages: their names (null for an empty one, which L1 / R1 pass) and which is up. */
    public void setPages(String[] names, int page) {
        this.pageNames = names != null ? names : new String[0];
        this.page = page;
        ring.invalidate();
    }

    public int getPage() {
        return page;
    }

    public void setTouchActions(TouchActions actions) {
        touchActions = actions;
    }

    /**
     * A finger works like the stick: slide over the slices, lift on one to choose it (one that
     * ends the game has to fill red first). Tap L1 / R1 beside the ring to turn the page; lift
     * anywhere else and it closes.
     */
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!showing) {
            return false; // fading out: the stream under it can have the touch
        }
        if (touchActions == null) {
            return true;
        }
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touchSide = ring.sideAt(x, y);
                touchOnSlice = touchSide == 0 && pointAt(x, y);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (touchSide == 0) {
                    touchOnSlice = pointAt(x, y);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (touchSide != 0) {
                    if (ring.sideAt(x, y) == touchSide) {
                        touchActions.turn(touchSide);
                    }
                }
                else if (touchOnSlice && getSelected() >= 0) {
                    touchActions.choose();
                }
                else {
                    touchActions.close();
                }
                touchSide = 0;
                touchOnSlice = false;
                return true;
            case MotionEvent.ACTION_CANCEL:
                touchSide = 0;
                touchOnSlice = false;
                return true;
            default:
                return true;
        }
    }

    /** Points the ring at a finger; true if it is over a slice. */
    private boolean pointAt(float x, float y) {
        float dx = x - getWidth() / 2f;
        float dy = y - getHeight() / 2f;
        float r = (float) Math.hypot(dx, dy);
        float outer = ring.outerRadius();
        if (icons.length == 0 || r < outer * 0.46f * 0.7f || r > outer + 36 * getResources().getDisplayMetrics().density) {
            return false;
        }
        onStick(dx / r, dy / r);
        return true;
    }

    /** Which slices are on now (a dot on each); set again after a page turn. */
    public void setLit(boolean[] on) {
        lit = on != null ? on : new boolean[0];
        ring.invalidate();
    }

    /** How pages turn: 0 = the wheel (three chambers), 1 = quick (one chamber, snappier). */
    public void setSpinStyle(int style) {
        spinDegrees = style == 1 ? 45f : SPIN_DEGREES;
        ring.setSpinStyle(style);
    }

    /** The ring's size: 1 as designed, a little smaller or larger as set in Settings. */
    public void setRingScale(float scale) {
        ringScale = Math.max(0.7f, Math.min(1.2f, scale));
        ring.invalidate();
    }

    private boolean asksFirstAt(int slot) {
        return slots != null && slot >= 0 && slot < slots.length && slot < empty.length && !empty[slot]
                && slots[slot].asksFirst();
    }

    /** The slice of n at an angle (degrees, 0 = up, clockwise). */
    static int sliceAtAngle(double angle, int n) {
        if (n <= 0) {
            return -1;
        }
        double a = ((angle % 360) + 360) % 360;
        float step = 360f / n;
        return (int) Math.floor(((a + step / 2) % 360) / step) % n;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    /** Another page of the same ring: it turns in from the side it came from (+1 = R1). */
    public void turnPage(PocketAction[] slots, int page, int direction) {
        String[] names = new String[slots.length];
        String[] texts = new String[slots.length];
        boolean[] none = new boolean[slots.length];
        for (int i = 0; i < slots.length; i++) {
            none[i] = slots[i] == PocketAction.NONE;
            names[i] = slots[i].name();
            texts[i] = none[i] ? "" : slots[i].shortLabel(getContext());
        }
        replace(slots, names, texts, none, page, direction);
    }

    /** turnPage for a ring of anyone's slices (icon names and labels, as showItems). */
    public void turnPageItems(String[] iconNames, String[] texts, int page, int direction) {
        boolean[] none = new boolean[texts.length];
        for (int i = 0; i < texts.length; i++) {
            none[i] = texts[i] == null || texts[i].isEmpty();
        }
        replace(null, iconNames, texts, none, page, direction);
    }

    private void replace(PocketAction[] slots, String[] iconNames, String[] texts, boolean[] none,
                         int page, int direction) {
        if (!showing) {
            return;
        }
        this.oldIcons = this.icons;
        this.oldLabels = this.labels;
        this.oldEmpty = this.empty;
        this.slots = slots;
        this.icons = iconNames;
        this.labels = texts;
        this.empty = none;
        this.page = page;
        this.armed = false;
        // The stick still points where it did: that slice of the new page is the one chosen
        if (selected >= none.length || (selected >= 0 && none[selected])) {
            selected = -1;
        }
        armStart = asksFirstAt(selected) ? android.os.SystemClock.uptimeMillis() : 0;
        armTicks = 0;
        lit = new boolean[0];
        // (The wheel brings its own sound and feel: a tick per chamber, a click as it locks)
        ring.turn(direction, selected);
    }

    public boolean isArmed() {
        return armed && getSelected() >= 0;
    }

    /** A slice chosen that stays open (volume): it flashes and clicks, and the ring stays up. */
    public void pulse() {
        if (!showing || getSelected() < 0) {
            return;
        }
        PocketSounds.play(getContext(), PocketSounds.RADIAL_SELECT);
        ring.flash();
    }

    /** Again while A is held: a lighter flash and tick, so a run of them doesn't buzz. */
    public void repeatPulse() {
        if (!showing || getSelected() < 0) {
            return;
        }
        PocketSounds.play(getContext(), PocketSounds.RADIAL_TICK);
        ring.flash();
    }

    /** Stick position in -1..1 (y down positive). */
    public void onStick(float x, float y) {
        if (!showing || icons.length == 0) {
            return;
        }
        float mag = (float) Math.hypot(x, y);
        if (mag < STICK_DEADZONE) {
            return; // keep the last choice so a released stick doesn't lose it
        }
        double angle = Math.toDegrees(Math.atan2(y, x)) + 90; // 0 = up, clockwise
        if (angle < 0) {
            angle += 360;
        }
        ring.pointTo((float) angle - 90f);
        select(sliceAtAngle(angle, icons.length));
    }

    /** D-pad: direction in 45 degree steps (0 = up, 2 = right, 4 = down, 6 = left). */
    public void onDirection(int eighth) {
        if (!showing || icons.length == 0) {
            return;
        }
        int n = icons.length;
        int slot = Math.round(eighth * n / 8f) % n;
        select(slot);
        ring.pointTo(-90f + slot * 360f / n);
    }

    public void rotate(int delta) {
        if (!showing || icons.length == 0) {
            return;
        }
        int n = icons.length;
        int base = selected < 0 ? 0 : selected;
        int slot = ((base + delta) % n + n) % n;
        select(slot);
        ring.pointTo(-90f + slot * 360f / n);
    }

    private void select(int slot) {
        if (slot != selected) {
            int previous = selected;
            selected = slot;
            armed = false;
            armStart = asksFirstAt(slot) ? android.os.SystemClock.uptimeMillis() : 0;
            armTicks = 0;
            ring.onSelectionChanged(previous, slot);
            // A light detent per slice, like a physical dial (the sound brings its tick)
            PocketSounds.play(getContext(), PocketSounds.RADIAL_TICK);
        }
    }

    // ---- Drawing -------------------------------------------------------------------------

    private final class Ring extends View {
        private final float d;
        private final Paint scrim = new Paint();
        private final Paint vignette = new Paint();
        private final Paint slice = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** The look's surface under each slice's light, so it reads as the same glass as the menus. */
        private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        /** The thin ring round everything, in the look's two colours. */
        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sliceSelected = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint hairline = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pointer = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint center = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint flashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint chip = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint armPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint icon = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF oval = new RectF();
        private final int accent;

        // Motion
        private final Spring open = new Spring(240f, 0.74f, 0f);
        private final Spring pointerAngle = new Spring(420f, 0.86f, -90f);
        private final Spring pointerAlpha = new Spring(300f, 1f, 0f);
        private final Spring centerSwap = new Spring(520f, 1f, 1f);
        private final Spring flash = new Spring(160f, 1f, 0f);
        /**
         * The wheel's turn still to go, in degrees (0 = home). A heavy spring: it spins in fast,
         * overshoots a touch and settles, like a well-made cylinder.
         */
        private Spring spin = new Spring(150f, 0.7f, 0f);
        /** When the ring opened (uptime), for the light that sweeps round it once; 0 when done. */
        private long openedAt;
        private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float lastSpin;
        private boolean spinLocked = true;
        /** Where the old page sits on the wheel, relative to the new one. */
        private float oldOffset;
        /** The ripple that runs out from the centre when a slice is chosen (0 to 1). */
        private final Spring wave = new Spring(220f, 1f, 1f);
        private Spring[] pops = new Spring[0];
        private Spring[] reveal = new Spring[0];
        private long[] revealAt = new long[0];
        private long lastFrameNanos;
        private int previousSelected = -1;
        private int lastLayoutW, lastLayoutH;

        Ring(Context context) {
            super(context);
            d = getResources().getDisplayMetrics().density;
            float sp = getResources().getDisplayMetrics().scaledDensity;
            accent = skin.accent;
            scrim.setColor(0x52000000);
            slice.setPathEffect(new CornerPathEffect(7 * d));
            sliceSelected.setPathEffect(new CornerPathEffect(7 * d));
            body.setPathEffect(new CornerPathEffect(7 * d));
            halo.setStyle(Paint.Style.STROKE);
            halo.setStrokeWidth(1.4f * d);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(1.1f * d);
            rim.setStrokeCap(Paint.Cap.ROUND);
            hairline.setStyle(Paint.Style.STROKE);
            hairline.setStrokeWidth(1f * d);
            pointer.setStyle(Paint.Style.STROKE);
            pointer.setStrokeCap(Paint.Cap.ROUND);
            pointer.setStrokeWidth(3f * d);
            pointer.setColor(accent);
            flashPaint.setPathEffect(new CornerPathEffect(7 * d));
            wavePaint.setStyle(Paint.Style.STROKE);
            wavePaint.setStrokeWidth(2.5f * d);
            chip.setStyle(Paint.Style.STROKE);
            chip.setStrokeWidth(1f * d);
            armPaint.setStyle(Paint.Style.STROKE);
            armPaint.setStrokeWidth(3f * d);
            armPaint.setStrokeCap(Paint.Cap.ROUND);
            armPaint.setColor(DANGER);
            shine.setStyle(Paint.Style.STROKE);
            Typeface medium = com.limelight.pocket.ui.PocketFonts.medium();
            label.setTypeface(medium);
            label.setTextSize(10.5f * sp);
            label.setTextAlign(Paint.Align.CENTER);
            big.setTypeface(medium);
            big.setTextSize(15.5f * sp);
            big.setColor(0xFFFFFFFF);
            big.setTextAlign(Paint.Align.CENTER);
            small.setTextSize(10.5f * sp);
            small.setColor(0x8CFFFFFF);
            small.setTextAlign(Paint.Align.CENTER);
        }

        void start(int count) {
            open.snap(0f);
            open.target = 1f;
            pops = new Spring[count];
            reveal = new Spring[count];
            revealAt = new long[count];
            long now = System.nanoTime();
            for (int i = 0; i < count; i++) {
                pops[i] = new Spring(560f, 0.58f, 0f);
                reveal[i] = new Spring(320f, 0.8f, 0f);
                // The ring blooms open clockwise from the top
                revealAt[i] = now + i * 22_000_000L;
            }
            pointerAlpha.snap(0f);
            centerSwap.snap(1f);
            flash.snap(0f);
            openedAt = PocketPrefs.animationsEnabled(getContext()) ? android.os.SystemClock.uptimeMillis() : 0;
            spin.snap(0f);
            lastSpin = 0f;
            spinLocked = true;
            wave.snap(1f);
            previousSelected = -1;
            lastFrameNanos = 0;
            if (!PocketPrefs.animationsEnabled(getContext())) {
                open.snap(1f);
                for (int i = 0; i < count; i++) {
                    reveal[i].snap(1f);
                }
            }
            invalidate();
        }

        void pointTo(float degrees) {
            // Shortest way round
            float current = pointerAngle.value;
            float delta = ((degrees - current) % 360f + 540f) % 360f - 180f;
            pointerAngle.target = current + delta;
            if (pointerAlpha.target == 0f) {
                pointerAngle.snap(degrees);
            }
            pointerAlpha.target = 1f;
            invalidate();
        }

        void onSelectionChanged(int previous, int now) {
            previousSelected = previous;
            for (int i = 0; i < pops.length; i++) {
                pops[i].target = i == now ? 1f : 0f;
            }
            centerSwap.snap(0f);
            centerSwap.target = 1f;
            invalidate();
        }

        void flash() {
            flash.snap(1f);
            flash.target = 0f;
            if (PocketPrefs.animationsEnabled(getContext())) {
                wave.snap(0f);
                wave.target = 1f;
            }
            invalidate();
        }

        /**
         * A new page: the wheel spins round three chambers into it, the old page riding out as
         * the new one rides in, and locks with a click.
         */
        void turn(int direction, int keep) {
            int count = icons.length;
            if (pops.length != count) {
                pops = new Spring[count];
                reveal = new Spring[count];
                revealAt = new long[count];
                for (int i = 0; i < count; i++) {
                    pops[i] = new Spring(560f, 0.58f, 0f);
                    reveal[i] = new Spring(320f, 0.8f, 1f);
                }
            }
            for (int i = 0; i < count; i++) {
                if (i == keep) {
                    pops[i].target = 1f;
                }
                else {
                    pops[i].snap(0f);
                }
            }
            int dir = direction >= 0 ? 1 : -1;
            if (PocketPrefs.animationsEnabled(getContext())) {
                // R1 turns it clockwise, L1 the other way; a second turn mid-spin carries on from there
                spin.value = Math.max(-2 * spinDegrees, Math.min(2 * spinDegrees, spin.value - dir * spinDegrees));
                spin.target = 0f;
                oldOffset = dir * spinDegrees;
                lastSpin = spin.value;
                spinLocked = false;
            }
            else {
                spin.snap(0f);
                spinLocked = true;
            }
            centerSwap.snap(0f);
            centerSwap.target = 1f;
            previousSelected = -1;
            invalidate();
        }

        /** The chosen slice turns red and bounces once: it asks first. */
        void arm() {
            int s = getSelected();
            if (s >= 0 && s < pops.length && PocketPrefs.animationsEnabled(getContext())) {
                pops[s].value = 0.5f;
                pops[s].velocity = 0f;
                pops[s].target = 1f;
            }
            centerSwap.snap(0f);
            centerSwap.target = 1f;
            invalidate();
        }

        /** Closing without a choice: the ring winds back in as it fades. */
        void collapse() {
            open.target = 0.7f;
            invalidate();
        }

        void setSpinStyle(int style) {
            float value = spin.value;
            spin = style == 1 ? new Spring(280f, 0.8f, 0f) : new Spring(150f, 0.7f, 0f);
            spin.snap(value);
        }

        /** The outer edge of the ring when it is open. */
        float outerRadius() {
            return Math.min(getWidth(), getHeight()) * 0.40f * ringScale;
        }

        /** -1 / +1 when (x, y) is on the L1 / R1 chip beside the ring, else 0. */
        int sideAt(float x, float y) {
            if (pageCount() <= 1 || Math.abs(y - getHeight() / 2f) > 34 * d) {
                return 0;
            }
            float cx = getWidth() / 2f;
            float off = outerRadius() + 58 * d;
            if (Math.abs(x - (cx - off)) <= 44 * d && neighbour(-1) >= 0) {
                return -1;
            }
            if (Math.abs(x - (cx + off)) <= 44 * d && neighbour(1) >= 0) {
                return 1;
            }
            return 0;
        }

        private int pageCount() {
            int count = 0;
            for (String name : pageNames) {
                count += name != null ? 1 : 0;
            }
            return count;
        }

        /** The page L1 (-1) or R1 (+1) would turn to, or -1. */
        private int neighbour(int direction) {
            int n = pageNames.length;
            for (int s = 1; s < n; s++) {
                int p = ((page + direction * s) % n + n) % n;
                if (pageNames[p] != null) {
                    return p;
                }
            }
            return -1;
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            lastLayoutW = w;
            lastLayoutH = h;
            halo.setShader(new android.graphics.SweepGradient(w / 2f, h / 2f,
                    new int[]{skin.accent, skin.accent2, skin.accent, skin.accent2, skin.accent}, null));
            float reach = Math.max(1f, Math.min(w, h) * 0.24f);
            center.setShader(new LinearGradient(0, h / 2f - reach, 0, h / 2f + reach, skin.panelHi, skin.panel,
                    Shader.TileMode.CLAMP));
            vignette.setShader(new RadialGradient(w / 2f, h / 2f, Math.max(w, h) * 0.62f,
                    new int[]{0x00000000, 0x00000000, 0x8C000000}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        }

        private boolean stepAll() {
            long now = System.nanoTime();
            float dt = lastFrameNanos == 0 ? 0.016f : Math.min(0.033f, (now - lastFrameNanos) / 1e9f);
            lastFrameNanos = now;
            boolean moving = open.step(dt);
            moving |= pointerAngle.step(dt);
            moving |= pointerAlpha.step(dt);
            moving |= centerSwap.step(dt);
            moving |= flash.step(dt);
            moving |= spin.step(dt);
            moving |= wave.step(dt);
            moving |= armed;
            if (!spinLocked) {
                // A ratchet: a tick as each chamber passes, then the lock as the wheel comes home
                float chamber = icons.length > 0 ? 360f / icons.length : 45f;
                boolean home = (lastSpin < 0f && spin.value >= 0f) || (lastSpin > 0f && spin.value <= 0f)
                        || spin.value == 0f;
                if (home) {
                    spinLocked = true;
                    PocketUi.haptic(getContext(), PocketUi.HAPTIC_CONFIRM);
                }
                else if (Math.floor(lastSpin / chamber) != Math.floor(spin.value / chamber)) {
                    PocketSounds.play(getContext(), PocketSounds.RADIAL_TICK);
                }
                lastSpin = spin.value;
            }
            if (armStart > 0 && !armed) {
                long held = android.os.SystemClock.uptimeMillis() - armStart;
                if (held >= ARM_MS) {
                    armed = true;
                    PocketUi.haptic(getContext(), PocketUi.HAPTIC_WARN);
                    arm();
                }
                else {
                    // A light tick a third and two thirds of the way: it can be felt filling
                    int third = (int) (3 * held / ARM_MS);
                    if (third > armTicks) {
                        armTicks = third;
                        PocketUi.haptic(getContext(), PocketUi.HAPTIC_TICK);
                    }
                }
                moving = true;
            }
            for (int i = 0; i < pops.length; i++) {
                moving |= pops[i].step(dt);
                if (reveal[i].target == 0f && now >= revealAt[i]) {
                    reveal[i].target = 1f;
                }
                moving |= reveal[i].step(dt) || reveal[i].target == 0f;
            }
            return moving;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean moving = stepAll();
            int w = getWidth();
            int h = getHeight();
            canvas.drawRect(0, 0, w, h, scrim);
            canvas.drawRect(0, 0, w, h, vignette);
            int n = icons.length;
            if (n == 0) {
                return;
            }
            float o = Math.max(0f, open.value);
            float cx = w / 2f;
            float cy = h / 2f;
            float step = 360f / n;
            float gap = 2.4f;

            // The wheel: the open twist plus the page spin, how fast it turns, how settled it is
            float twist = (1f - o) * -22f;
            float wheel = twist + spin.value;
            float velocity = spin.velocity + 22f * open.velocity;
            float blur = Math.min(1f, Math.abs(velocity) / 700f);
            float settle = clamp01(1f - Math.abs(spin.value) / step);
            float progress = 1f - Math.min(1f, Math.abs(spin.value) / spinDegrees);
            float newAlpha = spinLocked ? 1f : clamp01((progress - 0.3f) / 0.55f);
            float oldAlpha = spinLocked ? 0f : clamp01(1f - progress / 0.5f);

            // It sinks back a little while it spins, then comes up as it locks
            float baseR = Math.min(w, h) * 0.40f * ringScale * (1f - 0.035f * blur);
            float outerR = baseR * (0.86f + 0.14f * o);
            float innerR = outerR * 0.46f;
            int alpha = (int) (255 * clamp01(o * 1.4f));

            long now = android.os.SystemClock.uptimeMillis();
            float armP = armed ? 1f : armStart > 0 ? clamp01((now - armStart) / (float) ARM_MS) : 0f;
            float pulse = armed ? 0.8f + 0.2f * (float) Math.sin(now / 95.0) : 1f;
            int sel = getSelected();
            // The chosen slice: a solid face, the same one the menus' main buttons wear
            int selColor = blend(accent, DANGER, armP);
            int faceA = blend(skin.primaryA, DANGER, armP);
            int faceB = blend(skin.primaryB, darker(DANGER), armP);
            int faceInk = blend(skin.onPrimary, 0xFF0A0A0A, armP);

            // Light behind the chosen slice
            if (sel >= 0 && settle > 0.01f) {
                double a = Math.toRadians(-90f + sel * step + twist);
                float gx = cx + (float) Math.cos(a) * outerR * 0.78f;
                float gy = cy + (float) Math.sin(a) * outerR * 0.78f;
                float gr = 150 * d * (0.6f + 0.4f * pops[sel].value);
                glow.setShader(new RadialGradient(gx, gy, gr,
                        PocketTheme.withAlpha(selColor, (int) (0x38 * Math.min(1f, pops[sel].value) * o * pulse * settle)),
                        0x00000000, Shader.TileMode.CLAMP));
                canvas.drawCircle(gx, gy, gr, glow);
            }

            halo.setAlpha((int) (0x6B * clamp01(o)));
            canvas.drawCircle(cx, cy, outerR + 11 * d, halo);
            int veil = Math.round(skin.veil(backdrop.getDrawable() != null) * 0.78f);

            // The slices: glass, turning with the wheel; the chosen one lights up once it is home
            for (int i = 0; i < n; i++) {
                float r = Math.max(0f, Math.min(1.2f, reveal[i].value));
                float pop = Math.max(0f, pops[i].value) * settle;
                float ro = outerR * (0.9f + 0.1f * r) + pop * 10 * d;
                float ri = innerR + pop * 2 * d;
                // The chosen slice widens a little and its neighbours make way
                float startShift = 0f;
                float endShift = 0f;
                if (n >= 3) {
                    float own = Math.min(1f, pop);
                    float before = clamp01(pops[(i - 1 + n) % n].value) * settle;
                    float after = clamp01(pops[(i + 1) % n].value) * settle;
                    startShift = -1.2f * own + 2.4f * before;
                    endShift = 1.2f * own - 2.4f * after;
                }
                float start = -90f + i * step - step / 2 + gap / 2 + wheel + startShift;
                float sweep = step - gap - startShift + endShift;
                buildSlice(cx, cy, ro, ri, start, sweep);
                int sliceAlpha = (int) (alpha * Math.min(1f, r));
                boolean isSel = i == sel;

                // The look's surface, see-through over the frosted game
                body.setShader(new LinearGradient(cx, cy - ro, cx, cy + ro,
                        PocketTheme.withAlpha(skin.panelHi, (int) (veil * sliceAlpha / 255f)),
                        PocketTheme.withAlpha(skin.panel, (int) (veil * sliceAlpha / 255f)), Shader.TileMode.CLAMP));
                canvas.drawPath(path, body);
                // Glass slice: brighter at the top, a little lighter when chosen
                slice.setShader(new LinearGradient(cx, cy - ro, cx, cy + ro,
                        PocketTheme.withAlpha(0xFFFFFFFF, (int) ((0x24 + 0x10 * pop) * sliceAlpha / 255f)),
                        PocketTheme.withAlpha(0xFFFFFFFF, (int) ((0x0C + 0x08 * pop) * sliceAlpha / 255f)),
                        Shader.TileMode.CLAMP));
                canvas.drawPath(path, slice);
                if (pop > 0.01f) {
                    float strength = Math.min(1f, pop) * (isSel ? pulse : 1f);
                    // Both colours run across the slice itself, whichever way it faces
                    double facing = Math.toRadians(start + sweep / 2f);
                    float mx = cx + (float) Math.cos(facing) * (ro + ri) / 2f;
                    float my = cy + (float) Math.sin(facing) * (ro + ri) / 2f;
                    float span = Math.max(1f, (ro - ri) * 0.62f);
                    sliceSelected.setShader(new LinearGradient(mx - span, my - span * 0.6f, mx + span, my + span * 0.6f,
                            PocketTheme.withAlpha(isSel ? faceA : skin.primaryA, (int) (0xFA * strength * sliceAlpha / 255f)),
                            PocketTheme.withAlpha(isSel ? faceB : skin.primaryB, (int) (0xF2 * strength * sliceAlpha / 255f)),
                            Shader.TileMode.CLAMP));
                    canvas.drawPath(path, sliceSelected);
                }
                if (isSel && flash.value > 0.01f) {
                    flashPaint.setColor(PocketTheme.withAlpha(0xFFFFFFFF, (int) (255 * Math.min(1f, flash.value))));
                    canvas.drawPath(path, flashPaint);
                }
                // Ending the game: a red line runs round the slice until it is ready
                if (isSel && armP > 0f && armP < 1f) {
                    armPaint.setAlpha((int) (255 * o));
                    oval.set(cx - ro - 5 * d, cy - ro - 5 * d, cx + ro + 5 * d, cy + ro + 5 * d);
                    canvas.drawArc(oval, start + 1f, Math.max(0f, sweep - 2f) * armP, false, armPaint);
                }

                // Glass rim along the outer edge
                rim.setColor(PocketTheme.withAlpha(0xFFFFFFFF, (int) ((0x30 - 0x18 * Math.min(1f, pop)) * sliceAlpha / 255f)));
                oval.set(cx - ro + 1.5f * d, cy - ro + 1.5f * d, cx + ro - 1.5f * d, cy + ro - 1.5f * d);
                canvas.drawArc(oval, start + 2.5f, Math.max(0f, sweep - 5f), false, rim);
            }

            // As it opens, a soft light runs once round the glass, easing out as it goes
            if (openedAt > 0) {
                float sp = (now - openedAt) / 640f;
                if (sp >= 1f) {
                    openedAt = 0;
                }
                else {
                    float eased = 1f - (1f - sp) * (1f - sp) * (1f - sp);
                    float head = -90f + twist + 360f * eased;
                    float mr = (outerR + innerR) / 2f;
                    float fade = (float) Math.sin(Math.PI * sp);
                    shine.setStrokeWidth(Math.max(1f, outerR - innerR));
                    oval.set(cx - mr, cy - mr, cx + mr, cy + mr);
                    for (int k = 0; k < 6; k++) {
                        shine.setColor(PocketTheme.withAlpha(0xFFFFFFFF, (int) (0x24 * fade * (1f - k / 6f))));
                        canvas.drawArc(oval, head - (k + 1) * 7f, 7f, false, shine);
                    }
                    moving = true;
                }
            }

            // Icons and names ride the wheel: the old page out, the new one in, trailing while it spins
            for (int pass = 0; pass < 2; pass++) {
                boolean old = pass == 0;
                String[] ic = old ? oldIcons : icons;
                String[] lb = old ? oldLabels : labels;
                boolean[] em = old ? oldEmpty : empty;
                float contentAlpha = old ? oldAlpha : newAlpha;
                if (contentAlpha <= 0.01f || ic.length != n || lb.length != n || em.length != n) {
                    continue;
                }
                float offset = old ? oldOffset : 0f;
                for (int i = 0; i < n; i++) {
                    if (em[i]) {
                        continue;
                    }
                    float r = clamp01(reveal[i].value);
                    float pop = old ? 0f : Math.max(0f, pops[i].value) * settle;
                    float ro = outerR * (0.9f + 0.1f * r) + pop * 10 * d;
                    float ri = innerR + pop * 2 * d;
                    float mr = (ro + ri) / 2f;
                    float midShift = 0f;
                    if (!old && n >= 3) {
                        midShift = 1.2f * (clamp01(pops[(i - 1 + n) % n].value)
                                - clamp01(pops[(i + 1) % n].value)) * settle;
                    }
                    float midDeg = -90f + i * step + wheel + offset + midShift;
                    float t = Math.min(1f, pop);
                    float sliceAlpha = alpha * Math.min(1f, r) * contentAlpha;
                    // The trail: fainter copies behind it, the faster the wheel turns
                    if (blur > 0.05f) {
                        for (int k = GHOST.length; k >= 1; k--) {
                            float ga = GHOST[k - 1] * blur;
                            double gm = Math.toRadians(midDeg - velocity * 0.007f * k);
                            float gx = cx + (float) Math.cos(gm) * mr;
                            float gy = cy + (float) Math.sin(gm) * mr;
                            PocketIcons.draw(canvas, ic[i], gx, gy - 9 * d, 24 * d,
                                    PocketTheme.withAlpha(0xFFFFFFFF, (int) (0xEB * ga * sliceAlpha / 255f)), icon);
                        }
                    }
                    double mid = Math.toRadians(midDeg);
                    float ix = cx + (float) Math.cos(mid) * mr;
                    float iy = cy + (float) Math.sin(mid) * mr;
                    int fg = blend(0xF0FFFFFF, faceInk, t);
                    fg = PocketTheme.withAlpha(fg, (int) ((fg >>> 24) * sliceAlpha / 255f));
                    PocketIcons.draw(canvas, ic[i], ix, iy - 9 * d, (24 + 3 * t) * d, fg, icon);
                    // A word going past fast is only noise: names fade while it spins
                    label.setColor(PocketTheme.withAlpha(blend(0xFFFFFFFF, faceInk, t),
                            (int) ((0xD1 + 0x1E * t) * sliceAlpha / 255f * (1f - 0.85f * blur))));
                    drawFitted(canvas, lb[i], ix, iy + 15 * d - (label.ascent() + label.descent()) / 2,
                            (ro - ri) * 0.9f, label);
                    // Switched on now: a small dot by the outer edge
                    if (!old && i < lit.length && lit[i]) {
                        float dr = ro - 8 * d;
                        float lx = cx + (float) Math.cos(mid) * dr;
                        float ly = cy + (float) Math.sin(mid) * dr;
                        dot.setColor(PocketTheme.withAlpha(t > 0.5f ? faceInk : accent, (int) sliceAlpha));
                        canvas.drawCircle(lx, ly, 3 * d, dot);
                    }
                }
            }

            // The ripple of a choice, running out past the ring
            if (wave.target == 1f && wave.value < 0.995f) {
                float wv = Math.max(0f, wave.value);
                wavePaint.setColor(PocketTheme.withAlpha(selColor, (int) (0xC0 * (1f - Math.min(1f, wv)))));
                canvas.drawCircle(cx, cy, innerR + (outerR + 46 * d - innerR) * wv, wavePaint);
            }

            // Pointer that glides after the stick
            hairline.setColor(PocketTheme.withAlpha(0xFFFFFFFF, (int) (0x14 * o)));
            float pr = innerR - 9 * d;
            canvas.drawCircle(cx, cy, pr, hairline);
            if (pointerAlpha.value > 0.01f) {
                pointer.setColor(selColor);
                pointer.setAlpha((int) (255 * Math.min(1f, pointerAlpha.value) * o));
                oval.set(cx - pr, cy - pr, cx + pr, cy + pr);
                canvas.drawArc(oval, pointerAngle.value - 14f, 28f, false, pointer);
            }

            // Centre glass
            float cr = innerR - 18 * d;
            center.setAlpha((int) (Math.max(0xB8, skin.veil(backdrop.getDrawable() != null)) * clamp01(o)));
            canvas.drawCircle(cx, cy, cr, center);
            hairline.setColor(PocketTheme.withAlpha(0xFFFFFFFF, (int) (0x2E * clamp01(o))));
            canvas.drawCircle(cx, cy, cr, hairline);

            float swap = clamp01(centerSwap.value);
            int contentAlpha = (int) (255 * swap * o);
            float lift = (1f - swap) * 6 * d;
            if (sel >= 0) {
                int fgc = blend(0xFFFFFFFF, DANGER, 0.45f * armP);
                PocketIcons.draw(canvas, icons[sel], cx, cy - 20 * d + lift, 34 * d,
                        PocketTheme.withAlpha(fgc, contentAlpha), icon);
                big.setAlpha(contentAlpha);
                drawFitted(canvas, labels[sel], cx, cy + 14 * d + lift - (big.ascent() + big.descent()) / 2, cr * 1.7f, big);
                // Underneath: the keys it presses on the PC, or how to choose; ending the game, how far along
                String under;
                if (armed) {
                    under = getContext().getString(R.string.pocket_radial_armed);
                }
                else if (armStart > 0) {
                    under = getContext().getString(R.string.pocket_radial_arming);
                }
                else {
                    String keys = slots != null && sel < slots.length ? slots[sel].keys() : null;
                    boolean again = slots != null && sel < slots.length && slots[sel].repeats();
                    boolean isOn = sel < lit.length && lit[sel];
                    under = isOn ? getContext().getString(R.string.pocket_radial_on)
                            : keys != null ? keys : getContext().getString(again
                            ? R.string.pocket_radial_repeat : R.string.pocket_radial_hint);
                }
                small.setColor(armP > 0f ? DANGER : 0xFFFFFFFF);
                small.setAlpha((int) ((armP > 0f ? 0xFF : 0x8C) * swap * o));
                drawFitted(canvas, under, cx, cy + 34 * d + lift - (small.ascent() + small.descent()) / 2, cr * 1.6f, small);
                small.setColor(0x8CFFFFFF);
            }
            else {
                big.setAlpha(contentAlpha);
                float sz = big.getTextSize();
                big.setTextSize(sz * 1.45f);
                canvas.drawText(centerTop, cx, cy - 4 * d - (big.ascent() + big.descent()) / 2 - 6 * d, big);
                big.setTextSize(sz);
                small.setColor(0x8CFFFFFF);
                small.setAlpha((int) (0x9E * o));
                canvas.drawText(centerBottom, cx, cy + 18 * d - (small.ascent() + small.descent()) / 2, small);
                if (pageCount() > 1 && page >= 0 && page < pageNames.length && pageNames[page] != null) {
                    // Which page: its name above the time, a dot for each page below
                    small.setColor(accent);
                    small.setAlpha(contentAlpha);
                    float spacing = small.getLetterSpacing();
                    small.setLetterSpacing(0.14f);
                    canvas.drawText(pageNames[page].toUpperCase(java.util.Locale.getDefault()), cx,
                            cy - 33 * d - (small.ascent() + small.descent()) / 2, small);
                    small.setLetterSpacing(spacing);
                    small.setColor(0x8CFFFFFF);
                    drawDots(canvas, cx, cy + 36 * d, o);
                }
            }

            // Either side of the ring: the pages L1 and R1 turn to
            if (pageCount() > 1) {
                int before = neighbour(-1);
                int after = neighbour(1);
                if (before >= 0) {
                    drawSide(canvas, cx - outerR - 58 * d, cy, "L1", pageNames[before], o);
                }
                if (after >= 0) {
                    drawSide(canvas, cx + outerR + 58 * d, cy, "R1", pageNames[after], o);
                }
            }

            if (moving) {
                postInvalidateOnAnimation();
            }
        }

        private void drawDots(Canvas canvas, float cx, float y, float o) {
            float spacing = 10 * d;
            float x = cx - (pageCount() - 1) * spacing / 2f;
            for (int p = 0; p < pageNames.length; p++) {
                if (pageNames[p] == null) {
                    continue;
                }
                boolean current = p == page;
                dot.setColor(current ? PocketTheme.withAlpha(accent, (int) (255 * Math.min(1f, o)))
                        : PocketTheme.withAlpha(0xFFFFFFFF, (int) (0x47 * Math.min(1f, o))));
                canvas.drawCircle(x, y, (current ? 3.2f : 2.2f) * d, dot);
                x += spacing;
            }
        }

        private void drawSide(Canvas canvas, float x, float y, String button, String name, float o) {
            if (name == null || x < 24 * d || x > getWidth() - 24 * d) {
                return;
            }
            float a = Math.min(1f, o);
            float half = 15 * d;
            oval.set(x - half, y - 22 * d, x + half, y - 4 * d);
            chip.setColor(PocketTheme.withAlpha(0xFFFFFFFF, (int) (0x66 * a)));
            canvas.drawRoundRect(oval, 9 * d, 9 * d, chip);
            label.setColor(PocketTheme.withAlpha(0xFFFFFFFF, (int) (0xD9 * a)));
            canvas.drawText(button, x, y - 13 * d - (label.ascent() + label.descent()) / 2, label);
            small.setColor(0x8CFFFFFF);
            small.setAlpha((int) (0x8C * a));
            canvas.drawText(name, x, y + 12 * d - (small.ascent() + small.descent()) / 2, small);
        }

        private void buildSlice(float cx, float cy, float ro, float ri, float start, float sweep) {
            path.reset();
            oval.set(cx - ro, cy - ro, cx + ro, cy + ro);
            path.arcTo(oval, start, sweep, true);
            oval.set(cx - ri, cy - ri, cx + ri, cy + ri);
            path.arcTo(oval, start + sweep, -sweep);
            path.close();
        }

        private void drawFitted(Canvas canvas, String text, float x, float baseline, float maxWidth, Paint paint) {
            if (text == null || text.isEmpty()) {
                return;
            }
            float width = paint.measureText(text);
            int aside = text.indexOf(" (");
            if (width > maxWidth && aside > 0) {
                // "Name (keys)": the name alone, in its full size, before anything shrinks
                text = text.substring(0, aside);
                width = paint.measureText(text);
            }
            if (width <= maxWidth || width == 0) {
                canvas.drawText(text, x, baseline, paint);
                return;
            }
            float original = paint.getTextSize();
            paint.setTextSize(original * maxWidth / width);
            canvas.drawText(text, x, baseline, paint);
            paint.setTextSize(original);
        }
    }

    /** A slice that ends the game, asking once more. */
    private static final int DANGER = 0xFFFF5A5F;

    private static int darker(int color) {
        int r = (int) (((color >> 16) & 0xFF) * 0.9f);
        int g = (int) (((color >> 8) & 0xFF) * 0.9f);
        int b = (int) ((color & 0xFF) * 0.92f);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** Linear blend of two ARGB colours. */
    private static int blend(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int aa = a >>> 24, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = b >>> 24, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
                | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }
}
