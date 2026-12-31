package com.limelight.look;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;
import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.AppView;
import com.limelight.PcView;
import com.limelight.R;
import com.limelight.computers.ComputerManagerListener;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager;
import com.limelight.pocket.ArtPickerActivity;
import com.limelight.pocket.ButtonTestActivity;
import com.limelight.pocket.ConsoleActivity;
import com.limelight.pocket.MacroRecordActivity;
import com.limelight.pocket.OnboardingActivity;
import com.limelight.pocket.PlayStatsActivity;
import com.limelight.pocket.PocketAction;
import com.limelight.pocket.PocketArt;
import com.limelight.pocket.PocketMusic;
import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.QuickSettingsActivity;
import com.limelight.pocket.RadialEditorActivity;
import com.limelight.pocket.ThemesActivity;
import com.limelight.pocket.keyboard.KeyboardScenes;
import com.limelight.pocket.keyboard.KeyboardSizeActivity;
import com.limelight.pocket.keyboard.KeyboardView;
import com.limelight.pocket.mouse.AndroidMouseService;
import com.limelight.pocket.mouse.MouseLayer;
import com.limelight.pocket.mouse.MouseShortcut;
import com.limelight.pocket.pclib.PcGame;
import com.limelight.pocket.pclib.PcLibrary;
import com.limelight.pocket.pclib.PcLibraryActivity;
import com.limelight.pocket.ui.BootOverlay;
import com.limelight.pocket.ui.CarouselAdapter;
import com.limelight.pocket.ui.LaunchOverlay;
import com.limelight.pocket.ui.LibraryLayout;
import com.limelight.pocket.ui.PerfGraphView;
import com.limelight.pocket.ui.PocketUi;
import com.limelight.pocket.ui.RadialMenuView;
import com.limelight.pocket.ui.ResumeOverlay;
import com.limelight.pocket.ui.StreamMenuView;
import com.limelight.pocket.ui.StreamNotice;
import com.limelight.pocket.ui.TextPrompt;
import com.limelight.utils.CacheHelper;

import org.mockito.Mockito;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowDialog;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import static org.robolectric.Shadows.shadowOf;

/**
 * The app's screens and overlays, opened with made-up data: ScreensOpenTest checks that each one
 * opens and draws, and LookShots makes pictures of them, to look the design over without a device.
 */
public final class Scenes {

    static final String PC = "11111111-2222-3333-4444-555555555555";
    private static final String GAME = "Neon Harbor";

    /** Opens something; what is looked at is its window. */
    public interface Opener {
        Window open(Kit kit) throws Exception;
    }

    public static final class Scene {
        public final String name;
        /** Its animations run (the rest is looked at settled). */
        public final boolean moving;
        /** How long it runs before it is looked at (ms). */
        public final long after;
        private final Opener opener;

        Scene(String name, boolean moving, long after, Opener opener) {
            this.name = name;
            this.moving = moving;
            this.after = after;
            this.opener = opener;
        }

        /** Opens it and lets it run for its time. */
        public Window open(Kit kit) throws Exception {
            return open(kit, moving);
        }

        public Window open(Kit kit, boolean animations) throws Exception {
            prefs(kit.app, animations);
            Window w = opener.open(kit);
            kit.run(after);
            return w;
        }
    }

    /** The screens a scene opened (closed again when it is over). */
    public static final class Kit {
        public final Application app;
        private static final long STEP_MS = 32;
        private final List<ActivityController<?>> open = new ArrayList<>();

        public Kit(Application app) {
            this.app = app;
            // One frame every 16 ms of the clock: animations that never end don't hold the test up
            ShadowChoreographer.setPaused(true);
            ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
            // Held in the hands, with buttons: the focus shows
            InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
            // Made-up games have nothing to ask the internet for (this PC itself is still reached)
            for (String scheme : new String[]{"http", "https"}) {
                System.setProperty(scheme + ".proxyHost", "127.0.0.1");
                System.setProperty(scheme + ".proxyPort", "9");
            }
        }

        <T extends Activity> T start(Class<T> type, Intent intent) {
            ActivityController<T> c = intent != null ? Robolectric.buildActivity(type, intent) : Robolectric.buildActivity(type);
            open.add(c);
            c.setup();
            run(64);
            return c.get();
        }

        /** Lets the time pass in small steps: what moves is drawn all the way, as on a device. */
        public void run(long ms) {
            for (long t = 0; t < ms; t += STEP_MS) {
                shadowOf(Looper.getMainLooper()).idleFor(Math.min(STEP_MS, ms - t), TimeUnit.MILLISECONDS);
            }
        }

        /** Runs until something another thread is doing is there (three seconds at the most). */
        void await(Callable<Boolean> there) throws Exception {
            for (int i = 0; i < 150 && !there.call(); i++) {
                Thread.sleep(20);
                run(16);
            }
        }

        public void close() {
            // (a window left open would go on being drawn after its screen is gone)
            for (Dialog d : new ArrayList<>(ShadowDialog.getShownDialogs())) {
                try {
                    if (d.isShowing()) {
                        d.dismiss();
                    }
                } catch (RuntimeException ignored) {
                }
            }
            for (int i = open.size() - 1; i >= 0; i--) {
                try {
                    open.get(i).pause().stop().destroy();
                } catch (RuntimeException ignored) {
                }
            }
            open.clear();
            run(32);
            for (String scheme : new String[]{"http", "https"}) {
                System.clearProperty(scheme + ".proxyHost");
                System.clearProperty(scheme + ".proxyPort");
            }
        }
    }

    private Scenes() {
    }

    /** Set by the picture maker: a scene that didn't get where it was going says why. */
    static boolean explain;

    /** What has the focus (Robolectric's Activity.getCurrentFocus() only knows what a test told it). */
    static View focusOf(Window w) {
        return w.getDecorView().findFocus();
    }

    private static void prefs(Context c, boolean animations) {
        PocketPrefs.prefs(c).edit()
                .putBoolean(PocketPrefs.KEY_FIRST_RUN_DONE, true)
                .putBoolean(PocketPrefs.KEY_ONBOARDING_PENDING, false)
                .putInt("pocket_defaults_version", 4)
                .putBoolean(PocketPrefs.KEY_ANIMATIONS, animations)
                .putBoolean(PocketPrefs.KEY_INTRO, false)
                .putBoolean(PocketPrefs.KEY_UI_SOUNDS, false)
                // (nothing plays it here: it would be made as fast as it can)
                .putString(PocketMusic.KEY_MODE, PocketMusic.MODE_OFF)
                .putBoolean(PocketPrefs.KEY_HAPTICS, false).commit();
    }

    /** What opens without the network, a service or a file: the same on every run. */
    public static List<Scene> screens() {
        List<Scene> s = new ArrayList<>();
        s.add(new Scene("themes", false, 600, kit -> kit.start(ThemesActivity.class, null).getWindow()));
        s.add(new Scene("themes_other", false, 700, kit -> {
            Activity a = kit.start(ThemesActivity.class, null);
            View first = focusOf(a.getWindow());
            for (int i = 0; i < 4; i++) {
                View on = focusOf(a.getWindow());
                View next = on != null ? on.focusSearch(View.FOCUS_RIGHT) : null;
                if (next != null) {
                    next.requestFocus();
                }
                kit.run(64);
            }
            if (explain && (first == null || focusOf(a.getWindow()) == first)) {
                throw new IllegalStateException("The focus stayed on " + first);
            }
            return a.getWindow();
        }));
        s.add(new Scene("settings_picture", false, 400, kit -> settings(kit, 0)));
        s.add(new Scene("settings_buttons", false, 400, kit -> settings(kit, 3)));
        s.add(new Scene("settings_keys", false, 400, kit -> settings(kit, 4)));
        s.add(new Scene("settings_look", false, 400, kit -> settings(kit, 6)));
        s.add(new Scene("settings_mouse", false, 400, kit -> mouseButtons(kit, false)));
        s.add(new Scene("settings_mouse_pick", false, 500, kit -> mouseButtons(kit, true)));
        s.add(new Scene("setup", false, 600, kit -> kit.start(OnboardingActivity.class,
                new Intent(kit.app, OnboardingActivity.class).putExtra(OnboardingActivity.EXTRA_RERUN, true)).getWindow()));
        s.add(new Scene("your_play", false, 400, kit -> {
            playedLately(kit.app);
            return kit.start(PlayStatsActivity.class, null).getWindow();
        }));
        s.add(new Scene("button_test", false, 400, kit -> {
            Activity a = kit.start(ButtonTestActivity.class, null);
            for (int key : new int[]{KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_X}) {
                a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
                a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
            }
            // A held, the left stick leaning, R2 half way
            a.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A));
            MotionEvent.PointerProperties[] who = {new MotionEvent.PointerProperties()};
            MotionEvent.PointerCoords[] where = {new MotionEvent.PointerCoords()};
            where[0].setAxisValue(MotionEvent.AXIS_X, 0.7f);
            where[0].setAxisValue(MotionEvent.AXIS_Y, -0.5f);
            where[0].setAxisValue(MotionEvent.AXIS_RTRIGGER, 0.6f);
            a.dispatchGenericMotionEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, 1, who, where, 0, 0,
                    1f, 1f, 0, 0, InputDevice.SOURCE_JOYSTICK, 0));
            return a.getWindow();
        }));
        s.add(new Scene("macro", false, 400, kit -> kit.start(MacroRecordActivity.class, null).getWindow()));
        s.add(new Scene("radial_editor", false, 400, kit -> kit.start(RadialEditorActivity.class, null).getWindow()));
        s.add(new Scene("keyboard_size", false, 400, kit -> kit.start(KeyboardSizeActivity.class, null).getWindow()));
        return s;
    }

    /** What lies over a stream, and the boot. */
    public static List<Scene> overlays() {
        List<Scene> s = new ArrayList<>();
        s.add(new Scene("stream_menu", false, 500, Scenes::streamMenu));
        s.add(new Scene("radial", false, 500, Scenes::radial));
        s.add(new Scene("keyboard", false, 400, kit -> keyboard(kit, v -> KeyboardScenes.typing(v, "en", "What do you w"))));
        s.add(new Scene("keyboard_arabic", false, 400, kit -> keyboard(kit,
                v -> KeyboardScenes.typing(v, "ar", "\u0645\u0631\u062d\u0628\u0627 \u0643\u064a\u0641 \u062d"))));
        s.add(new Scene("keyboard_first", false, 400, kit -> keyboard(kit, KeyboardScenes::greeting)));
        s.add(new Scene("keyboard_clips", false, 400, kit -> keyboard(kit, KeyboardScenes::clipboard)));
        s.add(new Scene("keyboard_emoji", false, 400, kit -> keyboard(kit, KeyboardScenes::emoji)));
        s.add(new Scene("keyboard_held", false, 400, kit -> keyboard(kit, KeyboardScenes::held)));
        s.add(new Scene("keyboard_symbols", false, 400, kit -> keyboard(kit, KeyboardScenes::symbols)));
        s.add(new Scene("keyboard_tv", false, 400, kit -> keyboard(kit, KeyboardScenes::onATv)));
        s.add(new Scene("android_mouse", false, 400, kit -> androidMouse(kit, false)));
        s.add(new Scene("android_mouse_real", false, 400, kit -> androidMouse(kit, true)));
        s.add(new Scene("notice", false, 400, Scenes::notices));
        s.add(new Scene("connecting", true, 1500, Scenes::connecting));
        s.add(new Scene("resume", false, 300, Scenes::resume));
        for (long at : new long[]{500, 1100, 1900}) {
            s.add(new Scene("boot_" + at, true, at, kit -> boot(kit, PocketPrefs.BOOT_NEXUS)));
        }
        s.add(new Scene("boot_classic", true, 1500, kit -> boot(kit, PocketPrefs.BOOT_CLASSIC)));
        s.add(new Scene("boot_quick", true, 600, kit -> boot(kit, PocketPrefs.BOOT_QUICK)));
        return s;
    }

    /** The PC games screen in its layouts, and with nothing in it. */
    public static List<Scene> games() {
        List<Scene> s = new ArrayList<>();
        s.add(new Scene("games_grid", false, 600, kit -> games(kit, LibraryLayout.MODE_GRID, LibraryLayout.STYLE_COVER, true).getWindow()));
        s.add(new Scene("games_list", false, 600, kit -> games(kit, LibraryLayout.MODE_XMB, LibraryLayout.STYLE_ICON, true).getWindow()));
        s.add(new Scene("games_shelf", false, 600, kit -> games(kit, LibraryLayout.MODE_CAROUSEL, LibraryLayout.STYLE_COVER, true).getWindow()));
        s.add(new Scene("games_none", false, 600, kit -> games(kit, LibraryLayout.MODE_GRID, LibraryLayout.STYLE_COVER, false).getWindow()));
        s.add(new Scene("games_options", false, 500, kit -> {
            Activity a = games(kit, LibraryLayout.MODE_GRID, LibraryLayout.STYLE_COVER, true);
            RecyclerView list = a.findViewById(R.id.pocketAppCarousel);
            ((CarouselAdapter.Listener) a).onItemOptions(0, ((ViewGroup) list.getChildAt(0)).getChildAt(0));
            return a.getWindow();
        }));
        s.add(new Scene("games_helper", false, 500, kit -> {
            Activity a = games(kit, LibraryLayout.MODE_GRID, LibraryLayout.STYLE_COVER, false);
            press(a, a.getString(R.string.pocket_pclib_more_help));
            return a.getWindow();
        }));
        s.add(new Scene("window", false, 400, kit -> {
            Activity a = games(kit, LibraryLayout.MODE_GRID, LibraryLayout.STYLE_COVER, true);
            Dialog d = new AlertDialog.Builder(a).setTitle(R.string.pocket_set_rp6).setMessage(R.string.pocket_rp6_confirm)
                    .setPositiveButton(R.string.pocket_apply, null).setNegativeButton(android.R.string.cancel, null).create();
            ConsoleActivity.showImmersive(d);
            return d.getWindow();
        }));
        s.add(new Scene("search_box", false, 400, kit -> {
            Activity a = games(kit, LibraryLayout.MODE_GRID, LibraryLayout.STYLE_COVER, true);
            TextPrompt.show(a, "Find a game", "Part of its name is enough", "", "Name", text -> { });
            kit.run(100);
            Dialog d = ShadowDialog.getLatestDialog();
            return d.getWindow();
        }));
        // Names in Arabic, among the English ones
        s.add(new Scene("games_arabic", false, 600, kit -> {
            arabicNames = true;
            try {
                return games(kit, LibraryLayout.MODE_XMB, LibraryLayout.STYLE_ICON, true).getWindow();
            } finally {
                arabicNames = false;
            }
        }));
        s.add(new Scene("search_arabic", false, 400, kit -> {
            Activity a = games(kit, LibraryLayout.MODE_GRID, LibraryLayout.STYLE_COVER, true);
            TextPrompt.show(a, "Find a game", "Part of its name is enough", ARABIC[0], "Name", text -> { });
            kit.run(100);
            Dialog d = ShadowDialog.getLatestDialog();
            return d.getWindow();
        }));
        return s;
    }

    /** What needs the service that knows the PCs, or art on the disk. */
    public static List<Scene> library() {
        List<Scene> s = new ArrayList<>();
        s.add(new Scene("your_pcs", false, 900, kit -> pcs(kit).getWindow()));
        s.add(new Scene("pc_options", false, 600, kit -> {
            Activity a = pcs(kit);
            RecyclerView row = a.findViewById(R.id.pocketPcCarousel);
            ((CarouselAdapter.Listener) a).onItemOptions(0, ((ViewGroup) row.getChildAt(0)).getChildAt(0));
            return a.getWindow();
        }));
        s.add(new Scene("library_shelf", false, 900, kit -> apps(kit, LibraryLayout.MODE_CAROUSEL, LibraryLayout.STYLE_COVER)));
        s.add(new Scene("library_grid", false, 900, kit -> apps(kit, LibraryLayout.MODE_GRID, LibraryLayout.STYLE_COVER)));
        s.add(new Scene("library_list", false, 900, kit -> apps(kit, LibraryLayout.MODE_XMB, LibraryLayout.STYLE_ICON)));
        s.add(new Scene("art_picker", false, 500, kit -> kit.start(ArtPickerActivity.class,
                new Intent(kit.app, ArtPickerActivity.class).putExtra(ArtPickerActivity.EXTRA_UUID, PC)
                        .putExtra(ArtPickerActivity.EXTRA_APP_ID, 3).putExtra(ArtPickerActivity.EXTRA_NAME, GAME)).getWindow()));
        return s;
    }

    // ---- The screens --------------------------------------------------------------------------

    /** Presses the button that says this. */
    private static void press(Activity a, String words) {
        ArrayList<View> found = new ArrayList<>();
        a.getWindow().getDecorView().findViewsWithText(found, words, View.FIND_VIEWS_WITH_TEXT);
        for (View v : found) {
            if (v.isClickable() && v.isShown()) {
                v.performClick();
                return;
            }
        }
        throw new IllegalStateException("No button says " + words);
    }

    private static Window settings(Kit kit, int tab) {
        return settingsOn(kit, tab).getWindow();
    }

    private static Activity settingsOn(Kit kit, int tab) {
        Activity a = kit.start(QuickSettingsActivity.class, null);
        ViewGroup tabs = a.findViewById(R.id.pocketTabs);
        if (tab > 0) {
            tabs.getChildAt(tab).performClick();
        }
        return a;
    }

    /** The row that says this, or null. */
    private static View row(Activity a, String words) {
        ArrayList<View> found = new ArrayList<>();
        a.getWindow().getDecorView().findViewsWithText(found, words, View.FIND_VIEWS_WITH_TEXT);
        for (View v : found) {
            if (v instanceof TextView && words.contentEquals(((TextView) v).getText())) {
                View at = v;
                while (at != null && !at.isClickable()) {
                    at = at.getParent() instanceof View ? (View) at.getParent() : null;
                }
                if (at != null) {
                    return at;
                }
            }
        }
        return null;
    }

    /** What each button does with the mouse for Android on, and (pick) the choices for one of them. */
    private static Window mouseButtons(Kit kit, boolean pick) {
        Activity a = settingsOn(kit, 4);
        kit.run(64);
        View fold = row(a, a.getString(R.string.pocket_am_buttons));
        if (fold == null) {
            throw new IllegalStateException("No row for the mouse's buttons");
        }
        fold.requestFocus();
        fold.performClick();
        kit.run(64);
        ScrollView all = a.findViewById(R.id.pocketRowsScroll);
        all.scrollTo(0, Math.max(0, fold.getTop() - fold.getHeight()));
        kit.run(32);
        if (pick) {
            View x = row(a, a.getString(R.string.pocket_am_button, "X"));
            if (x == null) {
                throw new IllegalStateException("No row for X");
            }
            x.requestFocus();
            x.performClick();
        }
        return a.getWindow();
    }

    private static void playedLately(Context c) {
        StringBuilder log = new StringBuilder();
        Random r = new Random(11);
        String[] names = {GAME, "Skyline Rush", "Hollow Peaks", "Orbit 9"};
        long now = System.currentTimeMillis();
        for (int day = 20; day >= 0; day--) {
            if (r.nextInt(4) == 0) {
                continue;
            }
            long end = now - day * 24L * 3600 * 1000 - 3600 * 1000;
            log.append(log.length() > 0 ? "\n" : "").append(end).append('\t').append(1200 + r.nextInt(9000))
                    .append('\t').append(names[r.nextInt(names.length)]);
        }
        PocketPrefs.prefs(c).edit().putString("pocket_play_log", log.toString()).commit();
    }

    private static final String[] NAMES = {GAME, "Skyline Rush", "Hollow Peaks", "Orbit 9", "The Last Lantern",
            "Ember & Ash: Definitive Edition", "Paper Kingdoms", "Drift Circuit", "Moss", "Winter Protocol",
            "Tidebreaker", "Cobalt", "Quiet Forest", "Iron Ledger", "Star Courier"};

    /** Some of the games have Arabic names (made up, like the others). */
    private static boolean arabicNames;
    private static final String[] ARABIC = {"\u0641\u0627\u0631\u0633 \u0627\u0644\u0635\u062d\u0631\u0627\u0621",
            "\u0645\u062f\u064a\u0646\u0629 \u0627\u0644\u0636\u0628\u0627\u0628",
            "\u0633\u0628\u0627\u0642 \u0627\u0644\u062e\u0644\u064a\u062c",
            "\u0622\u062e\u0631 \u0642\u0644\u0639\u0629"};

    private static List<PcGame> gameList() {
        List<PcGame> out = new ArrayList<>();
        long now = System.currentTimeMillis() / 1000;
        for (int i = 0; i < NAMES.length; i++) {
            String name = arabicNames && i < ARABIC.length ? ARABIC[i] : NAMES[i];
            String store = i % 5 == 3 ? PcGame.EPIC : i % 7 == 5 ? PcGame.GOG : PcGame.STEAM;
            String state = i == 6 ? PcGame.INSTALLING : i % 3 == 2 ? PcGame.NOT_INSTALLED : PcGame.INSTALLED;
            PcGame g = new PcGame(store, String.valueOf(900000 + i), name, state);
            g.progress = i == 6 ? 42 : -1;
            g.sizeMb = 8000 + i * 5230L;
            g.lastPlayed = i < 9 ? now - i * 40L * 3600 : 0;
            g.playtimeMin = i < 10 ? 5200 / (i + 1) : 0;
            out.add(g);
        }
        return out;
    }

    /** The id a PC game's art is kept under (see PcLibraryActivity.pageId). */
    private static int pageId(PcGame g) {
        return -1 - (g.key().hashCode() & 0x3FFFFFFF);
    }

    @SuppressWarnings("unchecked")
    private static Activity games(Kit kit, String mode, String style, boolean some) throws Exception {
        PocketPrefs.prefs(kit.app).edit().putBoolean("pocket_pclib_covers_shown", true).commit();
        PocketPrefs.setLayoutScope("pclib");
        PocketPrefs.setLibraryLayout(kit.app, mode, style);
        PocketPrefs.setLayoutScope(null);
        Field last = PcLibrary.class.getDeclaredField("LAST");
        last.setAccessible(true);
        Map<String, List<PcGame>> known = (Map<String, List<PcGame>>) last.get(null);
        if (some) {
            known.put(PC, gameList());
        }
        else {
            known.remove(PC);
        }
        Activity a = kit.start(PcLibraryActivity.class, new Intent(kit.app, PcLibraryActivity.class)
                .putExtra(PcLibraryActivity.EXTRA_UUID, PC).putExtra(PcLibraryActivity.EXTRA_PC_NAME, "DESKTOP")
                .putExtra(PcLibraryActivity.EXTRA_HOST, "127.0.0.1"));
        // The PC is asked meanwhile, and nothing answers there
        kit.await(() -> some ? ((RecyclerView) a.findViewById(R.id.pocketAppCarousel)).getChildCount() > 0
                : a.findViewById(R.id.pocketAppCarousel).getVisibility() != View.VISIBLE);
        kit.run(200);
        return a;
    }

    private static ComputerDetails pc(String uuid, String name, boolean on) {
        ComputerDetails d = new ComputerDetails();
        d.uuid = uuid;
        d.name = name;
        d.state = on ? ComputerDetails.State.ONLINE : ComputerDetails.State.OFFLINE;
        d.pairState = PairingManager.PairState.PAIRED;
        d.localAddress = new ComputerDetails.AddressTuple("192.168.1.20", 47989);
        d.activeAddress = on ? d.localAddress : null;
        d.httpsPort = 47984;
        d.macAddress = "10:20:30:40:50:60";
        return d;
    }

    /** The service that knows the PCs, answering with these. */
    private static void connect(Kit kit, ComputerDetails... pcs) {
        ComputerManagerService.ComputerManagerBinder binder = Mockito.mock(ComputerManagerService.ComputerManagerBinder.class);
        ComputerManagerService.ApplistPoller poller = Mockito.mock(ComputerManagerService.ApplistPoller.class);
        Mockito.when(binder.getUniqueId()).thenReturn("0123456789ABCDEF");
        Mockito.when(binder.createAppListPoller(Mockito.any())).thenReturn(poller);
        Mockito.when(binder.getComputer(Mockito.any())).thenAnswer(call -> {
            for (ComputerDetails d : pcs) {
                if (d.uuid.equals(call.getArgument(0))) {
                    return d;
                }
            }
            return null;
        });
        Mockito.doAnswer(call -> {
            ComputerManagerListener listener = call.getArgument(1);
            for (ComputerDetails d : pcs) {
                listener.notifyComputerUpdated(d);
            }
            return null;
        }).when(binder).startPolling(Mockito.any(), Mockito.any());
        shadowOf(kit.app).setComponentNameAndServiceForBindServiceForIntent(
                new Intent(kit.app, ComputerManagerService.class),
                new ComponentName(kit.app, ComputerManagerService.class), binder);
    }

    private static Activity pcs(Kit kit) throws Exception {
        connect(kit, pc(PC, "DESKTOP", true), pc("99999999-2222-3333-4444-555555555555", "Living room", false));
        kit.app.getSharedPreferences("GlPreferences", 0).edit().putString("Renderer", "Adreno")
                .putString("Fingerprint", Build.FINGERPRINT).commit();
        Activity a = kit.start(PcView.class, null);
        for (int i = 0; i < 40; i++) {
            Thread.sleep(20);
            kit.run(32);
        }
        return a;
    }

    private static Window apps(Kit kit, String mode, String style) throws Exception {
        connect(kit, pc(PC, "DESKTOP", true));
        PocketPrefs.setLayoutScope(null);
        PocketPrefs.setLibraryLayout(kit.app, mode, style);
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?><root status_code=\"200\">");
        String[] names = {"Desktop", "Steam Big Picture", GAME, "Skyline Rush", "Hollow Peaks", "Orbit 9", "The Last Lantern",
                "Paper Kingdoms", "Drift Circuit"};
        for (int i = 0; i < names.length; i++) {
            xml.append("<App><IsHdrSupported>0</IsHdrSupported><AppTitle>").append(names[i]).append("</AppTitle><ID>")
                    .append(i + 1).append("</ID></App>");
        }
        xml.append("</root>");
        try (OutputStream out = CacheHelper.openCacheFileForOutput(kit.app.getCacheDir(), "applist", PC)) {
            CacheHelper.writeStringToOutputStream(out, xml.toString());
        }
        Activity a = kit.start(AppView.class, new Intent(kit.app, AppView.class)
                .putExtra(AppView.UUID_EXTRA, PC).putExtra(AppView.NAME_EXTRA, "DESKTOP"));
        kit.await(() -> {
            RecyclerView list = a.findViewById(R.id.pocketAppCarousel);
            return list != null && list.getChildCount() > 0;
        });
        for (int i = 0; i < 25; i++) {
            Thread.sleep(20);
            kit.run(32);
        }
        return a.getWindow();
    }

    // ---- Over a stream --------------------------------------------------------------------------

    /** A picture of a game with room for things over it, at the app's own size. */
    public static final class Stage extends Activity {
        FrameLayout room;

        @Override
        protected void attachBaseContext(Context base) {
            super.attachBaseContext(PocketUi.wrapWithUiScale(base));
        }

        @Override
        protected void onCreate(Bundle state) {
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            super.onCreate(state);
            room = new FrameLayout(this);
            ImageView game = new ImageView(this);
            game.setScaleType(ImageView.ScaleType.CENTER_CROP);
            game.setImageBitmap(art(7, 960, 540));
            room.addView(game, full());
            setContentView(room);
        }
    }

    private static FrameLayout.LayoutParams full() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static Window streamMenu(Kit kit) {
        Stage a = kit.start(Stage.class, null);
        StreamMenuView menu = new StreamMenuView(a);
        a.room.addView(menu, full());
        kit.run(32);
        PerfGraphView graph = new PerfGraphView(a, "FPS", "Ping", "Decode");
        graph.setTargetFps(120);
        Random r = new Random(5);
        for (int i = 0; i < 60; i++) {
            graph.push(i == 40 ? 97 : 116 + r.nextInt(5), 1.2f + r.nextFloat(), 3.4f + r.nextFloat() * 1.6f);
        }
        List<StreamMenuView.Item> items = new ArrayList<>();
        items.add(StreamMenuView.Item.action("Back to the game", () -> { }).withIcon("PLAY"));
        items.add(StreamMenuView.Item.action("Keyboard", () -> { }).withIcon("KEYBOARD"));
        items.add(StreamMenuView.Item.value("Bitrate", "80 Mbps", step -> "85 Mbps").withIcon("SPEED"));
        items.add(StreamMenuView.Item.value("Volume", "70%", step -> "75%").withIcon("VOLUME_UP"));
        items.add(StreamMenuView.Item.submenu("Shortcuts", () -> { }).withIcon("RADIAL"));
        items.add(StreamMenuView.Item.submenu("More options", () -> { }).withIcon("SLIDERS"));
        items.add(StreamMenuView.Item.action("Leave the stream", () -> { }).withIcon("DISCONNECT"));
        items.add(StreamMenuView.Item.confirm("Close the game", () -> { }).withIcon("QUIT").withDanger());
        menu.setPlacement(true, 384);
        menu.setHeaderExtra(graph);
        menu.setStatTiles(new ArrayList<>(Arrays.asList(new String[]{"86", "Mbps"}, new String[]{"82%", "Battery"},
                new String[]{"119", "Average FPS"})));
        menu.show(GAME, "DESKTOP  \u00b7  USB 1 ms  \u00b7  42 min  \u00b7  21:40", null, items,
                ConsoleActivity.hintA(a, R.string.pocket_hint_select),
                ConsoleActivity.hintB(a, R.string.pocket_hint_back_to_game));
        menu.setBackdrop(art(7, 240, 135), a.room);
        return a.getWindow();
    }

    private static Window radial(Kit kit) {
        Stage a = kit.start(Stage.class, null);
        RadialMenuView radial = new RadialMenuView(a);
        a.room.addView(radial, full());
        kit.run(32);
        radial.setBackdrop(art(7, 240, 135));
        radial.setPages(new String[]{"Game", "Windows"}, 0);
        radial.show(new PocketAction[]{PocketAction.ALT_F4, PocketAction.DESKTOP, PocketAction.KEYBOARD,
                PocketAction.SCREENSHOT, PocketAction.ALT_TAB, PocketAction.TASK_MANAGER, PocketAction.VOLUME_UP,
                PocketAction.MOUSE}, GAME, "DESKTOP");
        radial.onDirection(2);
        return a.getWindow();
    }

    private interface Typing { void on(KeyboardView keys) throws Exception; }

    /** At its own size (not the app's scale: it runs beside the app), over a picture of a game. */
    private static Window keyboard(Kit kit, Typing typing) throws Exception {
        Stage a = kit.start(Stage.class, null);
        android.widget.ImageView game = new android.widget.ImageView(a);
        game.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        game.setImageBitmap(art(5, 1280, 720));
        a.room.addView(game, full());
        KeyboardView keys = new KeyboardView(kit.app, key -> { });
        a.room.addView(keys, full());
        kit.run(32);
        typing.on(keys);
        return a.getWindow();
    }

    /** The mouse over another app: half of it light, half dark. real: Android's own, with all its buttons told. */
    private static Window androidMouse(Kit kit, boolean real) {
        Stage a = kit.start(Stage.class, null);
        View page = new View(a);
        page.setBackgroundColor(0xFFF4F4F6);
        FrameLayout.LayoutParams right = full();
        right.setMarginStart(a.room.getWidth() / 2);
        a.room.addView(page, right);
        MouseLayer mouse = new MouseLayer(a, null);
        a.room.addView(mouse, full());
        kit.run(32);
        mouse.hint(600000, AndroidMouseService.hints(a, real, MouseShortcut.STICKS, real));
        if (real) {
            mouse.pointer.setVisibility(View.INVISIBLE); // (Android draws its own)
        }
        mouse.pointer.setSize(1.1f);
        mouse.pointer.place(a.room.getWidth() / 2f - 20, a.room.getHeight() * 0.4f);
        return a.getWindow();
    }

    private static Window notices(Kit kit) {
        Stage a = kit.start(Stage.class, null);
        float d = a.getResources().getDisplayMetrics().density;
        StreamNotice notice = new StreamNotice(a);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        at.leftMargin = Math.round(24 * d);
        at.topMargin = Math.round(20 * d);
        a.room.addView(notice, at);
        notice.setBattery("Battery at 10%", "About 25 minutes left at this rate. Plug it in, or finish up and save.", 10);
        StreamNotice second = new StreamNotice(a);
        FrameLayout.LayoutParams below = new FrameLayout.LayoutParams(at);
        below.topMargin = Math.round(120 * d);
        a.room.addView(second, below);
        second.setNotification(null, "Sara", "Are you coming tonight? We start at nine, bring the other controller with you please");
        for (StreamNotice n : new StreamNotice[]{notice, second}) {
            n.setVisibility(View.VISIBLE);
            n.setAlpha(1f);
        }
        return a.getWindow();
    }

    private static Window connecting(Kit kit) {
        Stage a = kit.start(Stage.class, null);
        LaunchOverlay.rememberKeyArt(GAME, art(3, 1280, 720));
        LaunchOverlay o = new LaunchOverlay(a, GAME, "DESKTOP  \u00b7  1080p 120 FPS  \u00b7  80 Mbps",
                ConsoleActivity.hintB(a, R.string.pocket_hint_back));
        a.room.addView(o, full());
        kit.run(400);
        o.setStatus("Starting the picture");
        return a.getWindow();
    }

    private static Window resume(Kit kit) {
        Stage a = kit.start(Stage.class, null);
        ResumeOverlay o = new ResumeOverlay(a);
        a.room.addView(o, full());
        o.bind("STILL RUNNING", GAME, "DESKTOP  \u00b7  2 h 10 min ago", ConsoleActivity.hintA(a, R.string.pocket_hint_play),
                ConsoleActivity.hintB(a, R.string.pocket_hint_back));
        o.start(4000);
        return a.getWindow();
    }

    private static Window boot(Kit kit, String style) {
        Stage a = kit.start(Stage.class, null);
        a.room.addView(new BootOverlay(a, style), full());
        return a.getWindow();
    }

    // ---- Art ------------------------------------------------------------------------------------

    /** A made-up picture: a sky, a light and hills, in its own colours. */
    static Bitmap art(int seed, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Random r = new Random(seed * 7919L);
        float hue = r.nextInt(360);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, w * 0.3f, h, Color.HSVToColor(new float[]{hue, 0.62f, 0.52f}),
                Color.HSVToColor(new float[]{(hue + 60) % 360, 0.7f, 0.95f}), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float x = w * (0.3f + r.nextFloat() * 0.5f);
        float y = h * (0.25f + r.nextFloat() * 0.2f);
        p.setShader(new RadialGradient(x, y, h * 0.6f, new int[]{0xF2FFF3D6, 0x66FFE0B0, 0x00FFE0B0},
                new float[]{0.12f, 0.2f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        for (int layer = 0; layer < 4; layer++) {
            Path hills = new Path();
            float base = h * (0.52f + layer * 0.12f);
            hills.moveTo(0, h);
            hills.lineTo(0, base);
            int peaks = 5 + layer;
            for (int i = 1; i <= peaks; i++) {
                hills.lineTo(w * (i - 0.5f) / peaks, base - h * r.nextFloat() * 0.18f);
                hills.lineTo(w * (float) i / peaks, base + h * r.nextFloat() * 0.05f);
            }
            hills.lineTo(w, h);
            hills.close();
            p.setColor(Color.HSVToColor(new float[]{(hue + 20 + layer * 9) % 360, 0.6f, 0.42f - layer * 0.09f}));
            c.drawPath(hills, p);
        }
        return b;
    }

    /** Covers and pictures for the made-up games, kept where the app keeps the ones it finds. */
    public static void giveArt(Context c) throws IOException {
        List<PcGame> list = gameList();
        for (int i = 0; i < 11; i++) {
            keep(c, pageId(list.get(i)), i + 2);
        }
        for (int i = 3; i <= 9; i++) {
            keep(c, i, i + 1);
        }
    }

    private static void keep(Context c, int id, int seed) throws IOException {
        save(c, id, PocketArt.COVER, art(seed, 400, 600));
        save(c, id, PocketArt.HERO, art(seed, 1280, 720));
    }

    private static void save(Context c, int id, int kind, Bitmap b) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, out);
        PocketArt.save(c, PC, id, kind, out.toByteArray());
    }
}
