package com.limelight.pocket;

import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.KeyboardAccessibilityService;
import com.limelight.R;
import com.limelight.pocket.ui.ConsoleScreen;
import com.limelight.pocket.ui.PadView;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketMotion;
import com.limelight.pocket.ui.PocketUi;
import com.limelight.pocket.ui.Skin;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * The handheld, drawn, doing what the real one does, and exactly what every button sends (key
 * code, scan code, device, flags) and whether the accessibility service can see it. For setting up
 * M1/M2, for a Home button that doesn't answer, and for a stick that doesn't come back to the middle.
 */
public class ButtonTestActivity extends ConsoleActivity implements KeyboardAccessibilityService.KeyTestListener {

    @Override
    protected boolean allowsAutoResume() {
        return false;
    }

    /** How many of the last presses are listed. */
    private static final int LISTED = 9;

    private Skin skin;
    private PadView pad;
    private TextView bigName;
    private TextView details;
    private TextView serviceStatus;
    private TextView none;
    private final TextView[] names = new TextView[LISTED];
    private final TextView[] codes = new TextView[LISTED];
    private final Deque<String[]> history = new ArrayDeque<>();
    private long lastBackUp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ConsoleScreen screen = ConsoleScreen.column(this, 26, 14, 10);
        skin = screen.skin;
        ViewGroup column = screen.main;
        column.addView(screen.header(getString(R.string.pocket_set_button_test), getString(R.string.pocket_button_test_help)));

        LinearLayout both = new LinearLayout(this);
        both.setOrientation(LinearLayout.HORIZONTAL);
        column.addView(both, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // The handheld itself, the last button on its screen
        FrameLayout now = new FrameLayout(this);
        now.setTag("glass_panel");
        now.setPadding(dp(14), dp(12), dp(14), dp(12));
        both.addView(now, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.75f));
        pad = new PadView(this);
        now.addView(pad, ConsoleScreen.fill());
        LinearLayout says = new LinearLayout(this);
        says.setOrientation(LinearLayout.VERTICAL);
        says.setGravity(Gravity.CENTER);
        now.addView(says, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        bigName = screen.text(20, 0xFFFFFFFF, PocketFonts.bold());
        bigName.setText(R.string.pocket_button_test_waiting);
        bigName.setLetterSpacing(-0.015f);
        bigName.setGravity(Gravity.CENTER);
        bigName.setMaxLines(2);
        says.addView(bigName);
        details = screen.text(9.5f, skin.soft, null);
        details.setGravity(Gravity.CENTER);
        details.setLineSpacing(dp(2), 1f);
        details.setPadding(0, dp(6), 0, 0);
        details.setVisibility(View.GONE);
        says.addView(details);
        pad.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int wide = Math.round(pad.screenWidth());
            if (wide > 0 && wide != bigName.getMaxWidth()) {
                pad.post(() -> {
                    bigName.setMaxWidth(wide);
                    details.setMaxWidth(wide);
                });
            }
        });

        // The ones before it
        LinearLayout before = screen.panel(16, 13);
        LinearLayout.LayoutParams beforeLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        beforeLp.setMarginStart(dp(10));
        both.addView(before, beforeLp);
        before.addView(screen.caption(getString(R.string.pocket_button_test_recent)));
        none = screen.text(11.5f, skin.faint, null);
        none.setText(R.string.pocket_button_test_none);
        none.setPadding(0, dp(9), 0, 0);
        before.addView(none);
        for (int i = 0; i < LISTED; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(i == 0 ? 9 : 5), 0, 0);
            // The older, the fainter
            row.setAlpha(1f - i * 0.075f);
            names[i] = screen.text(12, 0xFFFFFFFF, PocketFonts.semibold());
            names[i].setSingleLine(true);
            names[i].setEllipsize(TextUtils.TruncateAt.END);
            row.addView(names[i], new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            codes[i] = screen.text(10, skin.soft, PocketFonts.medium());
            codes[i].setSingleLine(true);
            row.addView(codes[i]);
            before.addView(row);
        }

        serviceStatus = screen.text(11.5f, skin.soft, PocketFonts.medium());
        serviceStatus.setPadding(dp(2), dp(10), 0, 0);
        column.addView(serviceStatus);

        LinearLayout hints = screen.addHints();
        fillHintBar(this, hints, hintB(this, R.string.pocket_button_test_exit));
        setContentView(screen.root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        KeyboardAccessibilityService.startKeyTest(this);
        boolean enabled = QuickSettingsActivity.isAccessibilityServiceEnabled(this);
        serviceStatus.setText(enabled ? R.string.pocket_button_test_service_on : R.string.pocket_button_test_service_off);
        serviceStatus.setTextColor(enabled ? Skin.GOOD : skin.soft);
    }

    @Override
    protected void onPause() {
        super.onPause();
        KeyboardAccessibilityService.stopKeyTest(this);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int keyCode = event.getKeyCode();
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return super.dispatchKeyEvent(event);
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            show(event, false);
        }
        pad.press(partOf(event), event.getAction() == KeyEvent.ACTION_DOWN);
        // Press B / Back twice quickly to leave
        if ((keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_BUTTON_B)
                && event.getAction() == KeyEvent.ACTION_UP) {
            long now = SystemClock.uptimeMillis();
            if (now - lastBackUp < 700) {
                finish();
            }
            lastBackUp = now;
        }
        return true;
    }

    /** What the key is on the drawing: a button everyone has, or the one set as M1 or M2. */
    private int partOf(KeyEvent event) {
        int part = PadView.of(event.getKeyCode());
        if (part < 0 && PocketPrefs.matchesHotkey(PocketPrefs.getMenuHotkey(this), event)) {
            part = PadView.M1;
        }
        else if (part < 0 && PocketPrefs.matchesHotkey(PocketPrefs.getM2Hotkey(this), event)) {
            part = PadView.M2;
        }
        return part;
    }

    /** The sticks, the triggers and the directions, as they are (nothing here moves with them). */
    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if ((event.getSource() & InputDevice.SOURCE_CLASS_JOYSTICK) == 0) {
            return super.dispatchGenericMotionEvent(event);
        }
        pad.sticks(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y),
                event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ));
        pad.triggers(Math.max(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)),
                Math.max(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS)));
        float x = event.getAxisValue(MotionEvent.AXIS_HAT_X);
        float y = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        if (x != hatX || y != hatY) {
            // (only when it is the hat that moved: the directions may be keys of their own)
            if (x != hatX && Math.abs(x) > 0.5f) {
                showHat(event, x < 0 ? "DPAD LEFT" : "DPAD RIGHT", MotionEvent.AXIS_HAT_X);
            }
            if (y != hatY && Math.abs(y) > 0.5f) {
                showHat(event, y < 0 ? "DPAD UP" : "DPAD DOWN", MotionEvent.AXIS_HAT_Y);
            }
            hatX = x;
            hatY = y;
            pad.hat(x, y);
        }
        return true;
    }

    /** A direction that is no key but a place on an axis. */
    private void showHat(MotionEvent event, String name, int axis) {
        InputDevice device = event.getDevice();
        say(name, MotionEvent.axisToString(axis) + "  " + Math.round(event.getAxisValue(axis))
                + "\n" + (device != null ? device.getName() : "\u2014")
                + " \u00b7 device " + event.getDeviceId()
                + "\nsource 0x" + Integer.toHexString(event.getSource()), "hat");
    }

    private float hatX;
    private float hatY;

    @Override
    public void onServiceKeyEvent(final KeyEvent event) {
        final boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        runOnUiThread(() -> {
            if (down && event.getRepeatCount() == 0) {
                show(event, true);
            }
            pad.press(partOf(event), down);
        });
    }

    private void show(KeyEvent event, boolean viaService) {
        String code = KeyEvent.keyCodeToString(event.getKeyCode());
        String name = code.replace("KEYCODE_", "").replace("BUTTON_", "").replace('_', ' ');
        InputDevice device = event.getDevice();
        StringBuilder sb = new StringBuilder();
        sb.append(code).append("  ").append(event.getKeyCode())
                .append(" \u00b7 scan ").append(event.getScanCode())
                .append("\n").append(device != null ? device.getName() : "\u2014")
                .append(" \u00b7 device ").append(event.getDeviceId())
                .append("\nsource 0x").append(Integer.toHexString(event.getSource()))
                .append(" \u00b7 flags 0x").append(Integer.toHexString(event.getFlags()));
        if ((event.getFlags() & KeyEvent.FLAG_FALLBACK) != 0) {
            sb.append(" \u00b7 fallback");
        }
        if ((event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) {
            sb.append(" \u00b7 virtual key");
        }
        if (viaService) {
            sb.append("\n").append(getString(R.string.pocket_button_test_via_service));
        }
        say(name, sb.toString(), event.getKeyCode() + " / " + event.getScanCode()
                + (event.getFlags() != 0 ? "   0x" + Integer.toHexString(event.getFlags()) : "")
                + (viaService ? "   \u24d0" : ""));
    }

    /** What was pressed, on the handheld's screen and first in the list. */
    private void say(String name, String about, String code) {
        bigName.setText(name);
        details.setText(about);
        details.setVisibility(View.VISIBLE);
        PocketUi.tick(this);
        // The key goes down and comes back up
        PocketMotion.pop(bigName, 0.88f);

        history.addFirst(new String[]{name, code});
        while (history.size() > LISTED) {
            history.removeLast();
        }
        none.setVisibility(View.GONE);
        int i = 0;
        for (String[] each : history) {
            names[i].setText(each[0]);
            codes[i].setText(each[1]);
            i++;
        }
    }
}
