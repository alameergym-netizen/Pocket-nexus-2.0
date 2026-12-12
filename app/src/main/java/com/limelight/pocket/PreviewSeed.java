package com.limelight.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.Locale;

/**
 * For the screenshots the build takes on an Android emulator: settings read from a file the
 * build puts in this app's own folder.
 * Only ever runs on an emulator; on a real handheld it does nothing.
 *
 * seed.txt, one instruction per line (tab separated):
 *   pref  bool|int|string  key  value
 */
public final class PreviewSeed {
    private PreviewSeed() {}

    public static boolean isEmulator() {
        String hw = Build.HARDWARE != null ? Build.HARDWARE.toLowerCase(Locale.ROOT) : "";
        return hw.contains("ranchu") || hw.contains("goldfish");
    }

    /**
     * On the emulator the boot only plays when a seed asks for it (pocket_preview_boot): its
     * software GPU can't take it, and the app's very first start comes before any seed.
     */
    public static boolean skipsBoot(Context context) {
        return isEmulator() && !PocketPrefs.prefs(context).getBoolean("pocket_preview_boot", false);
    }

    public static void apply(Context context) {
        if (!isEmulator()) {
            return;
        }
        File base = context.getExternalFilesDir(null);
        if (base == null) {
            return;
        }
        File dir = new File(base, "preview");
        File seed = new File(dir, "seed.txt");
        if (!seed.exists()) {
            return;
        }
        SharedPreferences.Editor e = PocketPrefs.prefs(context).edit();
        try (BufferedReader r = new BufferedReader(new FileReader(seed))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.split("\t", -1);
                if (p.length < 2) {
                    continue;
                }
                switch (p[0]) {
                    case "pref":
                        if (p.length >= 4) {
                            if ("bool".equals(p[1])) {
                                e.putBoolean(p[2], Boolean.parseBoolean(p[3]));
                            }
                            else if ("set".equals(p[1])) {
                                e.putStringSet(p[2], new java.util.HashSet<>(java.util.Arrays.asList(p[3].split(","))));
                            }
                            else if ("int".equals(p[1])) {
                                e.putInt(p[2], Integer.parseInt(p[3]));
                            }
                            else {
                                e.putString(p[2], p[3]);
                            }
                        }
                        break;
                    default:
                        break;
                }
            }
        } catch (IOException | RuntimeException ignored) {
        }
        e.commit();
        //noinspection ResultOfMethodCallIgnored
        seed.renameTo(new File(dir, "seed.done"));
    }

}
