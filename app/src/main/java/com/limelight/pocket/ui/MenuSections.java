package com.limelight.pocket.ui;

import android.content.Context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Sets a game's or a PC's options out under headings: what belongs together stands together, in
 * the same order everywhere, whichever part of the app brought an option.
 */
public final class MenuSections {

    private MenuSections() {
    }

    /**
     * Each section is its heading followed by its options in order, all as string ids; an option
     * with a name in it ("Play %1$s") is known by the words before the name. What no section
     * names comes at the end of the last one, and a menu that would get a single heading gets none.
     */
    public static List<StreamMenuView.Item> arrange(Context c, List<StreamMenuView.Item> items, int[]... sections) {
        if (sections == null || sections.length == 0) {
            return items;
        }
        int[] section = new int[items.size()];
        Arrays.fill(section, -1);
        int[] place = new int[items.size()];
        // The same words first, then those with a name in them ("Play" isn't "Play %1$s")
        for (int pass = 0; pass < 2; pass++) {
            for (int s = 0; s < sections.length; s++) {
                for (int p = 1; p < sections[s].length; p++) {
                    String words = c.getString(sections[s][p]);
                    int name = words.indexOf("%1$");
                    if (pass == 0 ? name >= 0 : name <= 0) {
                        continue;
                    }
                    for (int i = 0; i < items.size(); i++) {
                        String title = items.get(i).title;
                        if (section[i] < 0 && title != null && (pass == 0 ? title.equals(words)
                                : title.startsWith(words.substring(0, name)))) {
                            section[i] = s;
                            place[i] = p;
                        }
                    }
                }
            }
        }
        List<StreamMenuView.Item> out = new ArrayList<>();
        int headings = 0;
        for (int s = 0; s < sections.length; s++) {
            List<StreamMenuView.Item> here = new ArrayList<>();
            for (int p = 1; p < sections[s].length; p++) {
                for (int i = 0; i < items.size(); i++) {
                    if (section[i] == s && place[i] == p) {
                        here.add(items.get(i));
                    }
                }
            }
            if (s == sections.length - 1) {
                for (int i = 0; i < items.size(); i++) {
                    if (section[i] < 0) {
                        here.add(items.get(i));
                    }
                }
            }
            if (!here.isEmpty()) {
                out.add(StreamMenuView.Item.header(c.getString(sections[s][0])));
                out.addAll(here);
                headings++;
            }
        }
        if (headings == 1) {
            out.remove(0);
        }
        return out;
    }
}
