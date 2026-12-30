package com.limelight.pocket;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.pocket.ui.ConsoleScreen;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketMotion;
import com.limelight.pocket.ui.RadialMenuView;
import com.limelight.pocket.ui.StreamMenuView;

import java.util.ArrayList;
import java.util.List;

/**
 * The radial menu, edited as itself: the real ring on screen; point at a slice with the stick
 * (or the D-pad), A picks what it does from a list with icons, and the ring shows the change
 * straight away. Two rings: the one in a stream, and the one over every game.
 */
public class RadialEditorActivity extends ConsoleActivity {

    private static final String EXTRA_GLOBAL = "global";

    public static void open(Activity from, boolean global) {
        from.startActivity(new Intent(from, RadialEditorActivity.class).putExtra(EXTRA_GLOBAL, global));
    }

    private boolean global;
    private RadialMenuView ring;
    private LinearLayout head;
    private LinearLayout hints;
    private int lastSlot = -1;
    /** The page being edited (L1 / R1 turn it). */
    private int page;

    @Override
    protected boolean allowsAutoResume() {
        return false;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        global = getIntent().getBooleanExtra(EXTRA_GLOBAL, false);
        float d = getResources().getDisplayMetrics().density;
        ConsoleScreen screen = ConsoleScreen.stage(this);

        ring = new RadialMenuView(this);
        ring.setRingScale(ButtonActions.ringScale(this));
        ring.setSpinStyle(ButtonActions.radialSpinChoice(this));
        ring.setTouchActions(new RadialMenuView.TouchActions() {
            @Override
            public void choose() {
                edit();
            }

            @Override
            public void turn(int direction) {
                RadialEditorActivity.this.turn(direction);
            }

            @Override
            public void close() {
                // Off the ring: nothing, the editor stays (B or Back leaves it)
            }
        });
        screen.main.addView(ring, ConsoleScreen.fill());

        head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(Math.round(40 * d), Math.round(30 * d), 0, 0);
        TextView eyebrow = new TextView(this);
        eyebrow.setText(R.string.pocket_radial_editor_eyebrow);
        eyebrow.setTypeface(PocketFonts.bold());
        eyebrow.setLetterSpacing(0.16f);
        eyebrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        eyebrow.setTextColor(screen.skin.accent);
        head.addView(eyebrow);
        final TextView title = new TextView(this);
        title.setText(global ? R.string.pocket_header_everywhere_radial : R.string.pocket_header_radial);
        title.setTypeface(PocketFonts.display());
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTextColor(0xFFFFFFFF);
        head.addView(title);
        final TextView how = new TextView(this);
        how.setText(R.string.pocket_radial_editor_how);
        how.setTypeface(PocketFonts.medium());
        how.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        how.setTextColor(screen.skin.soft);
        how.setVisibility(View.INVISIBLE);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hl.topMargin = Math.round(8 * d);
        head.addView(how, hl);
        screen.main.addView(head, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START));
        ring.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL || b - t != oldB - oldT) {
                v.post(() -> besideTheRing(title, how));
            }
        });

        hints = ConsoleScreen.hintBar(this);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        hlp.rightMargin = Math.round(26 * d);
        hlp.bottomMargin = Math.round(12 * d);
        screen.main.addView(hints, hlp);
        fillHintBar(this, hints, hintA(this, R.string.pocket_radial_editor_change),
                new Hint("L1 R1", 0xFFFFFFFF, getString(R.string.pocket_radial_editor_turn)),
                hintB(this, R.string.pocket_hint_back));
        setContentView(screen.root);
        show();
    }

    /** The words stand beside the ring, never on it: each as wide as the room there is at its foot. */
    private void besideTheRing(TextView title, TextView how) {
        if (ring.getWidth() <= 0 || ring.getHeight() <= 0) {
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        float top = head.getTop() + title.getTop();
        float foot = fit(title, top, 1, 3, 90 * d);
        // (no room for how it works on a square screen: the buttons at the foot say it)
        how.setVisibility(foot > 0 && fit(how, foot + 8 * d, 2, 6, 110 * d) > 0 ? View.VISIBLE : View.GONE);
    }

    /** Gives a text the room beside the ring from top on, in as few lines as it takes; its foot, or -1. */
    private float fit(TextView text, float top, int fewest, int most, float narrowest) {
        float d = getResources().getDisplayMetrics().density;
        float r = ring.ringRadius() + 12 * d;
        for (int lines = fewest; lines <= most; lines++) {
            float foot = top + lines * text.getLineHeight();
            float dy = Math.abs(ring.getHeight() / 2f - foot);
            float edge = ring.getWidth() / 2f - (dy < r ? (float) Math.sqrt(r * r - dy * dy) : 0f);
            int room = Math.round(edge - head.getPaddingStart());
            if (room < narrowest) {
                break;
            }
            text.setMaxWidth(room);
            text.measure(View.MeasureSpec.makeMeasureSpec(room, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            if (text.getLineCount() <= lines) {
                return top + text.getMeasuredHeight();
            }
        }
        return -1;
    }

    /** The ring opens by itself: the words and the hints around it arrive. */
    @Override
    protected void playEntrance(boolean fromBoot) {
        if (PocketPrefs.animationsEnabled(this)) {
            PocketMotion.arrive(head, 60, 0, -14, 1f);
            PocketMotion.arrive(hints, 140, 0, 14, 1f);
        }
    }

    private int slots() {
        return ButtonActions.RADIAL_SLOTS;
    }

    private String icon(int slot) {
        return ButtonActions.getRadial(this, page * ButtonActions.RADIAL_SLOTS + slot).name();
    }

    private String label(int slot) {
        PocketAction a = ButtonActions.getRadial(this, page * ButtonActions.RADIAL_SLOTS + slot);
        return a == PocketAction.NONE ? getString(R.string.pocket_radial_empty_slot) : a.shortLabel(this);
    }

    /** The ring as it is now (on the slice that was just changed). */
    private void show() {
        int n = slots();
        String[] icons = new String[n];
        String[] labels = new String[n];
        for (int i = 0; i < n; i++) {
            icons[i] = icon(i);
            labels[i] = label(i);
        }
        ring.showItems(icons, labels, getString(R.string.pocket_radial_editor_center),
                getString(global ? R.string.pocket_radial_editor_everywhere : R.string.pocket_radial_editor_stream));
        ring.setPages(pageNames(), page);
        if (lastSlot >= 0) {
            final int s = lastSlot;
            ring.post(() -> ring.onDirection(s * 8 / n));
        }
    }

    /** A: what the chosen slice does, picked from a list (with icons; the current one ticked). */
    private void edit() {
        final int slot = ring.getSelected();
        if (slot < 0) {
            PocketSounds.play(this, PocketSounds.ERROR);
            return;
        }
        lastSlot = slot;
        final int index = page * ButtonActions.RADIAL_SLOTS + slot;
        List<StreamMenuView.Item> items = new ArrayList<>();
        {
            PocketAction now = ButtonActions.getRadial(this, index);
            for (final PocketAction a : PocketAction.forRadial()) {
                items.add(StreamMenuView.Item.action((a == now ? "✓  " : "") + a.listLabel(this), () -> {
                    if (a.customSlot() >= 0 && CustomShortcuts.keys(this, a.customSlot()).length == 0) {
                        // Not put together yet: the keys first, then it goes on the slice
                        ring.postDelayed(() -> CustomShortcuts.build(this, a.customSlot(), () -> {
                            if (CustomShortcuts.keys(this, a.customSlot()).length > 0) {
                                ButtonActions.setRadial(this, index, a);
                            }
                            picked();
                        }), 280);
                        return;
                    }
                    ButtonActions.setRadial(this, index, a);
                    picked();
                }).withIcon(a.name()));
            }
        }
        PocketSounds.play(this, PocketSounds.OPEN);
        showConsolePanel(label(slot), getString(R.string.pocket_radial_editor_pick), null, items);
    }

    /** Every page by name (here even an empty one, to fill it). */
    private String[] pageNames() {
        String[] names = new String[ButtonActions.RADIAL_PAGES];
        for (int p = 0; p < names.length; p++) {
            names[p] = getString(ButtonActions.radialPageName(p));
        }
        return names;
    }

    /** L1 / R1: the page before or after. */
    private void turn(int direction) {
        int n = ButtonActions.RADIAL_PAGES;
        page = ((page + direction) % n + n) % n;
        String[] icons = new String[slots()];
        String[] labels = new String[slots()];
        for (int i = 0; i < icons.length; i++) {
            icons[i] = icon(i);
            labels[i] = label(i);
        }
        ring.turnPageItems(icons, labels, page, direction);
    }

    private void picked() {
        hideConsolePanel();
        PocketSounds.play(this, PocketSounds.TOGGLE_ON);
        ring.postDelayed(this::show, 160);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (isConsolePanelShowing()) {
            return super.dispatchKeyEvent(event);
        }
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean first = down && event.getRepeatCount() == 0;
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (down) {
                    ring.onDirection(0);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (down) {
                    ring.onDirection(2);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) {
                    ring.onDirection(4);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (down) {
                    ring.onDirection(6);
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_L1:
                if (first) {
                    turn(-1);
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_R1:
                if (first) {
                    turn(1);
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_A:
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (first) {
                    edit();
                }
                return true;
            case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
                if (first) {
                    PocketSounds.play(this, PocketSounds.BACK);
                    finish();
                }
                return true;
            default:
                return super.dispatchKeyEvent(event);
        }
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent ev) {
        if (!isConsolePanelShowing() && (ev.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && ev.getAction() == MotionEvent.ACTION_MOVE) {
            float lx = ev.getAxisValue(MotionEvent.AXIS_X);
            float ly = ev.getAxisValue(MotionEvent.AXIS_Y);
            float rx = ev.getAxisValue(MotionEvent.AXIS_Z);
            float ry = ev.getAxisValue(MotionEvent.AXIS_RZ);
            if (Math.hypot(rx, ry) > Math.hypot(lx, ly)) {
                ring.onStick(rx, ry);
            }
            else {
                ring.onStick(lx, ly);
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(ev);
    }
}
