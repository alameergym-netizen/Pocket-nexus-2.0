package com.limelight.pocket.keyboard;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * What was copied, so it can be pasted again: for an hour, in memory only, unless it is pinned
 * (those are kept, on the handheld). What an app marks as private, a password say, can be pasted
 * while it is still on Android's own clipboard, shows as dots, and is never kept here.
 */
public final class Clips {
    static final long KEEP_MS = 60 * 60 * 1000L;
    /** Copied this lately, it is offered over the keys. */
    static final long FRESH_MS = 3 * 60 * 1000L;
    private static final int MOST = 24;
    static final int MOST_PINNED = 40;
    /** Longer than this is not kept (Android's clipboard still has it). */
    static final int LONGEST = 20000;

    public static final class Clip {
        public final String text;
        final long at;
        final boolean hidden;
        /** It came from the PC. */
        final boolean pc;
        boolean pinned;

        Clip(String text, long at, boolean hidden, boolean pc, boolean pinned) {
            this.text = text;
            this.at = at;
            this.hidden = hidden;
            this.pc = pc;
            this.pinned = pinned;
        }
    }

    /** The newest first. */
    private final List<Clip> clips = new ArrayList<>();
    private Clip newest;
    private boolean offered;

    /** Something was copied (or is found on the clipboard, copied at that time). */
    void copied(String text, boolean hidden, boolean pc, long at) {
        if (text.trim().isEmpty() || (newest != null && newest.text.equals(text) && at - newest.at < 1000)) {
            return;
        }
        boolean pinned = false;
        for (Iterator<Clip> i = clips.iterator(); i.hasNext(); ) {
            Clip c = i.next();
            if (c.hidden || c.text.equals(text)) {
                // Private ones never outlast the clipboard; one copied again comes to the front
                pinned |= c.pinned && c.text.equals(text);
                i.remove();
            }
        }
        Clip clip = new Clip(text, at, hidden, pc, pinned);
        newest = clip;
        offered = false;
        if (text.length() <= LONGEST) {
            clips.add(0, clip);
        }
        int loose = 0;
        for (Iterator<Clip> i = clips.iterator(); i.hasNext(); ) {
            if (!i.next().pinned && ++loose > MOST) {
                i.remove();
            }
        }
    }

    /** The clipboard was emptied. */
    void emptied() {
        newest = null;
        for (Iterator<Clip> i = clips.iterator(); i.hasNext(); ) {
            if (i.next().hidden) {
                i.remove();
            }
        }
    }

    /** What the page shows: the newest first, then the pinned ones that are older than that. */
    List<Clip> shown(long now) {
        for (Iterator<Clip> i = clips.iterator(); i.hasNext(); ) {
            Clip c = i.next();
            if (!c.pinned && now - c.at > KEEP_MS) {
                i.remove();
            }
        }
        List<Clip> all = new ArrayList<>();
        for (Clip c : clips) {
            if (c.pinned) {
                all.add(c);
            }
        }
        int first = 0;
        for (Clip c : clips) {
            // (the one just copied is what the page is opened for: it leads, pinned or not)
            if (!c.pinned) {
                all.add(c == newest && now - c.at < FRESH_MS ? first++ : all.size(), c);
            }
        }
        return all;
    }

    /** Copied just now and not pasted yet; null: nothing. */
    Clip fresh(long now) {
        return newest != null && !offered && now - newest.at < FRESH_MS && now >= newest.at - 1000 ? newest : null;
    }

    /** It was pasted: it is not offered again (the page still has it). */
    void passed() {
        offered = true;
    }

    /** Pinned (or let go again). A private one can't be. */
    void pin(Clip clip) {
        int pinned = 0;
        for (Clip c : clips) {
            pinned += c.pinned ? 1 : 0;
        }
        if (!clip.hidden && (clip.pinned || pinned < MOST_PINNED)) {
            clip.pinned = !clip.pinned;
        }
    }

    void remove(Clip clip) {
        clips.remove(clip);
        if (clip == newest) {
            offered = true;
        }
    }

    /** Everything that is not pinned goes. */
    void clear() {
        for (Iterator<Clip> i = clips.iterator(); i.hasNext(); ) {
            if (!i.next().pinned) {
                i.remove();
            }
        }
        offered = true;
    }

    /** The pinned ones, to be written down. */
    String save() {
        JSONArray all = new JSONArray();
        for (Clip c : clips) {
            if (c.pinned) {
                all.put(c.text);
            }
        }
        return all.toString();
    }

    void load(String saved) {
        try {
            JSONArray all = new JSONArray(saved);
            for (int i = 0; i < all.length(); i++) {
                clips.add(new Clip(all.getString(i), 0, false, false, true));
            }
        } catch (JSONException ignored) {
            // (nothing was pinned yet)
        }
    }
}
