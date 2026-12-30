package com.limelight.pocket;

import android.app.Activity;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.utils.ServerHelper;

/**
 * A game on the handheld's own home screen (the launcher: Cocoon, or Android's own): one tap
 * there and it streams, the way the library's A does.
 */
public final class HomeShortcut {

    private HomeShortcut() {
    }

    /** Asks the home screen to take the game; false when it doesn't take shortcuts. */
    public static boolean add(Activity a, ComputerDetails pc, NvApp app, Bitmap art) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || pc == null || app == null || pc.uuid == null) {
            return false;
        }
        try {
            ShortcutManager sm = a.getSystemService(ShortcutManager.class);
            if (sm == null || !sm.isRequestPinShortcutSupported()) {
                return false;
            }
            Bitmap square = art != null ? square(art, 256) : null;
            Icon icon = square != null ? Icon.createWithBitmap(square) : Icon.createWithResource(a, R.mipmap.ic_pc_scut);
            String name = app.getAppName();
            // The same id as the library's own shortcuts (so a game gone from the PC greys it out)
            ShortcutInfo info = new ShortcutInfo.Builder(a, pc.uuid + app.getAppId())
                    .setIntent(ServerHelper.createAppShortcutIntent(a, pc, app))
                    .setShortLabel(name)
                    .setLongLabel(pc.name != null && !pc.name.isEmpty() ? name + " (" + pc.name + ")" : name)
                    .setIcon(icon)
                    .build();
            return sm.requestPinShortcut(info, null);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** A square from the middle of the art (a cover's upper part, where its title is). */
    static Bitmap square(Bitmap src, int size) {
        try {
            if (src.isRecycled()) {
                return null;
            }
            Bitmap soft = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && src.getConfig() == Bitmap.Config.HARDWARE
                    ? src.copy(Bitmap.Config.ARGB_8888, false) : src;
            if (soft == null) {
                return null;
            }
            int w = soft.getWidth();
            int h = soft.getHeight();
            int s = Math.min(w, h);
            int x = (w - s) / 2;
            int y = h > w ? (h - s) / 4 : (h - s) / 2;
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            new Canvas(out).drawBitmap(soft, new Rect(x, y, x + s, y + s), new Rect(0, 0, size, size),
                    new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
            return out;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The first picture shown in a card (its cover), else null. */
    public static Bitmap artIn(View v) {
        if (v instanceof ImageView) {
            Drawable dr = ((ImageView) v).getDrawable();
            if (dr instanceof BitmapDrawable && ((BitmapDrawable) dr).getBitmap() != null) {
                return ((BitmapDrawable) dr).getBitmap();
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                Bitmap b = artIn(g.getChildAt(i));
                if (b != null) {
                    return b;
                }
            }
        }
        return null;
    }
}
