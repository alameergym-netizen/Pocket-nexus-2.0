package com.limelight.pocket.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.nvstream.http.NvApp;

import java.util.ArrayList;
import java.util.List;

/**
 * The start screen's pinned games (from any PC), as the library's own cards, fed into a
 * {@link CarouselAdapter} so they get the same focus lens, sounds and buttons.
 */
public class PinnedGamesAdapter extends BaseAdapter {

    /** One pinned game as the row shows it. */
    public static final class Entry {
        public final String uuid;
        public final String pcName;
        public final NvApp app;
        public final boolean running;

        public Entry(String uuid, String pcName, NvApp app, boolean running) {
            this.uuid = uuid;
            this.pcName = pcName;
            this.app = app;
            this.running = running;
        }

        boolean sameAs(Entry o) {
            return o != null && o.uuid.equals(uuid) && o.app.getAppId() == app.getAppId() && o.running == running
                    && String.valueOf(o.app.getAppName()).equals(String.valueOf(app.getAppName()));
        }
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final List<Entry> entries = new ArrayList<>();

    public PinnedGamesAdapter(Context context) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
    }

    /** The row's games; nothing is redrawn when they are the same as before (then false). */
    public boolean set(List<Entry> list) {
        boolean same = list.size() == entries.size();
        for (int i = 0; same && i < list.size(); i++) {
            same = list.get(i).sameAs(entries.get(i));
        }
        if (same) {
            return false;
        }
        entries.clear();
        entries.addAll(list);
        notifyDataSetChanged();
        return true;
    }

    /** Where this game is in the row, or -1. */
    public int indexOf(String uuid, int appId) {
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            if (e.app.getAppId() == appId && e.uuid.equalsIgnoreCase(uuid)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public int getCount() {
        return entries.size();
    }

    @Override
    public Entry getItem(int position) {
        return entries.get(position);
    }

    @Override
    public long getItemId(int position) {
        Entry e = entries.get(position);
        return ((long) e.uuid.hashCode() << 32) ^ (e.app.getAppId() & 0xFFFFFFFFL);
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View card = convertView;
        if (card == null) {
            card = inflater.inflate(R.layout.app_grid_item, parent, false);
            PocketFonts.dress(card);
        }
        Entry entry = entries.get(position);
        final ImageView image = card.findViewById(R.id.grid_image);
        final TextView text = card.findViewById(R.id.grid_text);
        ImageView badge = card.findViewById(R.id.grid_overlay);
        final String uuid = entry.uuid;
        final int appId = entry.app.getAppId();
        final String name = entry.app.getAppName();
        final String tag = uuid + ":" + appId;
        text.setText(name);
        if (badge != null) {
            badge.setImageResource(R.drawable.ic_pocket_playing);
            badge.setVisibility(entry.running ? View.VISIBLE : View.GONE);
        }
        card.setContentDescription(entry.pcName.isEmpty() ? name : name + ", " + entry.pcName);
        if (tag.equals(image.getTag()) && image.getDrawable() != null) {
            // Same game as before (a refresh): leave the art alone
            return card;
        }
        image.setTag(tag);
        Bitmap art = HeroArt.cachedCard(context, uuid, appId, name);
        if (art != null) {
            image.setImageBitmap(art);
            text.setVisibility(View.GONE);
        }
        else {
            // Decoded off the main thread, then faded in (no stutter while the row appears)
            image.setImageDrawable(null);
            text.setVisibility(View.VISIBLE);
            HeroArt.loadCardAsync(context, uuid, appId, name, bitmap -> {
                if (!tag.equals(image.getTag())) {
                    return;
                }
                image.setImageBitmap(bitmap);
                text.setVisibility(bitmap == null ? View.VISIBLE : View.GONE);
                if (bitmap != null && com.limelight.pocket.PocketPrefs.animationsEnabled(context)) {
                    image.setAlpha(0f);
                    image.animate().alpha(1f).setDuration(220).start();
                }
            });
        }
        return card;
    }
}
