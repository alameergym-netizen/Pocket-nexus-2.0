package com.limelight.pocket;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.R;
import com.limelight.nvstream.input.ControllerPacket;
import com.limelight.pocket.ui.ConsoleScreen;
import com.limelight.pocket.ui.IconTile;
import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketMotion;

/**
 * Records a macro: after a short count-down, the controller buttons you press (with their timing)
 * are kept, up to ten seconds. Holding START finishes early (that press isn't part of it). Then
 * A keeps it, X records again, B leaves it as it was. It plays back on the PC from M1 / M2, a
 * double press or hold, or a radial slot set to "Macro N".
 */
public class MacroRecordActivity extends ConsoleActivity {

    public static final String EXTRA_SLOT = "pocket_macro_slot";
    private static final long FINISH_HOLD_MS = 1200;

    private static final int STATE_COUNTDOWN = 0;
    private static final int STATE_RECORDING = 1;
    private static final int STATE_DONE = 2;

    private final Handler main = new Handler(Looper.getMainLooper());
    private int slot;
    private int state;
    private long startedAt;
    private int held;
    private int hatFlags;
    private Macro.Builder builder;
    private Macro result;
    private long startDownAt = -1;
    private int heldBeforeStart;

    private IconTile icon;
    private TextView big;
    private TextView sub;
    private ProgressBar progress;
    private LinearLayout hintBar;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (state != STATE_RECORDING) {
                return;
            }
            long t = SystemClock.uptimeMillis() - startedAt;
            progress.setProgress((int) Math.min(Macro.MAX_MS, t));
            if (startDownAt >= 0 && SystemClock.uptimeMillis() - startDownAt >= FINISH_HOLD_MS) {
                finishRecording(true);
                return;
            }
            if (t >= Macro.MAX_MS || builder.isFull()) {
                finishRecording(false);
                return;
            }
            main.postDelayed(this, 50);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        slot = Math.max(0, Math.min(ButtonActions.MACRO_SLOTS - 1, getIntent().getIntExtra(EXTRA_SLOT, 0)));

        ConsoleScreen screen = ConsoleScreen.stage(this);
        LinearLayout card = screen.panel(34, 24);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        screen.main.addView(card, new FrameLayout.LayoutParams(dp(540), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        icon = new IconTile(this, screen.skin, "RECORD", true);
        card.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = screen.caption(getString(R.string.pocket_macro_recording, slot + 1));
        title.setPadding(0, dp(12), 0, 0);
        title.setGravity(Gravity.CENTER);
        card.addView(title);

        big = screen.text(32, 0xFFFFFFFF, PocketFonts.display());
        big.setLetterSpacing(-0.02f);
        big.setPadding(0, dp(4), 0, dp(6));
        big.setGravity(Gravity.CENTER);
        big.setMaxLines(2);
        card.addView(big);

        sub = screen.text(12.5f, screen.skin.soft, null);
        sub.setGravity(Gravity.CENTER);
        sub.setMaxLines(4);
        card.addView(sub);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(Macro.MAX_MS);
        android.graphics.drawable.LayerDrawable track = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{screen.skin.wellFace(this, 3),
                        new android.graphics.drawable.ClipDrawable(screen.skin.accentFace(this, 3), Gravity.START,
                                android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        track.setId(0, android.R.id.background);
        track.setId(1, android.R.id.progress);
        progress.setProgressDrawable(track);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        plp.topMargin = dp(20);
        card.addView(progress, plp);

        hintBar = ConsoleScreen.hintBar(this);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        hlp.setMargins(0, 0, dp(26), dp(10));
        screen.main.addView(hintBar, hlp);

        setContentView(screen.root);
        startCountdown();
    }

    @Override
    protected boolean allowsAutoResume() {
        return false;
    }

    @Override
    protected void onPause() {
        super.onPause();
        main.removeCallbacksAndMessages(null);
        if (state != STATE_DONE) {
            // Left mid-way: nothing is kept
            finish();
        }
    }

    // ---- Steps --------------------------------------------------------------------------------

    private void startCountdown() {
        state = STATE_COUNTDOWN;
        held = 0;
        hatFlags = 0;
        startDownAt = -1;
        result = null;
        progress.setProgress(0);
        sub.setText(R.string.pocket_macro_how);
        fillHintBar(this, hintBar, hintB(this, R.string.pocket_hint_cancel));
        for (int i = 3; i >= 1; i--) {
            final int n = i;
            main.postDelayed(() -> {
                big.setText(String.valueOf(n));
                PocketMotion.pop(big, 0.82f);
                PocketSounds.play(this, PocketSounds.NAV);
            }, (3 - i) * 700L);
        }
        main.postDelayed(this::startRecording, 2100);
    }

    private void startRecording() {
        state = STATE_RECORDING;
        builder = new Macro.Builder();
        startedAt = SystemClock.uptimeMillis();
        big.setText(R.string.pocket_macro_go);
        PocketSounds.play(this, PocketSounds.SELECT);
        sub.setText(R.string.pocket_macro_finish_how);
        main.post(tick);
    }

    private void record(int flags) {
        if (state != STATE_RECORDING) {
            return;
        }
        builder.state(flags, (int) (SystemClock.uptimeMillis() - startedAt));
        String names = Macro.describeFlags(flags);
        big.setText(names.isEmpty() ? "·" : names);
        if (!names.isEmpty()) {
            PocketMotion.pop(icon, 0.86f);
        }
    }

    private void finishRecording(boolean byStart) {
        state = STATE_DONE;
        main.removeCallbacks(tick);
        if (byStart && startDownAt >= 0) {
            // The press that finished it isn't part of it: back to what was held before it
            builder.state(heldBeforeStart, (int) (startDownAt - startedAt));
        }
        startDownAt = -1;
        result = builder.build();
        PocketSounds.play(this, PocketSounds.TOGGLE_ON);
        if (result.isEmpty()) {
            big.setText(R.string.pocket_macro_nothing);
            sub.setText(R.string.pocket_macro_nothing_sub);
            fillHintBar(this, hintBar, hintX(this, R.string.pocket_macro_again), hintB(this, R.string.pocket_hint_back));
        }
        else {
            big.setText(R.string.pocket_macro_done);
            sub.setText(result.describe());
            fillHintBar(this, hintBar, hintA(this, R.string.pocket_macro_keep),
                    hintX(this, R.string.pocket_macro_again), hintB(this, R.string.pocket_hint_cancel));
        }
    }

    // ---- Buttons ------------------------------------------------------------------------------

    private static int flagFor(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_A: return ControllerPacket.A_FLAG;
            case KeyEvent.KEYCODE_BUTTON_B: return ControllerPacket.B_FLAG;
            case KeyEvent.KEYCODE_BUTTON_X: return ControllerPacket.X_FLAG;
            case KeyEvent.KEYCODE_BUTTON_Y: return ControllerPacket.Y_FLAG;
            case KeyEvent.KEYCODE_BUTTON_L1: return ControllerPacket.LB_FLAG;
            case KeyEvent.KEYCODE_BUTTON_R1: return ControllerPacket.RB_FLAG;
            case KeyEvent.KEYCODE_BUTTON_THUMBL: return ControllerPacket.LS_CLK_FLAG;
            case KeyEvent.KEYCODE_BUTTON_THUMBR: return ControllerPacket.RS_CLK_FLAG;
            case KeyEvent.KEYCODE_BUTTON_SELECT: return ControllerPacket.BACK_FLAG;
            case KeyEvent.KEYCODE_BUTTON_START: return ControllerPacket.PLAY_FLAG;
            case KeyEvent.KEYCODE_BUTTON_MODE: return ControllerPacket.SPECIAL_BUTTON_FLAG;
            case KeyEvent.KEYCODE_DPAD_UP: return ControllerPacket.UP_FLAG;
            case KeyEvent.KEYCODE_DPAD_DOWN: return ControllerPacket.DOWN_FLAG;
            case KeyEvent.KEYCODE_DPAD_LEFT: return ControllerPacket.LEFT_FLAG;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return ControllerPacket.RIGHT_FLAG;
            default: return 0;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean up = event.getAction() == KeyEvent.ACTION_UP;
        if (key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN) {
            return super.dispatchKeyEvent(event);
        }
        switch (state) {
            case STATE_RECORDING: {
                int flag = flagFor(key);
                if (flag == 0) {
                    return true;
                }
                if (down && event.getRepeatCount() == 0) {
                    if (key == KeyEvent.KEYCODE_BUTTON_START) {
                        startDownAt = SystemClock.uptimeMillis();
                        heldBeforeStart = held | hatFlags;
                    }
                    held |= flag;
                    record(held | hatFlags);
                }
                else if (up) {
                    if (key == KeyEvent.KEYCODE_BUTTON_START) {
                        startDownAt = -1;
                    }
                    held &= ~flag;
                    record(held | hatFlags);
                }
                return true;
            }
            case STATE_DONE:
                if (up) {
                    if (key == KeyEvent.KEYCODE_BUTTON_A && result != null && !result.isEmpty()) {
                        ButtonActions.setMacro(this, slot, result);
                        Toast.makeText(this, getString(R.string.pocket_macro_saved, slot + 1), Toast.LENGTH_SHORT).show();
                        PocketSounds.play(this, PocketSounds.SELECT);
                        finish();
                    }
                    else if (key == KeyEvent.KEYCODE_BUTTON_X) {
                        startCountdown();
                    }
                    else if (key == KeyEvent.KEYCODE_BUTTON_B || key == KeyEvent.KEYCODE_BACK) {
                        PocketSounds.play(this, PocketSounds.BACK);
                        finish();
                    }
                }
                return true;
            default:
                // Count-down: B leaves
                if (up && (key == KeyEvent.KEYCODE_BUTTON_B || key == KeyEvent.KEYCODE_BACK)) {
                    PocketSounds.play(this, PocketSounds.BACK);
                    finish();
                }
                return true;
        }
    }

    /** D-pads that report as a hat (axes) instead of keys. */
    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (state == STATE_RECORDING && (event.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
            float x = event.getAxisValue(MotionEvent.AXIS_HAT_X);
            float y = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
            int hat = 0;
            if (x < -0.5f) {
                hat |= ControllerPacket.LEFT_FLAG;
            }
            else if (x > 0.5f) {
                hat |= ControllerPacket.RIGHT_FLAG;
            }
            if (y < -0.5f) {
                hat |= ControllerPacket.UP_FLAG;
            }
            else if (y > 0.5f) {
                hat |= ControllerPacket.DOWN_FLAG;
            }
            if (hat != hatFlags) {
                hatFlags = hat;
                record(held | hatFlags);
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @Override
    protected void onMenuButton() {
        // START is a button of the macro here
    }

    @Override
    protected void playEntrance() {
    }

    @Override
    protected void playEntrance(boolean fromBoot) {
    }
}
