package com.limelight.pocket.keyboard;

import android.content.Context;
import android.graphics.Paint;
import android.os.Build;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The emoji page: its groups (only what this Android can draw), and the ones you used last. */
final class Emoji {
    /** Stands for the ones used last. */
    static final String RECENT = "\uD83D\uDD58";
    private static final String KEY_RECENT = "recent_emoji";
    private static final int MOST_RECENT = 24;
    private static final List<String> FIRST = Arrays.asList(
            "\uD83D\uDE02", "\u2764\uFE0F", "\uD83D\uDD25", "\uD83D\uDC4D", "\uD83D\uDE4F", "\uD83D\uDE0D",
            "\uD83D\uDE2D", "\uD83D\uDE0E", "\uD83C\uDFAE", "\uD83C\uDFC6", "\uD83D\uDC80", "\uD83D\uDE34");

    static final class Group {
        /** What stands for it at the top. */
        final String sign;
        final List<String> all;

        Group(String sign, List<String> all) {
            this.sign = sign;
            this.all = all;
        }
    }

    private static List<Group> groups;

    private Emoji() {
    }

    static synchronized List<Group> groups(Context context) {
        if (groups == null) {
            List<Group> found = new ArrayList<>();
            List<Group> every = new ArrayList<>();
            Paint paint = new Paint();
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    context.getAssets().open("keyboard/emoji.txt"), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    if (line.isEmpty() || line.charAt(0) == '#') {
                        continue;
                    }
                    List<String> all = new ArrayList<>();
                    for (String one : line.trim().split(" ")) {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || paint.hasGlyph(one)) {
                            all.add(one);
                        }
                    }
                    if (!all.isEmpty()) {
                        found.add(new Group(all.get(0), all));
                    }
                    List<String> whole = Arrays.asList(line.trim().split(" "));
                    every.add(new Group(whole.get(0), whole));
                }
            } catch (IOException ignored) {
                // (they are part of the app)
            }
            // (none at all: this Android can't say what it can draw)
            groups = Collections.unmodifiableList(found.isEmpty() ? every : found);
        }
        return groups;
    }

    static List<String> recent(Context context) {
        String saved = PocketKeyboardService.own(context).getString(KEY_RECENT, "");
        List<String> all = new ArrayList<>(saved.isEmpty() ? FIRST : Arrays.asList(saved.split(" ")));
        // (so the first row is always full)
        for (String one : FIRST) {
            if (all.size() < FIRST.size() && !all.contains(one)) {
                all.add(one);
            }
        }
        return all;
    }

    static void used(Context context, String one) {
        List<String> all = recent(context);
        all.remove(one);
        all.add(0, one);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(MOST_RECENT, all.size()); i++) {
            b.append(i > 0 ? " " : "").append(all.get(i));
        }
        PocketKeyboardService.own(context).edit().putString(KEY_RECENT, b.toString()).apply();
    }
}
