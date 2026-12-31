package com.limelight.look;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;
import android.view.Window;

import com.limelight.pocket.ui.PocketFonts;
import com.limelight.pocket.ui.PocketTheme;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.robolectric.Shadows.shadowOf;

/**
 * Pictures of the app's screens, drawn by its own code, at the size of the Retroid Pocket 6: to
 * look a change of the design over before a build is handed out. Only does something when
 * POCKET_LOOK_DIR says where to put them (the "look" job of the build).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 33, application = Application.class, qualifiers = "w711dp-h400dp-land-432dpi")
public class LookShots {

    @Test
    public void aPictureOfEveryScreen() throws Exception {
        String where = System.getenv("POCKET_LOOK_DIR");
        Assume.assumeTrue("nowhere to put pictures", where != null && !where.isEmpty());
        File dir = new File(where);
        dir.mkdirs();
        // Drawn the way the device's GPU path does it (blur, shadows), not by the simple canvas
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware");
        Application app = RuntimeEnvironment.getApplication();
        PocketFonts.init(app); // (what the app does when it starts)
        Scenes.explain = true;
        Scenes.giveArt(app);
        List<Scenes.Scene> all = new ArrayList<>(Scenes.games());
        all.addAll(Scenes.library());
        all.addAll(Scenes.screens());
        all.addAll(Scenes.overlays());
        for (Scenes.Scene scene : all) {
            shoot(app, dir, scene, "");
        }
        // A few of them in other themes
        for (int theme : new int[]{2, 5, 8, 13, 20, 30}) {
            if (theme < PocketTheme.THEMES.length) {
                PocketTheme.applyTheme(app, theme);
                shoot(app, dir, Scenes.games().get(0), "_theme" + theme);
                shoot(app, dir, Scenes.overlays().get(0), "_theme" + theme);
                shoot(app, dir, Scenes.overlays().get(2), "_theme" + theme); // (the keyboard)
            }
        }
        try (PrintWriter out = new PrintWriter(new File(dir, "nothing_in_focus.txt"))) {
            out.println(UNFOCUSED);
        }
    }

    /** The screens that opened with nothing in focus (some are only looked at). */
    private static final List<String> UNFOCUSED = new ArrayList<>();

    private static void shoot(Application app, File dir, Scenes.Scene scene, String more) throws Exception {
        Scenes.Kit kit = new Scenes.Kit(app);
        String name = scene.name + more;
        try {
            Window w = scene.open(kit);
            if (Scenes.focusOf(w) == null) {
                UNFOCUSED.add(name);
            }
            if (DRAWN_TO_MOVE.contains(scene.name)) {
                settle(kit, w.getDecorView());
            }
            try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
                picture(w).compress(Bitmap.CompressFormat.PNG, 100, out);
            }
        } catch (Throwable t) {
            // The others still get theirs
            try (PrintWriter out = new PrintWriter(new File(dir, name + ".txt"))) {
                t.printStackTrace(out);
            }
        } finally {
            kit.close();
        }
    }

    /** What only moves on while it is being drawn (its springs step with every frame). */
    private static final List<String> DRAWN_TO_MOVE = Arrays.asList("stream_menu", "radial", "keyboard",
            "keyboard_arabic", "keyboard_first", "keyboard_clips", "keyboard_emoji", "keyboard_held", "keyboard_symbols",
            "notice", "resume", "radial_editor", "button_test");

    /** A few small frames, so it is where it comes to rest. */
    private static void settle(Scenes.Kit kit, View all) {
        Bitmap small = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(small);
        c.scale(320f / Math.max(1, all.getWidth()), 180f / Math.max(1, all.getHeight()));
        for (int i = 0; i < 24; i++) {
            try {
                all.draw(c);
            } catch (RuntimeException e) {
                return; // (a picture kept on the GPU can't be drawn here)
            }
            kit.run(16);
        }
    }

    private static Bitmap picture(Window w) {
        View all = w.getDecorView();
        Bitmap b = Bitmap.createBitmap(Math.max(1, all.getWidth()), Math.max(1, all.getHeight()), Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(w, b, result -> { }, new Handler(Looper.getMainLooper()));
            shadowOf(Looper.getMainLooper()).idle();
        } catch (RuntimeException e) {
            all.draw(new Canvas(b));
        }
        return b;
    }
}
