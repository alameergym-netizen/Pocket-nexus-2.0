package com.limelight.pocket;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import com.limelight.LimeLog;
import com.limelight.computers.ComputerDatabaseManager;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import com.limelight.utils.CacheHelper;
import com.limelight.utils.ShortcutHelper;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pocket Nexus and Cocoon, the handheld frontend, working together.
 *
 * Every game of every paired PC goes into Cocoon's Moonlight folder as a small ".art" file (the
 * Artemis game file this app opens): Cocoon shows them on its grid with box art, and A on one
 * starts its stream. The files follow the PCs' game lists on their own: a game added on the PC
 * appears, a removed one goes, a renamed PC keeps its games. Only files this app wrote are ever
 * changed or deleted (each one names its PC on its second line).
 */
public final class CocoonLink {
    private CocoonLink() {}

    /** Cocoon Shell's package. */
    public static final String PACKAGE = "rip.moth.cocoonshell";
    public static final int REQUEST_PICK_FOLDER = 6231;

    static final String KEY_FOLDER = "pocket_cocoon_folder";
    private static final String KEY_SIGNATURE = "pocket_cocoon_sig_";
    static final String OWNER_LINE = "# Pocket Nexus: ";
    private static final String EXTENSION = ".art";
    private static final String MIME = "application/octet-stream";

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Pocket-Cocoon");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /** What a sync did, for the settings row. */
    public interface Done { void done(int games); }

    // ---- Cocoon on this device ---------------------------------------------------------

    public static boolean installed(Context context) {
        try {
            context.getPackageManager().getPackageInfo(PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Cocoon is the Home app: the Home button goes back to it. */
    public static boolean isHomeApp(Context context) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo info = context.getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        return info != null && info.activityInfo != null && PACKAGE.equals(info.activityInfo.packageName);
    }

    private static volatile Boolean homeApp;
    private static volatile long homeAppCheckedAt;

    /** isHomeApp, checked at most every 10 seconds (it is read on button presses). */
    public static boolean isHomeAppCached(Context context) {
        long now = android.os.SystemClock.elapsedRealtime();
        Boolean known = homeApp;
        if (known == null || now - homeAppCheckedAt > 10_000) {
            try {
                known = isHomeApp(context);
            } catch (RuntimeException e) {
                known = false;
            }
            homeApp = known;
            homeAppCheckedAt = now;
        }
        return known;
    }

    // ---- The folder ---------------------------------------------------------------------

    public static Uri folder(Context context) {
        String value = PocketPrefs.prefs(context).getString(KEY_FOLDER, null);
        return value != null ? Uri.parse(value) : null;
    }

    /** Its name, as the file picker shows it ("moonlight"), or null when the link is off. */
    public static String folderName(Context context) {
        Uri tree = folder(context);
        if (tree == null) {
            return null;
        }
        String id = DocumentsContract.getTreeDocumentId(tree);
        int slash = Math.max(id.lastIndexOf('/'), id.lastIndexOf(':'));
        return slash >= 0 && slash < id.length() - 1 ? id.substring(slash + 1) : id;
    }

    /** Asks for Cocoon's Moonlight folder (ROMs/moonlight). */
    public static void pickFolder(Activity activity) {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        activity.startActivityForResult(pick, REQUEST_PICK_FOLDER);
    }

    /** The picked folder: kept for good, then every PC's games are written to it. */
    public static boolean onFolderPicked(Activity activity, Uri tree, Done done) {
        try {
            activity.getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (RuntimeException e) {
            LimeLog.warning("Cocoon: no lasting access to " + tree + ": " + e);
            return false;
        }
        forgetSignatures(activity);
        PocketPrefs.prefs(activity).edit().putString(KEY_FOLDER, tree.toString()).apply();
        syncAll(activity, done);
        return true;
    }

    /** Turns the link off; the files already in the folder stay (Cocoon keeps its games). */
    public static void stop(Context context) {
        Uri tree = folder(context);
        forgetSignatures(context);
        PocketPrefs.prefs(context).edit().remove(KEY_FOLDER).apply();
        if (tree != null) {
            try {
                context.getContentResolver().releasePersistableUriPermission(tree,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void forgetSignatures(Context context) {
        android.content.SharedPreferences prefs = PocketPrefs.prefs(context);
        android.content.SharedPreferences.Editor edit = prefs.edit();
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith(KEY_SIGNATURE)) {
                edit.remove(key);
            }
        }
        edit.apply();
    }

    // ---- Syncing ------------------------------------------------------------------------

    /** Every paired PC, from the game lists already known (no network). */
    public static void syncAll(Context context, Done done) {
        final Context app = context.getApplicationContext();
        WORKER.execute(() -> {
            int games = 0;
            ComputerDatabaseManager db = new ComputerDatabaseManager(app);
            try {
                for (ComputerDetails pc : db.getAllComputers()) {
                    List<NvApp> apps = cachedApps(app, pc.uuid);
                    if (apps != null) {
                        games += write(app, pc, apps, true);
                    }
                }
            } catch (RuntimeException e) {
                LimeLog.warning("Cocoon: sync failed: " + e);
            } finally {
                db.close();
            }
            if (done != null) {
                final int count = games;
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> done.done(count));
            }
        });
    }

    /** A PC's game list arrived: its files follow it (only when something changed). */
    public static void onAppList(Context context, ComputerDetails pc, List<NvApp> apps) {
        final Context app = context.getApplicationContext();
        if (folder(app) == null || pc == null || pc.uuid == null || apps == null) {
            return;
        }
        final String name = pc.name;
        final String uuid = pc.uuid;
        final List<NvApp> copy = new ArrayList<>(apps);
        WORKER.execute(() -> {
            ComputerDetails snapshot = new ComputerDetails();
            snapshot.uuid = uuid;
            snapshot.name = name;
            write(app, snapshot, copy, false);
        });
    }

    private static List<NvApp> cachedApps(Context context, String uuid) {
        if (uuid == null) {
            return null;
        }
        try (InputStream in = CacheHelper.openCacheFileForInput(context.getCacheDir(), "applist", uuid)) {
            String raw = CacheHelper.readInputStreamToString(in);
            return raw.isEmpty() ? null : NvHTTP.getAppListByReader(new StringReader(raw));
        } catch (Exception e) {
            return null;
        }
    }

    /** Brings one PC's files in line with its games; returns how many games it has there. */
    private static int write(Context context, ComputerDetails pc, List<NvApp> apps, boolean force) {
        Uri tree = folder(context);
        if (tree == null || pc.uuid == null || pc.uuid.isEmpty()) {
            return 0;
        }
        String signature = signature(tree, pc, apps);
        String key = KEY_SIGNATURE + pc.uuid;
        if (!force && signature.equals(PocketPrefs.prefs(context).getString(key, null))) {
            return apps.size();
        }
        ContentResolver resolver = context.getContentResolver();
        try {
            String treeId = DocumentsContract.getTreeDocumentId(tree);
            Uri dir = DocumentsContract.buildDocumentUriUsingTree(tree, treeId);

            // What is there: our files of this PC (by game), and every name taken
            Map<String, Uri> ours = new HashMap<>();
            Map<String, String> oursName = new HashMap<>();
            Set<String> taken = new HashSet<>();
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId);
            try (Cursor c = resolver.query(children, new String[]{
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                while (c != null && c.moveToNext()) {
                    String id = c.getString(0);
                    String display = c.getString(1);
                    if (display == null) {
                        continue;
                    }
                    taken.add(display.toLowerCase(Locale.ROOT));
                    if (!display.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) {
                        continue;
                    }
                    Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, id);
                    String[] owner = readOwner(resolver, doc);
                    if (owner != null && pc.uuid.equals(owner[0])) {
                        ours.put(owner[1], doc);
                        oursName.put(owner[1], display.toLowerCase(Locale.ROOT));
                    }
                }
            }

            Set<String> keep = new HashSet<>();
            for (NvApp app : apps) {
                if (app.getAppName() == null || app.getAppName().trim().isEmpty()) {
                    continue;
                }
                String game = gameKey(app);
                keep.add(game);
                byte[] content = fileContent(pc, app).getBytes(StandardCharsets.UTF_8);
                Uri doc = ours.get(game);
                if (doc == null) {
                    String file = fileName(app.getAppName(), pc.name, taken);
                    doc = DocumentsContract.createDocument(resolver, dir, MIME, file);
                    if (doc == null) {
                        continue;
                    }
                    taken.add(file.toLowerCase(Locale.ROOT));
                }
                try (OutputStream out = resolver.openOutputStream(doc, "wt")) {
                    if (out != null) {
                        out.write(content);
                    }
                }
            }
            // Games gone from the PC leave Cocoon too
            for (Map.Entry<String, Uri> entry : ours.entrySet()) {
                if (!keep.contains(entry.getKey())) {
                    try {
                        DocumentsContract.deleteDocument(resolver, entry.getValue());
                    } catch (Exception ignored) {
                    }
                }
            }
            PocketPrefs.prefs(context).edit().putString(key, signature).apply();
            return keep.size();
        } catch (Exception e) {
            LimeLog.warning("Cocoon: couldn't write " + pc.name + "'s games: " + e);
            return 0;
        }
    }

    /** The PC and game a file of ours is for (from its first lines), or null for anyone else's. */
    private static String[] readOwner(ContentResolver resolver, Uri doc) {
        try (InputStream in = resolver.openInputStream(doc);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String owner = null;
            String uuid = null;
            String name = null;
            String id = null;
            String line;
            int lines = 0;
            while ((line = reader.readLine()) != null && lines++ < 12) {
                line = line.trim();
                if (line.startsWith(OWNER_LINE)) {
                    owner = line.substring(OWNER_LINE.length()).trim();
                }
                else if (line.startsWith("[" + ShortcutHelper.KEY_APP_UUID + "] ")) {
                    uuid = line.substring(ShortcutHelper.KEY_APP_UUID.length() + 3).trim();
                }
                else if (line.startsWith("[" + ShortcutHelper.KEY_APP_ID + "] ")) {
                    id = line.substring(ShortcutHelper.KEY_APP_ID.length() + 3).trim();
                }
                else if (line.startsWith("[" + ShortcutHelper.KEY_APP_NAME + "] ")) {
                    name = line.substring(ShortcutHelper.KEY_APP_NAME.length() + 3).trim();
                }
            }
            if (owner == null) {
                return null;
            }
            return new String[]{owner, gameKey(uuid, id, name)};
        } catch (Exception e) {
            return null;
        }
    }

    // ---- The files ----------------------------------------------------------------------

    static String gameKey(NvApp app) {
        return gameKey(app.getAppUUID(), String.valueOf(app.getAppId()), app.getAppName());
    }

    /** One game of a PC, the same however its file was found: its UUID, else its id, else its name. */
    static String gameKey(String uuid, String id, String name) {
        if (uuid != null && !uuid.isEmpty()) {
            return "u:" + uuid.toLowerCase(Locale.ROOT);
        }
        if (id != null && !id.isEmpty() && !"0".equals(id)) {
            return "i:" + id;
        }
        return "n:" + (name != null ? name.trim().toLowerCase(Locale.ROOT) : "");
    }

    /** The file of one game: Artemis's .art format, with a line saying it is ours and whose. */
    static String fileContent(ComputerDetails pc, NvApp app) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Pocket Nexus game, for Cocoon and any frontend that opens .art files\n");
        sb.append(OWNER_LINE).append(pc.uuid).append('\n');
        sb.append('[').append(ShortcutHelper.KEY_HOST_UUID).append("] ").append(pc.uuid).append('\n');
        if (pc.name != null && !pc.name.isEmpty()) {
            sb.append('[').append(ShortcutHelper.KEY_HOST_NAME).append("] ").append(pc.name).append('\n');
        }
        if (app.getAppUUID() != null && !app.getAppUUID().isEmpty()) {
            sb.append('[').append(ShortcutHelper.KEY_APP_UUID).append("] ").append(app.getAppUUID()).append('\n');
        }
        if (app.getAppId() != 0) {
            sb.append('[').append(ShortcutHelper.KEY_APP_ID).append("] ").append(app.getAppId()).append('\n');
        }
        sb.append('[').append(ShortcutHelper.KEY_APP_NAME).append("] ").append(app.getAppName().trim()).append('\n');
        return sb.toString();
    }

    /**
     * The game's name is the file's name (Cocoon shows it and finds its box art by it). When that
     * name is taken (the same game on two PCs), the PC's name follows it.
     */
    static String fileName(String game, String pcName, Set<String> taken) {
        String base = clean(game);
        if (base.isEmpty()) {
            base = "Game";
        }
        String file = base + EXTENSION;
        if (!taken.contains(file.toLowerCase(Locale.ROOT))) {
            return file;
        }
        String pc = clean(pcName != null ? pcName : "");
        String withPc = base + " (" + (pc.isEmpty() ? "PC" : pc) + ")";
        file = withPc + EXTENSION;
        for (int n = 2; taken.contains(file.toLowerCase(Locale.ROOT)); n++) {
            file = withPc + " " + n + EXTENSION;
        }
        return file;
    }

    /** A name a file can have: no slashes or other reserved characters, not too long. */
    static String clean(String name) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (ch < 0x20 || "\\/:*?\"<>|".indexOf(ch) >= 0) {
                sb.append(' ');
            }
            else {
                sb.append(ch);
            }
        }
        String out = sb.toString().replaceAll("\\s+", " ").trim();
        while (out.endsWith(".")) {
            out = out.substring(0, out.length() - 1).trim();
        }
        return out.length() > 100 ? out.substring(0, 100).trim() : out;
    }

    private static String signature(Uri tree, ComputerDetails pc, List<NvApp> apps) {
        StringBuilder sb = new StringBuilder(tree.toString()).append('|').append(pc.name);
        for (NvApp app : apps) {
            sb.append('|').append(app.getAppId()).append(':').append(app.getAppUUID()).append(':').append(app.getAppName());
        }
        return Integer.toHexString(sb.toString().hashCode()) + ":" + apps.size();
    }
}
