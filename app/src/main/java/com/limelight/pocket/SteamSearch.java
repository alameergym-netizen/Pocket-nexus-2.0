package com.limelight.pocket;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Steam's store search, for the art of streamed PC games: which Steam game a name is, and the
 * Steam game the user picked for a name. (What was left of the game-info service when the
 * launcher went: only what the PC library and the art scraper use.)
 */
public final class SteamSearch {
    private SteamSearch() {}

    /** Same key as before, so a game picked by hand stays picked. */
    private static final String KEY_STEAM_ID = "pocket_info_steam_";
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** One result of Steam's store search. */
    public static final class Candidate {
        public final int id;
        public final String name;

        public Candidate(int id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    public interface SearchCallback {
        /** On the main thread; empty when nothing was found (or no connection). */
        void onResults(List<Candidate> results);
    }

    /** Apps that are not games (nothing to look up). */
    public static boolean isLookupable(String name) {
        String n = normalize(name);
        return !(n.isEmpty() || n.equals("desktop") || n.contains("big picture") || n.equals("steam")
                || n.equals("playnite") || n.contains("virtual display") || n.equals("terminate")
                || n.equals("mstsc") || n.contains("remote desktop"));
    }

    /** The Steam game chosen for this name (0: found by searching the name). */
    public static int steamIdFor(Context context, String name) {
        return PocketPrefs.prefs(context).getInt(KEY_STEAM_ID + normalize(name), 0);
    }

    /** The user picked the right Steam game for this name (or 0 to search again by name). */
    public static void setSteamId(Context context, String name, int steamAppId) {
        String k = KEY_STEAM_ID + normalize(name);
        if (steamAppId > 0) {
            PocketPrefs.prefs(context).edit().putInt(k, steamAppId).apply();
        }
        else {
            PocketPrefs.prefs(context).edit().remove(k).apply();
        }
    }

    /** Steam's search results for a name, off the main thread. */
    public static void searchSteam(final String term, final SearchCallback callback) {
        IO.execute(() -> {
            List<Candidate> found;
            try {
                found = searchSteamNow(term);
            } catch (IOException | RuntimeException e) {
                found = Collections.emptyList();
            }
            final List<Candidate> result = found;
            MAIN.post(() -> callback.onResults(result));
        });
    }

    /** Steam's games for a name (blocking). */
    public static List<Candidate> searchSteamNow(String term) throws IOException {
        String json = new String(SteamGridDb.download("https://store.steampowered.com/api/storesearch/?term="
                + URLEncoder.encode(term, "UTF-8") + "&l=english&cc=US", MAX_BYTES), StandardCharsets.UTF_8);
        return parseSteamSearch(json);
    }

    /** storesearch/?term=...: the apps it found (games and the like), in Steam's order. */
    public static List<Candidate> parseSteamSearch(String json) {
        List<Candidate> out = new ArrayList<>();
        JsonObject root;
        try {
            JsonElement e = JsonParser.parseString(json);
            root = e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (RuntimeException e) {
            return out;
        }
        if (root == null || !root.has("items") || !root.get("items").isJsonArray()) {
            return out;
        }
        JsonArray items = root.getAsJsonArray("items");
        for (JsonElement e : items) {
            if (!e.isJsonObject()) {
                continue;
            }
            JsonObject item = e.getAsJsonObject();
            String type = string(item, "type");
            if (type != null && !"app".equals(type) && !"game".equals(type)) {
                continue;
            }
            int id = 0;
            try {
                id = item.has("id") && item.get("id").isJsonPrimitive() ? item.get("id").getAsInt() : 0;
            } catch (RuntimeException ignored) {
            }
            String name = string(item, "name");
            if (id > 0 && name != null) {
                out.add(new Candidate(id, name));
            }
        }
        return out;
    }

    private static String string(JsonObject o, String key) {
        try {
            JsonElement e = o.get(key);
            return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Lower case, no marks, no edition words, words separated by single spaces. */
    public static String normalize(String name) {
        if (name == null) {
            return "";
        }
        // The marks go first (NFKD would turn the trademark sign into "TM")
        String n = name.replaceAll("[™®©]", " ");
        n = Normalizer.normalize(n, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "");
        n = n.toLowerCase(Locale.ROOT)
                .replace("&", " and ")
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .replaceAll("\\b(the|edition|remastered|remaster|definitive|goty|game of the year|complete|ultimate|deluxe|enhanced|director s cut|directors cut)\\b", " ")
                .trim();
        // Roman numerals as digits (Final Fantasy VII = 7)
        n = (" " + n + " ").replace(" ii ", " 2 ").replace(" iii ", " 3 ").replace(" iv ", " 4 ")
                .replace(" v ", " 5 ").replace(" vi ", " 6 ").replace(" vii ", " 7 ").replace(" viii ", " 8 ")
                .replace(" ix ", " 9 ").replace(" x ", " 10 ");
        return n.trim().replaceAll("\\s+", " ");
    }
}
