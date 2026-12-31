package com.limelight.pocket.mouse;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.RequiresApi;

import com.limelight.LimeLog;
import com.limelight.R;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Where a real mouse comes from. Android lets an app make none, so a small helper of ours does
 * (MouseHelper), started by whoever on this handheld may do that: the maker's own service, else
 * Shizuku. It is started when the mouse is switched on, stays a few minutes after it was switched
 * off (so the next time is quick) and then ends. Without either there is still the finger.
 */
@RequiresApi(Build.VERSION_CODES.O)
public final class RealMouse {

    /** What the mouse is told. */
    interface Link {
        void tell(int what, int a, int b, int c);
    }

    /** Hears, on the main thread, that the mouse is there; or that there is none (any more), and why. */
    interface Owner {
        void real(Link link, String wrong);
    }

    /** The helper, however it is reached. */
    interface Helper {
        /** Plugs the mouse in and waits for Android; what went wrong, "" when nothing did. */
        String show() throws IOException;

        void tell(int what, int a, int b, int c) throws IOException;

        void hide() throws IOException;

        void end();
    }

    /** What there is on this handheld to start it with. */
    public static final int MAKER = 0;
    public static final int SHIZUKU = 1;
    public static final int SHIZUKU_ASK = 2;
    public static final int SHIZUKU_ASLEEP = 3;
    public static final int NOTHING = 4;

    private static final int KEEP_MS = 3 * 60_000;

    /** What went wrong the last time ("": it worked; null: not tried yet). */
    private static String lastWrong;

    private final Context context;
    private final Owner owner;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Starting it takes a moment, so all of that is done here, one after the other. */
    private final ExecutorService work = Executors.newSingleThreadExecutor(r -> new Thread(r, "real mouse"));
    private final Runnable end = this::end;
    private Helper helper;
    /** Counts what was asked: an answer to an older question is not told any more. */
    private int asked;

    RealMouse(Context context, Owner owner) {
        this.context = context.getApplicationContext();
        this.owner = owner;
    }

    /** Which way there is to a real mouse here. */
    public static int source(Context context) {
        if (MakerService.here() && (lastWrong == null || lastWrong.isEmpty() || ShizukuLink.state(context) != ShizukuLink.READY)) {
            return MAKER;
        }
        switch (ShizukuLink.state(context)) {
            case ShizukuLink.READY:
                return SHIZUKU;
            case ShizukuLink.NOT_ALLOWED:
                return SHIZUKU_ASK;
            case ShizukuLink.NOT_RUNNING:
                return SHIZUKU_ASLEEP;
            default:
                return NOTHING;
        }
    }

    /** The same in a word or two. */
    public static String says(Context context) {
        if (lastWrong != null && lastWrong.isEmpty()) {
            return context.getString(R.string.pocket_am_from_works);
        }
        switch (source(context)) {
            case MAKER:
                return context.getString(lastWrong != null ? R.string.pocket_am_from_refused : R.string.pocket_am_from_maker);
            case SHIZUKU:
                return context.getString(R.string.pocket_am_from_shizuku);
            case SHIZUKU_ASK:
                return context.getString(R.string.pocket_am_from_ask);
            case SHIZUKU_ASLEEP:
                return context.getString(R.string.pocket_am_from_asleep);
            default:
                return context.getString(R.string.pocket_am_from_nothing);
        }
    }

    /** Shizuku's own screen; its page when it isn't installed. */
    public static Intent shizuku(Context context) {
        Intent open = ShizukuLink.open(context);
        return open != null ? open : new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(ShizukuLink.PAGE));
    }

    /** Asks for Shizuku's permission; then runs on the main thread when that was answered. */
    public static void ask(Runnable then) {
        ShizukuLink.ask(then);
    }

    /** Hears how a try went: what went wrong, "" when nothing did. */
    public interface Tried {
        void tried(String wrong);
    }

    /** Makes a real mouse, looks whether Android takes it, and lets it go again. */
    public static void test(Context context, Tried then) {
        RealMouse[] mouse = new RealMouse[1];
        mouse[0] = new RealMouse(context, (link, wrong) -> {
            mouse[0].close();
            then.tried(wrong);
        });
        mouse[0].show();
    }

    // ---- One mouse -----------------------------------------------------------------------------

    private void next(Runnable step) {
        try {
            work.execute(step);
        } catch (RejectedExecutionException ignored) {
            // (closed already)
        }
    }

    /** Gets one ready; its owner is told. */
    void show() {
        final int now = ++asked;
        main.removeCallbacks(end);
        next(() -> {
            StringBuilder wrong = new StringBuilder();
            if (helper == null || !shown(helper, new StringBuilder())) {
                helper = null;
                if (MakerService.here()) {
                    helper = started(() -> MakerService.start(context), wrong);
                }
                if (helper == null && ShizukuLink.state(context) == ShizukuLink.READY) {
                    helper = started(() -> ShizukuLink.start(context), wrong);
                }
            }
            final Helper got = helper;
            final String why = got != null ? "" : wrong.length() > 0 ? wrong.toString() : context.getString(R.string.pocket_am_from_nothing);
            main.post(() -> {
                lastWrong = why;
                if (now == asked) {
                    owner.real(got == null ? null : (what, a, b, c) -> tell(got, what, a, b, c), why);
                }
            });
        });
    }

    private interface Start {
        Helper start() throws IOException;
    }

    private static Helper started(Start how, StringBuilder wrong) {
        try {
            Helper h = how.start();
            return shown(h, wrong) ? h : null;
        } catch (IOException | RuntimeException e) {
            add(wrong, e.getMessage());
            return null;
        }
    }

    /** Whether it plugged the mouse in; a helper that can't is of no use. */
    private static boolean shown(Helper h, StringBuilder wrong) {
        String why;
        try {
            why = h.show();
        } catch (IOException e) {
            why = String.valueOf(e.getMessage());
        }
        if (why != null && why.isEmpty()) {
            return true;
        }
        h.end();
        add(wrong, why);
        return false;
    }

    private static void add(StringBuilder wrong, String why) {
        LimeLog.warning("Real mouse: " + why);
        wrong.append(wrong.length() > 0 ? "\n" : "").append(why);
    }

    private void tell(Helper to, int what, int a, int b, int c) {
        try {
            to.tell(what, a, b, c);
        } catch (IOException e) {
            // It ended on its own, and the mouse with it
            final int then = asked;
            next(() -> {
                if (helper == to) {
                    to.end();
                    helper = null;
                }
            });
            main.post(() -> {
                if (then == asked) {
                    asked++;
                    owner.real(null, String.valueOf(e.getMessage()));
                }
            });
        }
    }

    /** Pulls the mouse out; the helper stays for a while. */
    void hide() {
        asked++;
        next(() -> {
            if (helper != null) {
                try {
                    helper.hide();
                } catch (IOException e) {
                    helper.end();
                    helper = null;
                }
            }
        });
        main.removeCallbacks(end);
        main.postDelayed(end, KEEP_MS);
    }

    private void end() {
        next(() -> {
            if (helper != null) {
                helper.end();
                helper = null;
            }
        });
    }

    /** For good. */
    void close() {
        asked++;
        main.removeCallbacks(end);
        end();
        work.shutdown();
    }
}
