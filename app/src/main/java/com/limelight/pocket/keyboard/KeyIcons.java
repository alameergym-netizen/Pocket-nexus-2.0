package com.limelight.pocket.keyboard;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** The signs on the keys that aren't letters, drawn as lines (s: how large, in pixels). */
final class KeyIcons {
    private final float d;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();

    KeyIcons(float density) {
        d = density;
    }

    private void line(int color, float width) {
        paint.setColor(color);
        paint.setStrokeWidth(width * d);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStyle(Paint.Style.STROKE);
    }

    void shift(Canvas c, float cx, float cy, float s, int color, boolean filled, boolean stays) {
        line(color, 1.7f);
        if (filled) {
            paint.setStyle(Paint.Style.FILL_AND_STROKE);
        }
        float h = s / 2f;
        path.reset();
        path.moveTo(cx, cy - h);
        path.lineTo(cx + h, cy);
        path.lineTo(cx + h * 0.45f, cy);
        path.lineTo(cx + h * 0.45f, cy + h * 0.72f);
        path.lineTo(cx - h * 0.45f, cy + h * 0.72f);
        path.lineTo(cx - h * 0.45f, cy);
        path.lineTo(cx - h, cy);
        path.close();
        c.drawPath(path, paint);
        if (stays) {
            line(color, 1.8f);
            c.drawLine(cx - h * 0.55f, cy + h * 1.2f, cx + h * 0.55f, cy + h * 1.2f, paint);
        }
    }

    void delete(Canvas c, float cx, float cy, float s, int color) {
        line(color, 1.7f);
        float h = s / 2f;
        path.reset();
        path.moveTo(cx - h * 1.25f, cy);
        path.lineTo(cx - h * 0.5f, cy - h * 0.78f);
        path.lineTo(cx + h * 1.15f, cy - h * 0.78f);
        path.lineTo(cx + h * 1.15f, cy + h * 0.78f);
        path.lineTo(cx - h * 0.5f, cy + h * 0.78f);
        path.close();
        c.drawPath(path, paint);
        c.drawLine(cx - h * 0.02f, cy - h * 0.32f, cx + h * 0.62f, cy + h * 0.32f, paint);
        c.drawLine(cx + h * 0.62f, cy - h * 0.32f, cx - h * 0.02f, cy + h * 0.32f, paint);
    }

    void enter(Canvas c, float cx, float cy, float s, int color) {
        line(color, 1.8f);
        float h = s / 2f;
        path.reset();
        path.moveTo(cx + h, cy - h * 0.8f);
        path.lineTo(cx + h, cy + h * 0.2f);
        path.lineTo(cx - h, cy + h * 0.2f);
        path.moveTo(cx - h * 0.45f, cy - h * 0.35f);
        path.lineTo(cx - h, cy + h * 0.2f);
        path.lineTo(cx - h * 0.45f, cy + h * 0.75f);
        c.drawPath(path, paint);
    }

    void chevron(Canvas c, float cx, float cy, float s, int color, int way) {
        line(color, 2f);
        float h = s / 2f;
        path.reset();
        path.moveTo(cx - way * h * 0.4f, cy - h);
        path.lineTo(cx + way * h * 0.4f, cy);
        path.lineTo(cx - way * h * 0.4f, cy + h);
        c.drawPath(path, paint);
    }

    /** A round face. */
    void smiley(Canvas c, float cx, float cy, float s, int color) {
        line(color, 1.6f);
        float h = s / 2f;
        c.drawCircle(cx, cy, h, paint);
        box.set(cx - h * 0.55f, cy - h * 0.5f, cx + h * 0.55f, cy + h * 0.6f);
        c.drawArc(box, 25, 130, false, paint);
        paint.setStyle(Paint.Style.FILL);
        c.drawCircle(cx - h * 0.35f, cy - h * 0.25f, h * 0.15f, paint);
        c.drawCircle(cx + h * 0.35f, cy - h * 0.25f, h * 0.15f, paint);
    }

    /** The language: a globe. */
    void globe(Canvas c, float cx, float cy, float s, int color) {
        line(color, 1.4f);
        float h = s / 2f;
        c.drawCircle(cx, cy, h, paint);
        c.drawLine(cx - h, cy, cx + h, cy, paint);
        box.set(cx - h * 0.45f, cy - h, cx + h * 0.45f, cy + h);
        c.drawOval(box, paint);
    }

    /** What was copied: a board with a clip. */
    void clipboard(Canvas c, float cx, float cy, float s, int color) {
        line(color, 1.6f);
        float h = s / 2f;
        box.set(cx - h * 0.78f, cy - h * 0.8f, cx + h * 0.78f, cy + h);
        c.drawRoundRect(box, h * 0.24f, h * 0.24f, paint);
        c.drawLine(cx - h * 0.36f, cy + h * 0.1f, cx + h * 0.36f, cy + h * 0.1f, paint);
        c.drawLine(cx - h * 0.36f, cy + h * 0.5f, cx + h * 0.14f, cy + h * 0.5f, paint);
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        box.set(cx - h * 0.3f, cy - h * 1.02f, cx + h * 0.3f, cy - h * 0.6f);
        c.drawRoundRect(box, h * 0.14f, h * 0.14f, paint);
    }

    /** Kept: a pin. */
    void pin(Canvas c, float cx, float cy, float s, int color) {
        line(color, 1.3f);
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        float h = s / 2f;
        path.reset();
        path.moveTo(cx - h * 0.42f, cy - h);
        path.lineTo(cx + h * 0.42f, cy - h);
        path.lineTo(cx + h * 0.3f, cy - h * 0.15f);
        path.lineTo(cx + h * 0.66f, cy + h * 0.28f);
        path.lineTo(cx - h * 0.66f, cy + h * 0.28f);
        path.lineTo(cx - h * 0.3f, cy - h * 0.15f);
        path.close();
        c.drawPath(path, paint);
        c.drawLine(cx, cy + h * 0.28f, cx, cy + h, paint);
    }

    /** Away with it. */
    void cross(Canvas c, float cx, float cy, float s, int color) {
        line(color, 1.5f);
        float h = s / 2f;
        c.drawLine(cx - h, cy - h, cx + h, cy + h, paint);
        c.drawLine(cx + h, cy - h, cx - h, cy + h, paint);
    }
}
