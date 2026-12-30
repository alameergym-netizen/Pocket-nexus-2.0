package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A notice over the stream: a dark glass card at the top with a coloured sign, a title and,
 * if there is one, a second line. Dark enough to read over any game, never cut off: it wraps
 * onto more lines and stays inside the screen.
 */
public class StreamNotice extends LinearLayout {
    public static final int INFO = 0;
    public static final int SUCCESS = 1;
    public static final int WARN = 2;
    public static final int DANGER = 3;
    /** The sign is a battery, filled to the level (set with setBattery). */
    private static final int BATTERY = 4;
    /** The sign is an app's own icon (a phone notification, set with setNotification). */
    private static final int APP = 5;

    public static final int GREEN = 0xFF5BE38F;
    public static final int AMBER = 0xFFFFB55C;
    public static final int RED = 0xFFFF5A5F;

    private final float d;
    private final int accent;
    private final Sign sign;
    private final TextView title;
    private final TextView message;
    private final GradientDrawable bg;

    public StreamNotice(Context context) {
        super(context);
        d = getResources().getDisplayMetrics().density;
        accent = PocketTheme.accent(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(10), dp(9), dp(18), dp(9));
        setClickable(false);
        setFocusable(false);
        bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        setBackground(bg);
        setElevation(dp(10));

        sign = new Sign(context);
        addView(sign, new LayoutParams(dp(32), dp(32)));

        LinearLayout words = new LinearLayout(context);
        words.setOrientation(VERTICAL);
        LayoutParams wordsLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        wordsLp.setMarginStart(dp(11));
        addView(words, wordsLp);

        title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        title.setTextColor(0xFFFFFFFF);
        title.setTypeface(PocketFonts.semibold());
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(0, 1.1f);
        words.addView(title);

        message = new TextView(context);
        message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        message.setTextColor(0xC2FFFFFF);
        message.setMaxLines(3);
        message.setEllipsize(TextUtils.TruncateAt.END);
        message.setLineSpacing(0, 1.1f);
        message.setPadding(0, dp(1), 0, 0);
        words.addView(message);
        set("", null, INFO);
    }

    /** What it says: a title, an optional second line, and how it should look (INFO, SUCCESS...). */
    public void set(String titleText, String messageText, int kind) {
        title.setText(titleText);
        boolean second = messageText != null && !messageText.isEmpty();
        message.setText(second ? messageText : "");
        message.setVisibility(second ? VISIBLE : GONE);
        sign.kind = kind;
        style(colorOf(kind), kind);
    }

    /** A battery notice: the sign is a battery filled to the level, coloured by how low it is. */
    public void setBattery(String titleText, String messageText, int percent) {
        set(titleText, messageText, INFO);
        sign.kind = BATTERY;
        sign.level = Math.max(0, Math.min(100, percent));
        int color = batteryColor(percent);
        style(color, percent <= 10 ? DANGER : WARN);
    }

    /** A phone notification: the app's icon (round), who it is from and what it says. */
    public void setNotification(android.graphics.drawable.Drawable icon, String titleText, String messageText) {
        set(titleText, messageText, INFO);
        if (icon != null) {
            sign.kind = APP;
            sign.icon = icon;
            sign.invalidate();
        }
    }

    /** The battery's colour: amber at 15 %, orange at 10 %, red at 5 % and under. */
    public static int batteryColor(int percent) {
        return percent <= 5 ? RED : percent <= 10 ? 0xFFFF8A4C : AMBER;
    }

    private int colorOf(int kind) {
        switch (kind) {
            case SUCCESS:
                return GREEN;
            case WARN:
                return AMBER;
            case DANGER:
                return RED;
            default:
                // A white accent would vanish into the white title: a soft blue sign then
                return (accent & 0x00FFFFFF) == 0x00FFFFFF ? 0xFF7FB4FF : accent;
        }
    }

    private void style(int color, int kind) {
        sign.color = color;
        // Near-black glass so the words read over any game; a warning gets an edge in its colour
        bg.setColor(0xF2101114);
        bg.setStroke(Math.max(1, dp(1)), kind == WARN || kind == DANGER
                ? PocketTheme.withAlpha(color, 0x8C) : 0x2EFFFFFF);
        sign.invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // Never wider than the screen less a margin either side, nor too wide to read
        int screen = getResources().getDisplayMetrics().widthPixels;
        int given = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                ? screen : Math.min(screen, MeasureSpec.getSize(widthMeasureSpec));
        int max = Math.max(dp(160), Math.min(given - dp(40), dp(500)));
        super.onMeasure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), heightMeasureSpec);
    }

    private int dp(float v) {
        return Math.round(v * d);
    }

    /** The round sign at the start: i, a tick, !, or a battery. */
    private final class Sign extends View {
        int kind = INFO;
        int color = 0xFFFFFFFF;
        int level = 100;
        android.graphics.drawable.Drawable icon;
        private final android.graphics.Path clip = new android.graphics.Path();
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Sign(Context context) {
            super(context);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float cx = w / 2f;
            float cy = h / 2f;
            if (kind == APP && icon != null) {
                // The app's icon, cut round
                clip.reset();
                clip.addCircle(cx, cy, Math.min(w, h) / 2f, android.graphics.Path.Direction.CW);
                canvas.save();
                canvas.clipPath(clip);
                icon.setBounds(0, 0, (int) w, (int) h);
                icon.draw(canvas);
                canvas.restore();
                return;
            }
            fill.setColor(PocketTheme.withAlpha(color, 0x33));
            canvas.drawCircle(cx, cy, Math.min(w, h) / 2f, fill);
            stroke.setColor(color);
            stroke.setStrokeWidth(2f * d);
            fill.setColor(color);
            switch (kind) {
                case SUCCESS:
                    canvas.drawLine(cx - 5.5f * d, cy + 0.5f * d, cx - 1.5f * d, cy + 4.5f * d, stroke);
                    canvas.drawLine(cx - 1.5f * d, cy + 4.5f * d, cx + 6f * d, cy - 4f * d, stroke);
                    break;
                case WARN:
                case DANGER:
                    canvas.drawLine(cx, cy - 6f * d, cx, cy + 1.5f * d, stroke);
                    canvas.drawCircle(cx, cy + 5.5f * d, 1.3f * d, fill);
                    break;
                case BATTERY: {
                    float bw = 15f * d;
                    float bh = 9f * d;
                    stroke.setStrokeWidth(1.6f * d);
                    r.set(cx - bw / 2f - 1f * d, cy - bh / 2f, cx + bw / 2f - 1f * d, cy + bh / 2f);
                    canvas.drawRoundRect(r, 2f * d, 2f * d, stroke);
                    // The nub
                    canvas.drawRect(r.right + 0.8f * d, cy - 2f * d, r.right + 2.4f * d, cy + 2f * d, fill);
                    // Filled to the level (never quite empty, so there's something to see)
                    float inner = bw - 4f * d;
                    float filled = Math.max(1.5f * d, inner * level / 100f);
                    r.set(r.left + 2f * d, r.top + 2f * d, r.left + 2f * d + filled, r.bottom - 2f * d);
                    canvas.drawRoundRect(r, 1f * d, 1f * d, fill);
                    break;
                }
                default:
                    canvas.drawCircle(cx, cy - 5f * d, 1.3f * d, fill);
                    canvas.drawLine(cx, cy - 1f * d, cx, cy + 6f * d, stroke);
                    break;
            }
        }
    }
}
