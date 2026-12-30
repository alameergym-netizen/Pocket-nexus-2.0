package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.LruCache;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Cover art for apps that only have a plain grey placeholder (Desktop, Steam Big Picture, tools):
 * a deep two-tone gradient (its hue chosen from the name, so each app keeps its own colour), a
 * soft light in one corner, a clean glyph and the name. 2:3, like real covers.
 */
public final class PlaceholderArt {

    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(24);

    private PlaceholderArt() {
    }

    private static String kind(String n) {
        if (n.contains("desktop") || n.contains("bureau") || n.contains("escritorio")) {
            return "desktop";
        }
        if (n.contains("big picture") || n.contains("steam") || n.contains("playnite")
                || n.contains("launcher") || n.contains("xbox")) {
            return "gamepad";
        }
        return "letter";
    }

    /** The one for a game's card, in the shape this screen's cards have. */
    public static Bitmap forCard(Context c, String name) {
        return forCard(LibraryLayout.card(c), name);
    }

    public static Bitmap forCard(LibraryLayout.Card card, String name) {
        return render(name, 300, Math.round(300 * card.height / card.width), card.named);
    }

    private static final Map<Bitmap, Boolean> MADE = Collections.synchronizedMap(new WeakHashMap<Bitmap, Boolean>());

    /** Made here: it stands in for a cover that hasn't been found (yet). */
    public static boolean isMade(Bitmap bitmap) {
        return bitmap != null && MADE.containsKey(bitmap);
    }

    /** The same picture in another bitmap (moved to the GPU). */
    static void alsoMade(Bitmap copy) {
        MADE.put(copy, Boolean.TRUE);
    }

    /** A cover, 2:3. */
    public static Bitmap render(String name, int width) {
        return render(name, width, Math.round(width * 1.5f), true);
    }

    /** Any card's shape. named: with the name on it (a small square has none: it stands beside it). */
    public static Bitmap render(String name, int width, int height, boolean named) {
        return render(name, width, height, named, named ? 0.40f : 0.5f, named ? 0.36f : 0.5f);
    }

    /** A picture to put its name over: just its colours, and its sign this far down (0..1). */
    public static Bitmap scene(String name, int width, int height, float down) {
        return render(name, width, height, false, down, 0.36f);
    }

    /** down: where the middle of its sign is (0..1), size: how big the sign is. */
    private static Bitmap render(String name, int width, int height, boolean named, float down, float size) {
        String label = name == null || name.trim().isEmpty() ? "?" : name.trim();
        String key = label + "@" + width + "x" + height + (named ? "" : "-") + down;
        synchronized (CACHE) {
            Bitmap hit = CACHE.get(key);
            if (hit != null && !hit.isRecycled()) {
                return hit;
            }
        }
        int w = width;
        int h = Math.max(1, height);
        // What the glyph is measured by: the width of a cover, less of it the lower the card is
        float u = Math.min(w, h * 0.82f);
        Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bitmap);
        String n = label.toLowerCase(Locale.ROOT);
        String kind = kind(n);

        // A hue of its own (Desktop gets a calm steel blue)
        float hue = "desktop".equals(kind) ? 214f : ((label.hashCode() & 0x7fffffff) % 360);
        int top = Color.HSVToColor(new float[]{hue, 0.55f, 0.36f});
        int bottom = Color.HSVToColor(new float[]{(hue + 24f) % 360f, 0.70f, 0.11f});
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w * 0.35f, h, top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        // Soft light from the top right
        p.setShader(new RadialGradient(w * 0.85f, h * 0.08f, w * 0.9f,
                new int[]{0x38FFFFFF, 0x0DFFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        // The glyph
        float cx = w / 2f;
        float cy = h * down;
        float s = u * size;
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0xF2FFFFFF);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(u * 0.028f);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        if ("desktop".equals(kind)) {
            RectF screen = new RectF(cx - s * 0.62f, cy - s * 0.42f, cx + s * 0.62f, cy + s * 0.34f);
            c.drawRoundRect(screen, s * 0.08f, s * 0.08f, line);
            c.drawLine(cx, cy + s * 0.34f, cx, cy + s * 0.52f, line);
            c.drawLine(cx - s * 0.28f, cy + s * 0.54f, cx + s * 0.28f, cy + s * 0.54f, line);
        }
        else if ("gamepad".equals(kind)) {
            RectF body = new RectF(cx - s * 0.66f, cy - s * 0.30f, cx + s * 0.66f, cy + s * 0.34f);
            c.drawRoundRect(body, s * 0.30f, s * 0.30f, line);
            c.drawLine(cx - s * 0.40f, cy + s * 0.02f, cx - s * 0.16f, cy + s * 0.02f, line);
            c.drawLine(cx - s * 0.28f, cy - s * 0.10f, cx - s * 0.28f, cy + s * 0.14f, line);
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(0xF2FFFFFF);
            c.drawCircle(cx + s * 0.26f, cy - s * 0.04f, s * 0.05f, dot);
            c.drawCircle(cx + s * 0.40f, cy + s * 0.08f, s * 0.05f, dot);
        }
        else {
            TextPaint big = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            big.setColor(0xF2FFFFFF);
            big.setTypeface(com.limelight.pocket.ui.PocketFonts.regular());
            big.setTextSize(u * size * (named ? 1.17f : 1.2f));
            big.setTextAlign(Paint.Align.CENTER);
            String letter = label.substring(0, 1).toUpperCase(Locale.ROOT);
            c.drawText(letter, cx, cy - (big.descent() + big.ascent()) / 2f, big);
        }

        // The name
        if (named) {
            TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            text.setColor(0xFFFFFFFF);
            text.setTypeface(com.limelight.pocket.ui.PocketFonts.medium());
            text.setTextSize((w + u) / 2f * 0.088f);
            text.setTextAlign(Paint.Align.CENTER);
            CharSequence fitted = TextUtils.ellipsize(label, text, w * 0.84f, TextUtils.TruncateAt.END);
            c.drawText(fitted, 0, fitted.length(), cx, h * 0.80f, text);
            Paint rule = new Paint(Paint.ANTI_ALIAS_FLAG);
            rule.setColor(0x66FFFFFF);
            c.drawRoundRect(new RectF(cx - u * 0.06f, h * 0.84f, cx + u * 0.06f, h * 0.84f + u * 0.012f),
                    u * 0.01f, u * 0.01f, rule);
        }

        MADE.put(bitmap, Boolean.TRUE);
        synchronized (CACHE) {
            CACHE.put(key, bitmap);
        }
        return bitmap;
    }
}
