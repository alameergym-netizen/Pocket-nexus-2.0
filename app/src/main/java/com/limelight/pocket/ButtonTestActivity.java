package com.limelight.pocket;

import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.KeyboardAccessibilityService;
import com.limelight.R;
import com.limelight.pocket.ui.ConsoleScreen;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketMotion;
import com.limelight.pocket.ui.PocketUi;
import com.limelight.pocket.ui.Skin;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Shows exactly what every button sends (key code, scan code, device, flags) and whether the
 * accessibility service can see it. Used to set up M1/M2 and to diagnose the Home button.
 */
public class ButtonTestActivity extends ConsoleActivity implements KeyboardAccessibilityService.KeyTestListener {

    @Override
    protected boolean allowsAutoResume() {
        return false;
    }

    private Skin skin;
    private TextView bigName;
    private TextView details;
    private TextView serviceStatus;
    private TextView log;
    private final Deque<String> history = new ArrayDeque<>();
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

        // The last button, as a big key
        LinearLayout now = screen.panel(18, 14);
        now.setGravity(Gravity.CENTER);
        both.addView(now, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.45f));
        bigName = screen.text(25, 0xFFFFFFFF, PocketFonts.bold());
        bigName.setText(R.string.pocket_button_test_waiting);
        bigName.setLetterSpacing(-0.015f);
        bigName.setGravity(Gravity.CENTER);
        bigName.setMinWidth(dp(120));
        bigName.setPadding(dp(24), dp(13), dp(24), dp(14));
        bigName.setBackground(skin.tileFace(this, 18));
        now.addView(bigName, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        details = screen.text(12, skin.soft, null);
        details.setGravity(Gravity.CENTER);
        details.setPadding(0, dp(12), 0, 0);
        now.addView(details);

        // The ones before it
        LinearLayout before = screen.panel(16, 14);
        LinearLayout.LayoutParams beforeLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        beforeLp.setMarginStart(dp(10));
        both.addView(before, beforeLp);
        before.addView(screen.caption(getString(R.string.pocket_button_test_recent)));
        log = screen.text(11, skin.soft, android.graphics.Typeface.MONOSPACE);
        log.setLineSpacing(dp(4), 1f);
        log.setPadding(0, dp(9), 0, 0);
        before.addView(log);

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

    @Override
    public void onServiceKeyEvent(final KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            runOnUiThread(() -> show(event, true));
        }
    }

    private void show(KeyEvent event, boolean viaService) {
        String name = KeyEvent.keyCodeToString(event.getKeyCode()).replace("KEYCODE_", "");
        InputDevice device = event.getDevice();
        String deviceName = device != null ? device.getName() : "—";
        StringBuilder sb = new StringBuilder();
        sb.append("keycode ").append(event.getKeyCode())
                .append(" · scancode ").append(event.getScanCode())
                .append("\n").append(deviceName)
                .append(" · device ").append(event.getDeviceId())
                .append("\nsource 0x").append(Integer.toHexString(event.getSource()))
                .append(" · flags 0x").append(Integer.toHexString(event.getFlags()));
        if ((event.getFlags() & KeyEvent.FLAG_FALLBACK) != 0) {
            sb.append(" · fallback");
        }
        if ((event.getFlags() & KeyEvent.FLAG_VIRTUAL_HARD_KEY) != 0) {
            sb.append(" · virtual key");
        }
        if (viaService) {
            sb.append("\n").append(getString(R.string.pocket_button_test_via_service));
        }
        bigName.setText(name);
        details.setText(sb.toString());
        PocketUi.tick(this);
        // The key goes down and comes back up
        PocketMotion.pop(bigName, 0.88f);

        history.addFirst(name + "  (" + event.getKeyCode() + "/" + event.getScanCode()
                + ") f=0x" + Integer.toHexString(event.getFlags()) + (viaService ? "  ⓐ" : ""));
        while (history.size() > 8) {
            history.removeLast();
        }
        StringBuilder lines = new StringBuilder();
        for (String line : history) {
            if (lines.length() > 0) {
                lines.append('\n');
            }
            lines.append(line);
        }
        log.setText(lines.toString());
    }
}
