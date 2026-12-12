package com.limelight.pocket;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Finds a streamed game's art by itself (cover, background, logo), source after source, only
 * for what it is still missing: SteamGridDB, then Steam's own art. What it finds is kept like art
 * picked by hand (PocketArt), so a picked one always wins and stays.
 */
public final class ArtScraper {
    private ArtScraper() {}

    private static final String KEY_DONE = "pocket_scraped_";
    private static final long AGAIN_AFTER_MS = 5L * 24 * 60 * 60 * 1000;
    private static final int MAX_DOWNLOAD = 12 * 1024 * 1024;

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<String> IN_FLIGHT = new HashSet<>();

    /** What is being looked for. */
    public static final class Item {
        public final String uuid;
        public final int appId;
        public final String name;
        /** Its Steam app when known (0: found by name, exactly). */
        public int steamAppId;

        public Item(String uuid, int appId, String name) {
            this.uuid = uuid;
            this.appId = appId;
            this.name = name;
        }
    }

    public interface Done {
        /** On the main thread: changed is true when new art was saved. */
        void onDone(boolean changed);
    }

    /** Looks it up in the background (once in a while; force: now). */
    public static void scrape(Context context, final Item item, boolean force, final Done done) {
        final Context app = context.getApplicationContext();
        final String key = KEY_DONE + item.uuid + "_" + item.appId;
        if (!force && System.currentTimeMillis() - PocketPrefs.prefs(app).getLong(key, 0) < AGAIN_AFTER_MS) {
            return;
        }
        synchronized (IN_FLIGHT) {
            if (!IN_FLIGHT.add(key)) {
                return;
            }
        }
        WORK.execute(() -> {
            boolean changed = false;
            try {
                changed = scrapeNow(app, item);
            } catch (RuntimeException ignored) {
            } finally {
                synchronized (IN_FLIGHT) {
                    IN_FLIGHT.remove(key);
                }
            }
            PocketPrefs.prefs(app).edit().putLong(key, System.currentTimeMillis()).apply();
            final boolean result = changed;
            if (done != null) {
                MAIN.post(() -> done.onDone(result));
            }
        });
    }

    private static boolean missing(Context app, Item it, int kind) {
        return !PocketArt.has(app, it.uuid, it.appId, kind);
    }

    private static boolean save(Context app, Item it, int kind, String url) {
        if (url == null || !missing(app, it, kind)) {
            return false;
        }
        try {
            PocketArt.save(app, it.uuid, it.appId, kind, SteamGridDb.download(url, MAX_DOWNLOAD));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** Blocking: every source in turn, for what is still missing. */
    static boolean scrapeNow(Context app, Item it) {
        boolean changed = false;
        // 1. SteamGridDB: the community's art (needs its key)
        changed |= PocketArt.fillFromSteamGridDb(app, it.uuid, it.appId, it.name, true);
        // 2. Steam: the store's own art (the app, or a game of exactly this name)
        if (missing(app, it, PocketArt.COVER) || missing(app, it, PocketArt.HERO) || missing(app, it, PocketArt.LOGO)) {
            int steam = it.steamAppId > 0 ? it.steamAppId : steamIdByName(it.name);
            if (steam > 0) {
                String base = "https://cdn.cloudflare.steamstatic.com/steam/apps/" + steam + "/";
                changed |= save(app, it, PocketArt.COVER, base + "library_600x900_2x.jpg")
                        || save(app, it, PocketArt.COVER, base + "library_600x900.jpg");
                changed |= save(app, it, PocketArt.HERO, base + "library_hero.jpg");
                changed |= save(app, it, PocketArt.LOGO, base + "logo.png");
            }
        }
        return changed;
    }

    /** A Steam game with exactly this name (ignoring case and marks), else 0. Blocking. */
    static int steamIdByName(String name) {
        if (!SteamSearch.isLookupable(name)) {
            return 0;
        }
        try {
            String want = SteamSearch.normalize(name);
            List<SteamSearch.Candidate> found = SteamSearch.searchSteamNow(name);
            for (SteamSearch.Candidate c : found) {
                if (want.equals(SteamSearch.normalize(c.name))) {
                    return c.id;
                }
            }
        } catch (IOException | RuntimeException ignored) {
        }
        return 0;
    }
}
