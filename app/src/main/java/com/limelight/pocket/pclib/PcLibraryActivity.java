package com.limelight.pocket.pclib;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.nvstream.http.NvApp;
import com.limelight.pocket.ConsoleActivity;
import com.limelight.pocket.PcCompanion;
import com.limelight.pocket.PocketPrefs;
import com.limelight.pocket.PocketSounds;
import com.limelight.pocket.ui.AnchoredLayoutManager;
import com.limelight.pocket.ui.CardTag;
import com.limelight.pocket.ui.CarouselAdapter;
import com.limelight.pocket.ui.EmptyState;
import com.limelight.pocket.ui.FilterBar;
import com.limelight.pocket.ui.GamePane;
import com.limelight.pocket.ui.GhostCards;
import com.limelight.pocket.ui.HeroFocus;
import com.limelight.pocket.ui.KeyArtStage;
import com.limelight.pocket.ui.LevelBar;
import com.limelight.pocket.ui.LibraryLayout;
import com.limelight.pocket.ui.MenuSections;
import com.limelight.pocket.ui.PlaceholderArt;
import com.limelight.pocket.ui.PocketIcons;
import com.limelight.pocket.ui.PocketMotion;
import com.limelight.pocket.ui.PocketUi;
import com.limelight.pocket.ui.RemoteImages;
import com.limelight.pocket.ui.StreamMenuView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The PC's own game library, console style: every game Pocket Nexus PC finds on the PC (Steam,
 * Epic, GOG) and, with a linked Steam account, the games owned but not installed there.
 * A plays (through Apollo's entry for the game, else Apollo's Desktop with the PC starting the
 * game), a game that isn't installed can be installed on the PC from here.
 *
 * Everything is one button away, on the bar over the games (see FilterBar): L2 / R2 go through
 * the filters, R1 changes the order, X searches. The covers stand beside a pane of glass that
 * tells about the one you are on; SELECT has the other layouts. The stream itself is started by
 * the screen that opened this one (it returns the Apollo app to start).
 */
public class PcLibraryActivity extends ConsoleActivity implements CarouselAdapter.Listener {

    public static final int REQUEST = 7302;
    public static final String EXTRA_UUID = "pocket.pclib.uuid";
    public static final String EXTRA_PC_NAME = "pocket.pclib.pcName";
    public static final String EXTRA_HOST = "pocket.pclib.host";
    /** Result: the Apollo app to stream (its id). */
    public static final String RESULT_APP_ID = "pocket.pclib.startAppId";

    private static final long POLL_MS = 4000;
    private static final long ART_SETTLE_MS = 160;
    /** Set once this screen has opened with its covers and pane (after that its layout is yours). */
    private static final String KEY_COVERS_SHOWN = "pocket_pclib_covers_shown";
    private static final String STATE_FILTER = "pocket.pclib.filter";
    private static final String STATE_QUERY = "pocket.pclib.query";
    private static final String STATE_GAME = "pocket.pclib.game";

    public static void open(Activity from, String uuid, String pcName, String host) {
        Intent intent = new Intent(from, PcLibraryActivity.class);
        intent.putExtra(EXTRA_UUID, uuid);
        intent.putExtra(EXTRA_PC_NAME, pcName);
        intent.putExtra(EXTRA_HOST, host);
        from.startActivityForResult(intent, REQUEST);
    }

    private String uuid;
    private String pcName;
    private String host;
    private RecyclerView carousel;
    private CarouselAdapter carouselAdapter;
    private final GamesAdapter adapter = new GamesAdapter();
    private List<PcGame> all = new ArrayList<>();
    private int filter = PcGame.FILTER_ALL;
    /** What was typed in the search (X), "" for none. */
    private String query = "";
    private int status = -1;
    private String statusDetail = "";
    private boolean loaded;
    private boolean showingCachedLibrary;
    private boolean loading;
    private boolean resumed;
    private int artVersion = com.limelight.pocket.PocketArt.version();
    private KeyArtStage keyArt;
    private FilterBar bar;
    /** The game beside a grid or a list (null: the games are on a shelf, under the hero). */
    private GamePane pane;
    private GhostCards ghosts;
    private EmptyState nothing;
    private int[] shownFilters = {PcGame.FILTER_ALL};
    private boolean mixedStores;
    /** This handheld's own records of the PC's games: a game's name -> its Apollo id. */
    private final Map<String, Integer> apolloIds = new HashMap<>();
    private int heroPos = -1;
    private String heroKey;
    private String focusKey;
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Names of games from other stores -> the Steam app id to borrow their art from ("" none). */
    private static final Map<String, String> ART_IDS = new HashMap<>();

    private final Runnable poll = () -> load(false);

    private final Runnable artTask = new Runnable() {
        @Override
        public void run() {
            PcGame g = gameAt(heroPos);
            if (g == null || isFinishing()) {
                return;
            }
            if (pane != null) {
                pane.expect(coverOf(heroPos), shownName(g));
            }
            showArt(g);
        }
    };

    @Override
    protected boolean allowsAutoResume() {
        return false;
    }

    /** This section's layout is its own (changing another section's leaves it alone). */
    @Override
    protected String layoutScope() {
        return "pclib";
    }

    /** Smaller than the library's: the bar over it needs the room. */
    @Override
    protected float heroLogoDp() {
        return 66f;
    }

    /**
     * The first time after this screen got its covers beside a pane, it opens with them; SELECT
     * changes the layout, and it stays as it was left from then on.
     */
    private void openInCovers() {
        android.content.SharedPreferences prefs = PocketPrefs.prefs(this);
        if (prefs.getBoolean(KEY_COVERS_SHOWN, false)) {
            return;
        }
        PocketPrefs.setLayoutScope(layoutScope());
        PocketPrefs.setLibraryLayout(this, LibraryLayout.MODE_GRID, LibraryLayout.STYLE_COVER);
        prefs.edit().putBoolean(KEY_COVERS_SHOWN, true).apply();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_FILTER, filter);
        out.putString(STATE_QUERY, query);
        out.putString(STATE_GAME, focusKey);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        openInCovers();
        super.onCreate(savedInstanceState);
        uuid = getIntent().getStringExtra(EXTRA_UUID);
        pcName = getIntent().getStringExtra(EXTRA_PC_NAME);
        host = getIntent().getStringExtra(EXTRA_HOST);
        if (uuid == null || host == null) {
            finish();
            return;
        }
        if (pcName == null) {
            pcName = "";
        }
        if (savedInstanceState != null) {
            // Built again (another layout or look): the same filter, search and game
            int f = savedInstanceState.getInt(STATE_FILTER, PcGame.FILTER_ALL);
            filter = f >= 0 && f < PcGame.FILTER_COUNT ? f : PcGame.FILTER_ALL;
            query = savedInstanceState.getString(STATE_QUERY, "");
            focusKey = savedInstanceState.getString(STATE_GAME);
        }
        setContentView(R.layout.activity_app_view);

        TextView title = findViewById(R.id.appListText);
        if (title != null) {
            // "< PC games · the PC's name": B (or L1) goes back to its apps
            String games = getString(R.string.pocket_tab_pc_games);
            title.setText(pcName.isEmpty() ? games : games + "  ·  " + pcName);
        }
        // The library's own buttons don't belong here; its PC games button adds a PC app here
        hide(R.id.profilesButton);
        TextView addApp = findViewById(R.id.pocketPcLibraryButton);
        if (addApp != null) {
            addApp.setText(R.string.pocket_pclib_add_app_short);
            addApp.setOnClickListener(v -> addPcApp());
        }
        addBar();

        carousel = findViewById(R.id.pocketAppCarousel);
        carousel.setLayoutManager(new AnchoredLayoutManager(this));
        carousel.setItemAnimator(null);
        carouselAdapter = new CarouselAdapter(adapter, this, 14);
        carousel.setAdapter(carouselAdapter);
        LibraryLayout.apply(this, carousel);
        // (what the hero called the games is on the bar now; a word on a saved list stays, up here)
        LibraryLayout.moveSection(this);
        pane = GamePane.of(this);
        keyArt = KeyArtStage.find(this);
        heroFocus = HeroFocus.install(this, new HeroFocus.Host() {
            @Override
            public boolean heroCanLift() {
                return carousel != null && carousel.hasFocus();
            }

            @Override
            public void heroPlay() {
                PcGame g = gameAt(heroPos);
                if (g != null) {
                    primary(g);
                }
            }
        }, R.id.appFragmentContainer);

        updateHints();

        List<PcGame> cached = PcLibrary.cached(uuid);
        if (cached != null) {
            // A cached list is not proof that the companion is reachable or paired.
            status = PcLibrary.NO_HELPER;
            showingCachedLibrary = true;
            show(cached);
        }
        else {
            updateNote();
            showWaiting();
        }
        load(false);
    }

    /** The filters, the order and the search, over the games in every layout. */
    private void addBar() {
        bar = new FilterBar(this, new FilterBar.Host() {
            @Override
            public void onFilter(int f) {
                setFilter(f, Integer.signum(f - filter));
            }

            @Override
            public void onOrder() {
                nextOrder();
            }

            @Override
            public void onSearch() {
                onButtonX();
            }

            @Override
            public void onClearSearch() {
                PocketSounds.play(PcLibraryActivity.this, PocketSounds.BACK);
                search("");
            }
        });
        ViewGroup main = findViewById(R.id.pocketMain);
        main.addView(bar, 1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        wearGlass(bar);
        bar.setOrder(orderLabel(order()), false);
        bar.setQuery(query);
        updateBar(new int[PcGame.FILTER_COUNT]);
    }

    private void updateHints() {
        Hint back = hintB(this, query.isEmpty() ? R.string.pocket_hint_back : R.string.pocket_hint_clear);
        if (nothing != null && nothing.getVisibility() == View.VISIBLE) {
            setHints(hintA(this, R.string.pocket_hint_select), back);
            return;
        }
        setHints(hintA(this, R.string.pocket_hint_play),
                hintY(this, R.string.pocket_hint_options),
                hintSelect(this, R.string.pocket_layout_hint), back);
    }

    /** The hero (or the pane) with just a line of text: no Play, nothing about a game. */
    private void heroIdle(String text) {
        TextView title = findViewById(R.id.pocketHeroTitle);
        if (title != null) {
            title.animate().alpha(1f).translationX(0f).setStartDelay(0).setDuration(0).withEndAction(null).start();
            title.setVisibility(View.VISIBLE);
            title.setMaxLines(2);
            title.setText(text);
        }
        hide(R.id.pocketHeroPlay);
        hide(R.id.pocketHeroSubtitle);
        hide(R.id.pocketHeroPlaytime);
        hide(R.id.pocketHeroLogo);
        if (pane != null) {
            pane.clear();
        }
        if (keyArt != null) {
            keyArt.show(null);
        }
    }

    // ---- Nothing to show ------------------------------------------------------------------------

    /** The games, or what stands in their place, in view. */
    private void gamesInView(boolean on) {
        View hero = findViewById(R.id.pocketHero);
        if (pane != null) {
            pane.setVisibility(on ? View.VISIBLE : View.GONE);
        }
        else if (hero != null) {
            hero.setVisibility(on ? View.VISIBLE : View.GONE);
        }
        carousel.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        if (nothing != null) {
            nothing.setVisibility(on ? View.GONE : View.VISIBLE);
        }
        updateHints();
    }

    /** Nothing is known yet: the outlines of the covers while the PC is asked. */
    private void showWaiting() {
        gamesInView(true);
        if (ghosts == null) {
            ghosts = GhostCards.over(this);
        }
        heroIdle(getString(R.string.pocket_pclib_loading));
    }

    private void ghostsLeave() {
        if (ghosts != null) {
            ghosts.leave();
            ghosts = null;
        }
    }

    /** What the words in the games' place are about now (a refresh that changes nothing leaves them). */
    private String nothingFor;

    /** No games: why there are none, and what can be done about it, where they would be. */
    private void showNothing() {
        ghostsLeave();
        String about = status + "|" + filter + "|" + all.isEmpty() + "|" + query;
        if (nothing != null && nothing.getVisibility() == View.VISIBLE && about.equals(nothingFor)) {
            return;
        }
        nothingFor = about;
        if (nothing == null) {
            ViewGroup holder = findViewById(R.id.appFragmentContainer);
            nothing = new EmptyState(this);
            float d = getResources().getDisplayMetrics().density;
            int width = Math.min(Math.round(430 * d), getResources().getDisplayMetrics().widthPixels - Math.round(48 * d));
            holder.addView(nothing, new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            wearGlass(nothing);
        }
        if (all.isEmpty() && status != PcLibrary.OK) {
            // The PC couldn't be asked
            boolean link = status == PcLibrary.NOT_LINKED;
            nothing.say(link ? "LOCK" : "DESKTOP",
                    getString(link ? R.string.pocket_pclib_link_title : status == PcLibrary.NO_HELPER
                            ? R.string.pocket_pclib_no_helper_short : R.string.pocket_pclib_helper_title),
                    status == PcLibrary.NO_HELPER ? getString(R.string.pocket_pclib_no_helper_body) : statusText());
            if (link) {
                nothing.button(getString(R.string.pocket_companion_pin_menu), this::askPin);
            }
            nothing.button(getString(R.string.pocket_pclib_try_again), this::tryAgain);
            nothing.button(getString(R.string.pocket_pclib_more_help), this::explainHelper);
        }
        else if (!query.isEmpty()) {
            nothing.say("SEARCH", getString(R.string.pocket_pclib_none_found_title, query),
                    getString(R.string.pocket_pclib_none_found_body));
            nothing.button(getString(R.string.pocket_pclib_search_again), this::onButtonX);
            nothing.button(getString(R.string.pocket_pclib_search_clear), () -> search(""));
        }
        else if (filter == PcGame.FILTER_HIDDEN) {
            nothing.say("EYE", getString(R.string.pocket_pclib_none_hidden_title), getString(R.string.pocket_pclib_none_hidden));
            nothing.button(getString(R.string.pocket_pclib_show_all), () -> setFilter(PcGame.FILTER_ALL, -1));
        }
        else if (filter != PcGame.FILTER_ALL) {
            nothing.say("GAMEPAD", getString(R.string.pocket_pclib_none_here), getString(R.string.pocket_pclib_none_here_body));
            nothing.button(getString(R.string.pocket_pclib_show_all), () -> setFilter(PcGame.FILTER_ALL, -1));
        }
        else {
            nothing.say("GAMEPAD", getString(R.string.pocket_pclib_none_title), getString(R.string.pocket_pclib_none_body));
            nothing.button(getString(R.string.pocket_pclib_add_app), this::addPcApp);
            nothing.button(getString(R.string.pocket_pclib_refresh), () -> {
                showToast(R.string.pocket_pclib_refreshing);
                load(true);
            });
        }
        heroIdle("");
        gamesInView(false);
        PocketMotion.arrive(nothing, 0, 0, 14, 0.98f);
        if (!isConsolePanelShowing()) {
            nothing.post(nothing::focus);
        }
    }

    private void tryAgain() {
        if (loading) {
            return;
        }
        loaded = false;
        showWaiting();
        load(false);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // Back on this screen with nothing focused (a dialog, a refresh): the hero's game again
        if (hasFocus && carousel != null && !carousel.hasFocus() && !isConsolePanelShowing()) {
            if (adapter.getCount() > 0) {
                focusAt(heroPos >= 0 && heroPos < adapter.getCount() ? heroPos : 0);
            }
            else if (nothing != null && nothing.getVisibility() == View.VISIBLE && !nothing.hasFocus()) {
                nothing.focus();
            }
        }
    }

    private void hide(int id) {
        View v = findViewById(id);
        if (v != null) {
            v.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (artVersion != com.limelight.pocket.PocketArt.version()) {
            // Art picked on the art screen
            artVersion = com.limelight.pocket.PocketArt.version();
            refreshArt();
        }
        if (loaded && anyBusy()) {
            handler.removeCallbacks(poll);
            handler.postDelayed(poll, 800);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        handler.removeCallbacks(poll);
        handler.removeCallbacks(artTask);
    }

    // ---- Loading ----------------------------------------------------------------------------

    private void load(boolean refreshAccount) {
        if (loading) {
            return;
        }
        loading = true;
        updateNote();
        PcLibrary.load(this, host, uuid, refreshAccount, result -> {
            loading = false;
            if (isFinishing() || isDestroyed()) {
                return;
            }
            loaded = true;
            status = result.status;
            statusDetail = result.detail != null ? result.detail : "";
            List<PcGame> lastComplete = result.status == PcLibrary.NO_HELPER ? PcLibrary.cached(uuid) : null;
            showingCachedLibrary = lastComplete != null || result.cached;
            // Never replace the visible complete library with a partial response on transport failure.
            // Do not fall back to the old list after an explicit auth or compatibility error.
            List<PcGame> visible = lastComplete != null ? lastComplete : result.games;
            show(visible);
            handler.removeCallbacks(poll);
            if (anyBusy() && resumed) {
                handler.postDelayed(poll, POLL_MS);
            }
        });
    }

    private boolean anyBusy() {
        for (PcGame g : all) {
            if (g.isBusy()) {
                return true;
            }
        }
        return false;
    }

    /** Puts a new list up, keeping the focus on the same game when it is still there. */
    private void show(List<PcGame> games) {
        for (PcGame g : games) {
            if (g.artSteamId.isEmpty()) {
                String known = ART_IDS.get(PcGame.normalize(g.name));
                if (known != null) {
                    g.artSteamId = known;
                }
            }
        }
        all = games;
        rememberApolloIds();
        String keep = focusKey;
        java.util.Set<String> hidden = HiddenGames.get(this, uuid);
        List<PcGame> found = PcGame.search(all, query);
        int[] counts = PcGame.counts(found, hidden);
        shownFilters = PcGame.shownFilters(counts, filter);
        List<PcGame> shown = new ArrayList<>(PcGame.filter(found, filter, hidden));
        PcGame.sort(shown, order());
        mixedStores = PcGame.mixedStores(shown);
        adapter.set(shown);
        updateBar(counts);
        updateNote();
        if (shown.isEmpty()) {
            heroPos = -1;
            heroKey = null;
            if (all.isEmpty() && !loaded) {
                showWaiting();
            }
            else {
                showNothing();
            }
            return;
        }
        ghostsLeave();
        if (carousel.getVisibility() != View.VISIBLE) {
            gamesInView(true);
        }
        int target = 0;
        if (keep != null) {
            for (int i = 0; i < shown.size(); i++) {
                if (shown.get(i).key().equals(keep)) {
                    target = i;
                    break;
                }
            }
        }
        if (carousel.hasFocus() && heroPos == target) {
            // Same game, new details (an install moving on)
            updateHero(target, false);
            return;
        }
        focusAt(target);
    }

    /** Which Apollo app is which game, for what this handheld knows about it itself (its own play time). */
    private void rememberApolloIds() {
        apolloIds.clear();
        for (com.limelight.pocket.RecentGames.Game r : com.limelight.pocket.RecentGames.forPc(this, uuid, 100000)) {
            String name = PcGame.normalize(r.app.getAppName());
            if (!name.isEmpty() && !apolloIds.containsKey(name)) {
                apolloIds.put(name, r.app.getAppId());
            }
        }
    }

    private int recordId(PcGame g) {
        Integer id = apolloIds.get(PcGame.normalize(g.name));
        return id != null ? id : pageId(g);
    }

    /** Minutes played: Steam's count, or what this handheld has counted itself. */
    private int minutesPlayed(PcGame g) {
        return g.playtimeMin > 0 ? g.playtimeMin
                : (int) Math.min(Integer.MAX_VALUE, PocketPrefs.getPlaytime(this, uuid, recordId(g)) / 60);
    }

    /** "Yesterday", "3 days ago", "Nov 12" ("" when it isn't known). */
    private String lastPlayed(PcGame g) {
        long at = Math.max(g.lastPlayed * 1000L, PocketPrefs.getLastPlayed(this, uuid, recordId(g)));
        return at <= 0 ? "" : android.text.format.DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(),
                android.text.format.DateUtils.DAY_IN_MILLIS, android.text.format.DateUtils.FORMAT_ABBREV_RELATIVE
                        | android.text.format.DateUtils.FORMAT_ABBREV_MONTH).toString();
    }

    private String statusText() {
        if (status == PcLibrary.ADDON_FAILED) {
            return getString(R.string.pocket_pclib_addon_failed, statusDetail);
        }
        return getString(statusMessage());
    }

    private int statusMessage() {
        switch (status) {
            case PcLibrary.NOT_LINKED:
                return R.string.pocket_pclib_not_linked;
            case PcLibrary.OLD_HELPER:
                return R.string.pocket_pclib_old_helper;
            case PcLibrary.NO_HELPER:
                return R.string.pocket_pclib_no_helper;
            default:
                return R.string.pocket_pclib_loading;
        }
    }

    private void focusAt(final int position) {
        carousel.scrollToPosition(position);
        focusWhenLaidOut(position, 0);
    }

    /** The card may not exist until the row has laid out: tries again for a few frames. */
    private void focusWhenLaidOut(final int position, final int attempt) {
        carousel.post(() -> {
            if (isFinishing() || position >= adapter.getCount()) {
                return;
            }
            RecyclerView.ViewHolder holder = carousel.findViewHolderForAdapterPosition(position);
            if (holder != null && holder.itemView.requestFocus()) {
                if (heroPos != position || heroKey == null) {
                    // The focus was on that card already, and the card is another game's now
                    updateHero(position, true);
                }
                return;
            }
            if (attempt < 6) {
                // Not laid out (or not focusable) yet: again a little later
                carousel.postDelayed(() -> focusWhenLaidOut(position, attempt + 1), attempt < 2 ? 16 : 120);
            }
            // The hero tells about the game meanwhile, whether the card has the focus or not
            if (heroPos != position) {
                updateHero(position, true);
            }
        });
    }

    private PcGame gameAt(int position) {
        return position >= 0 && position < adapter.getCount() ? adapter.getItem(position) : null;
    }

    // ---- The hero ---------------------------------------------------------------------------

    /** The chips: how many games each filter has, and which one is on. */
    private void updateBar(int[] counts) {
        String[] labels = new String[shownFilters.length];
        int[] games = new int[shownFilters.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = getString(filterLabel(shownFilters[i]));
            games[i] = counts[shownFilters[i]];
        }
        bar.setFilters(shownFilters, labels, games, filter);
    }

    /** Beside the screen's name: only that the list is a saved one, for as long as it is. */
    private void updateNote() {
        TextView note = findViewById(R.id.pocketSectionTitle);
        if (note == null) {
            return;
        }
        String text = !showingCachedLibrary ? ""
                : getString(loading || !loaded ? R.string.pocket_pclib_checking : R.string.pocket_pclib_saved);
        if (!text.contentEquals(note.getText())) {
            note.setText(text);
        }
        note.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private static int filterLabel(int filter) {
        switch (filter) {
            case PcGame.FILTER_INSTALLED:
                return R.string.pocket_pclib_filter_installed;
            case PcGame.FILTER_NOT_INSTALLED:
                return R.string.pocket_pclib_filter_not_installed;
            case PcGame.FILTER_STEAM:
                return R.string.pocket_pclib_filter_steam;
            case PcGame.FILTER_OTHER_STORES:
                return R.string.pocket_pclib_chip_other;
            case PcGame.FILTER_HIDDEN:
                return R.string.pocket_pclib_filter_hidden;
            default:
                return R.string.pocket_pclib_chip_all;
        }
    }

    /** The cover on a game's card (null: not on the screen, or none yet). */
    private Bitmap coverOf(int position) {
        RecyclerView.LayoutManager lm = carousel.getLayoutManager();
        View frame = lm != null && position >= 0 ? lm.findViewByPosition(position) : null;
        ImageView image = frame != null ? (ImageView) frame.findViewById(R.id.grid_image) : null;
        return image != null && image.getDrawable() instanceof BitmapDrawable
                ? ((BitmapDrawable) image.getDrawable()).getBitmap() : null;
    }

    private void updateHero(int position, boolean moved) {
        PcGame g = gameAt(position);
        if (g == null) {
            return;
        }
        int dir = heroPos < 0 ? 0 : Integer.signum(position - heroPos);
        TextView title = findViewById(R.id.pocketHeroTitle);
        if (title != null && title.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
            dir = -dir;
        }
        boolean newGame = !g.key().equals(heroKey);
        heroPos = position;
        heroKey = g.key();
        focusKey = g.key();

        if (title != null) {
            title.setMaxLines(pane != null ? 2 : 1);
            if (newGame) {
                PocketMotion.swapText(title, shownName(g), dir);
            }
        }
        showLogo(g, newGame);

        TextView subtitle = findViewById(R.id.pocketHeroSubtitle);
        if (subtitle != null) {
            String sub = aboutLine(g);
            if (pane != null && !g.isInstalled() && !g.isBusy()) {
                sub += "  ·  " + getString(R.string.pocket_pclib_filter_not_installed);
            }
            subtitle.setVisibility(View.VISIBLE);
            if (!sub.contentEquals(subtitle.getText())) {
                subtitle.setText(sub);
            }
        }
        TextView line = findViewById(R.id.pocketHeroPlaytime);
        if (line != null) {
            String played = PcGame.playtimeLabel(g.playtimeMin);
            String text = played.isEmpty() ? "" : getString(R.string.pocket_pclib_played, played);
            if (!g.isInstalled() && !g.isBusy()) {
                text = text.isEmpty() ? getString(R.string.pocket_pclib_not_on_pc)
                        : text + "  ·  " + getString(R.string.pocket_pclib_not_on_pc);
            }
            line.setText(text);
            line.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (pane != null) {
            pane.facts(PcGame.playtimeLabel(minutesPlayed(g)), lastPlayed(g));
            pane.progress(g.isBusy() ? Math.max(0, g.progress) : -1);
        }

        TextView play = findViewById(R.id.pocketHeroPlay);
        if (play != null) {
            String label = primaryLabel(g);
            if (label == null) {
                play.setVisibility(View.GONE);
            }
            else {
                PocketUi.stylePlayPill(play);
                play.setVisibility(View.VISIBLE);
                if (!label.contentEquals(play.getText())) {
                    play.setText(label);
                    if (moved && newGame) {
                        PocketMotion.bump(play);
                    }
                }
            }
        }

        handler.removeCallbacks(artTask);
        if (!newGame) {
            return;
        }
        if (moved && PocketPrefs.animationsEnabled(this)) {
            handler.postDelayed(artTask, ART_SETTLE_MS);
        }
        else {
            artTask.run();
        }
    }

    /** What A does, as the hero's button (null: nothing to do here). */
    private String primaryLabel(PcGame g) {
        if (g.isInstalled()) {
            return "▶  " + getString(R.string.pocket_hero_play);
        }
        if (g.isBusy()) {
            return "⬇  " + getString(R.string.pocket_pclib_installing, Math.max(0, g.progress));
        }
        if (g.installCommand() != null) {
            return "⬇  " + getString(R.string.pocket_pclib_install);
        }
        return null;
    }

    private void showLogo(final PcGame g, boolean newGame) {
        final ImageView logo = findViewById(R.id.pocketHeroLogo);
        final TextView title = findViewById(R.id.pocketHeroTitle);
        if (logo == null || title == null) {
            return;
        }
        setHeroGame(uuid, pageId(g));
        // A logo picked or found for it (any store) comes first
        if (com.limelight.pocket.PocketArt.has(this, uuid, pageId(g), com.limelight.pocket.PocketArt.LOGO)) {
            final String key = g.key();
            com.limelight.pocket.PocketArt.load(this, uuid, pageId(g), com.limelight.pocket.PocketArt.LOGO, bitmap -> {
                if (!key.equals(heroKey) || isFinishing()) {
                    return;
                }
                if (bitmap != null) {
                    logo.setImageBitmap(bitmap);
                    logo.setVisibility(View.VISIBLE);
                    title.setVisibility(View.GONE);
                }
            });
            return;
        }
        if (g.artSteamId.isEmpty()) {
            logo.setVisibility(View.GONE);
            title.setVisibility(View.VISIBLE);
            return;
        }
        final String key = g.key();
        String url = SteamParsers.logoUrl(g.artSteamId);
        int width = Math.round(340 * getResources().getDisplayMetrics().density);
        Bitmap hit = RemoteImages.cached(url, width);
        if (hit != null) {
            logo.setImageBitmap(hit);
            logo.setVisibility(View.VISIBLE);
            title.setVisibility(View.GONE);
            return;
        }
        if (newGame) {
            // The name shows until the logo arrives
            logo.setVisibility(View.GONE);
            title.setVisibility(View.VISIBLE);
        }
        RemoteImages.load(this, url, width, bitmap -> {
            if (!key.equals(heroKey) || isFinishing()) {
                return;
            }
            if (bitmap == null) {
                logo.setVisibility(View.GONE);
                title.setVisibility(View.VISIBLE);
                return;
            }
            logo.setImageBitmap(bitmap);
            if (logo.getVisibility() != View.VISIBLE) {
                logo.setVisibility(View.VISIBLE);
                title.setVisibility(View.GONE);
                if (PocketPrefs.animationsEnabled(this)) {
                    logo.setAlpha(0f);
                    logo.animate().alpha(1f).setDuration(260).start();
                }
            }
        });
    }

    private void showArt(final PcGame g) {
        if (keyArt == null) {
            return;
        }
        if (com.limelight.pocket.PocketArt.has(this, uuid, pageId(g), com.limelight.pocket.PocketArt.HERO)) {
            final String key = g.key();
            com.limelight.pocket.PocketArt.load(this, uuid, pageId(g), com.limelight.pocket.PocketArt.HERO, bitmap -> {
                if (key.equals(heroKey) && !isFinishing()) {
                    keyArt.show(bitmap);
                }
            });
            return;
        }
        if (g.artSteamId.isEmpty()) {
            keyArt.show(null);
            findArtId(g);
            scrape(g, false);
            return;
        }
        final String key = g.key();
        int width = getResources().getDisplayMetrics().widthPixels;
        RemoteImages.load(this, SteamParsers.heroUrl(g.artSteamId), width, bitmap -> {
            if (key.equals(heroKey) && !isFinishing()) {
                keyArt.show(bitmap);
            }
        });
    }

    /** A game from another store: Steam often has it too, and then its art can be borrowed. */
    private void findArtId(final PcGame g) {
        final String norm = PcGame.normalize(g.name);
        if (norm.isEmpty() || ART_IDS.containsKey(norm)) {
            return;
        }
        ART_IDS.put(norm, "");
        com.limelight.pocket.SteamSearch.searchSteam(g.name, results -> {
            String id = "";
            if (results != null) {
                for (com.limelight.pocket.SteamSearch.Candidate c : results) {
                    if (norm.equals(PcGame.normalize(c.name))) {
                        id = String.valueOf(c.id);
                        break;
                    }
                }
            }
            ART_IDS.put(norm, id);
            if (id.isEmpty() || isFinishing()) {
                return;
            }
            for (PcGame other : all) {
                if (other.artSteamId.isEmpty() && norm.equals(PcGame.normalize(other.name))) {
                    other.artSteamId = id;
                }
            }
            adapter.notifyDataSetChanged();
            if (g.key().equals(heroKey)) {
                showLogo(g, false);
                showArt(g);
            }
        });
    }

    // ---- Buttons ----------------------------------------------------------------------------

    @Override
    public void onItemFocused(int position, View itemView) {
        updateHero(position, true);
    }

    /** A (and START): play, or install it on the PC when it isn't installed. */
    @Override
    public void onItemClicked(int position, View itemView) {
        PcGame g = gameAt(position);
        if (g != null) {
            primary(g);
        }
    }

    @Override
    protected boolean onQuickPlay() {
        PcGame g = gameAt(heroPos);
        if (g == null) {
            return false;
        }
        primary(g);
        return true;
    }

    @Override
    public void onItemOptions(int position, View itemView) {
        final PcGame g = gameAt(position);
        if (g == null) {
            return;
        }
        List<StreamMenuView.Item> items = new ArrayList<>();
        if (g.isInstalled()) {
            items.add(StreamMenuView.Item.action(getString(R.string.pocket_hero_play), () -> primary(g)));
            items.add(StreamMenuView.Item.action(getString(R.string.pocket_pclib_start_on_pc), () -> startOnPcOnly(g)));
        }
        else if (!g.isBusy() && g.installCommand() != null) {
            items.add(StreamMenuView.Item.confirm(getString(R.string.pocket_pclib_install_on, pcName), () -> install(g)));
            // Steam asks where: answer it on the PC's screen, streamed here
            items.add(StreamMenuView.Item.action(getString(R.string.pocket_pclib_install_pick), () -> installPicking(g)));
        }
        // Out of the row (it waits under Hidden: L2 / R2), or back in it
        final boolean hidden = HiddenGames.isHidden(this, uuid, g);
        items.add(StreamMenuView.Item.action(getString(hidden ? R.string.pocket_pclib_unhide : R.string.pocket_pclib_hide), () -> {
            hideConsolePanel();
            setHidden(g, !hidden);
        }));
        final NvApp apollo = PcLibrary.apolloAppFor(this, uuid, g);
        if (apollo != null) {
            // On the start screen, and on the handheld's own home screen (Cocoon)
            final boolean pinned = com.limelight.pocket.PinnedGames.isPinned(this, uuid, apollo.getAppId());
            items.add(StreamMenuView.Item.action(getString(pinned ? R.string.pocket_pin_remove : R.string.pocket_pin_add), () -> {
                hideConsolePanel();
                if (pinned) {
                    com.limelight.pocket.PinnedGames.unpin(this, uuid, apollo.getAppId());
                    PocketSounds.play(this, PocketSounds.TOGGLE_OFF);
                    Toast.makeText(this, R.string.pocket_pin_removed, Toast.LENGTH_SHORT).show();
                }
                else if (com.limelight.pocket.PinnedGames.pin(this, uuid, apollo.getAppId(), apollo.getAppName(), pcName)) {
                    PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                    Toast.makeText(this, R.string.pocket_pin_done, Toast.LENGTH_SHORT).show();
                }
                else {
                    Toast.makeText(this, getString(R.string.pocket_pin_full, com.limelight.pocket.PinnedGames.MAX),
                            Toast.LENGTH_LONG).show();
                }
            }));
            items.add(StreamMenuView.Item.action(getString(R.string.pocket_home_shortcut), () -> {
                hideConsolePanel();
                com.limelight.nvstream.http.ComputerDetails pc = new com.limelight.nvstream.http.ComputerDetails();
                pc.uuid = uuid;
                pc.name = pcName;
                boolean asked = com.limelight.pocket.HomeShortcut.add(this, pc, apollo,
                        com.limelight.pocket.HomeShortcut.artIn(itemView));
                Toast.makeText(this, asked ? R.string.pocket_home_shortcut_asked : R.string.pocket_home_shortcut_unsupported,
                        Toast.LENGTH_LONG).show();
            }));
        }
        else if (g.isInstalled()) {
            // Not in Apollo: the shortcut starts it through Desktop, as Play here does
            items.add(StreamMenuView.Item.action(getString(R.string.pocket_home_shortcut), () -> {
                hideConsolePanel();
                boolean asked = com.limelight.pocket.HomeShortcut.addPcGame(this, uuid, pcName, shownName(g),
                        g.launchCommand(), pageId(g), com.limelight.pocket.HomeShortcut.artIn(itemView));
                Toast.makeText(this, asked ? R.string.pocket_home_shortcut_asked : R.string.pocket_home_shortcut_unsupported,
                        Toast.LENGTH_LONG).show();
            }));
        }
        items.add(StreamMenuView.Item.action(getString(R.string.pocket_art_change), () -> {
            hideConsolePanel();
            com.limelight.pocket.ArtPickerActivity.open(this, uuid, pageId(g), shownName(g));
        }));
        items.add(StreamMenuView.Item.action(getString(R.string.pocket_rename), () -> {
            hideConsolePanel();
            rename(g);
        }));
        items.add(StreamMenuView.Item.action(getString(R.string.pocket_art_find_again), () -> {
            showToast(R.string.pocket_art_finding);
            scrape(g, true);
        }));
        items.add(StreamMenuView.Item.submenu(getString(R.string.pocket_gs_title),
                () -> pushConsolePage(getString(R.string.pocket_gs_title), com.limelight.pocket.GameSettingsPage.build(this,
                        uuid, profileId(g), g.name, null))));
        if (g.isPcApp()) {
            items.add(StreamMenuView.Item.confirm(getString(R.string.pocket_pclib_remove_app), () -> removeApp(g)));
        }
        // The row's order, changed right here with left / right
        items.add(StreamMenuView.Item.value(getString(R.string.pocket_set_sort), orderLabel(order()), direction -> {
            int next = (order() + direction + PcGame.ORDER_COUNT) % PcGame.ORDER_COUNT;
            android.preference.PreferenceManager.getDefaultSharedPreferences(this).edit().putInt(KEY_ORDER, next).apply();
            focusKey = g.key();
            bar.setOrder(orderLabel(next), true);
            show(all);
            return orderLabel(next);
        }));
        items.add(StreamMenuView.Item.action(getString(R.string.pocket_pclib_add_app), this::addPcApp));
        items.add(StreamMenuView.Item.action(getString(R.string.pocket_pclib_refresh), () -> {
            showToast(R.string.pocket_pclib_refreshing);
            load(true);
        }));
        items.add(StreamMenuView.Item.action(SteamAccount.linked(this)
                ? getString(R.string.pocket_steam_account_named, SteamAccount.name(this).isEmpty()
                        ? SteamAccount.steamId(this) : SteamAccount.name(this))
                : getString(R.string.pocket_steam_link), () -> askToLink(this, () -> load(true))));
        if (status != PcLibrary.OK) {
            items.add(StreamMenuView.Item.action(getString(R.string.pocket_pclib_helper_help), this::explainHelper));
        }
        LibraryLayout.addSettings(this, items);
        PocketSounds.play(this, PocketSounds.OPEN);
        items.add(StreamMenuView.Item.action(getString(R.string.horizon_pc_diagnostics), this::showHostDiagnostics));
        showConsolePanel(shownName(g), g.storeLabel(), null, MenuSections.arrange(this, items, OPTIONS));
    }

    private static final int[][] OPTIONS = {
            {R.string.pocket_menu_this_game,
                    R.string.pocket_hero_play, R.string.pocket_pclib_install_on, R.string.pocket_pclib_install_pick,
                    R.string.pocket_pclib_start_on_pc, R.string.pocket_gs_title, R.string.pocket_art_change,
                    R.string.pocket_art_find_again, R.string.pocket_logo_size_this, R.string.pocket_rename,
                    R.string.pocket_pclib_hide, R.string.pocket_pclib_unhide, R.string.pocket_pclib_remove_app},
            {R.string.pocket_menu_shortcuts,
                    R.string.pocket_pin_add, R.string.pocket_pin_remove, R.string.pocket_home_shortcut},
            {R.string.pocket_menu_all_games,
                    R.string.pocket_set_sort, R.string.pocket_layout, R.string.pocket_logo_size,
                    R.string.pocket_pclib_add_app, R.string.pocket_pclib_refresh,
                    R.string.pocket_steam_account_named, R.string.pocket_steam_link},
            {R.string.pocket_menu_this_pc,
                    R.string.pocket_pclib_helper_help, R.string.horizon_pc_diagnostics}
    };

    static final String KEY_ORDER = "pocket_pclib_order";

    @SuppressWarnings("deprecation")
    private int order() {
        int o = android.preference.PreferenceManager.getDefaultSharedPreferences(this).getInt(KEY_ORDER, PcGame.ORDER_RECENT);
        return Math.max(0, Math.min(PcGame.ORDER_COUNT - 1, o));
    }

    private String orderLabel(int o) {
        return getString(o == PcGame.ORDER_NAME ? R.string.pocket_sort_az
                : o == PcGame.ORDER_PLAYTIME ? R.string.pocket_pclib_order_playtime : R.string.pocket_sort_recent);
    }

    /** X: find a game by name (an empty search shows them all again). */
    @Override
    protected boolean onButtonX() {
        PocketSounds.play(this, PocketSounds.OPEN);
        List<String> names = new ArrayList<>();
        for (PcGame game : all) {
            names.add(game.name);
        }
        com.limelight.pocket.ui.TextPrompt.search(this, getString(R.string.pocket_pclib_search_title),
                getString(R.string.pocket_pclib_search_help), query, getString(R.string.pocket_pclib_search_hint), names, this::search);
        return true;
    }

    private void search(String text) {
        String q = text != null ? text.trim() : "";
        if (q.equals(query)) {
            return;
        }
        query = q;
        bar.setQuery(q);
        showFromTheTop();
        updateHints();
        slideIn(0, 14);
    }

    /** B takes a search away first; without one it leaves. */
    @Override
    public void onBackPressed() {
        if (!query.isEmpty() && !isConsolePanelShowing()) {
            search("");
            return;
        }
        super.onBackPressed();
    }

    /** L1: back to the PC's own apps. R1: the next order. */
    @Override
    protected boolean onShoulder(int direction) {
        if (direction < 0) {
            PocketSounds.play(this, PocketSounds.NAV);
            finish();
            overridePendingTransition(R.anim.pocket_section_in, R.anim.pocket_section_out);
        }
        else {
            nextOrder();
        }
        return true;
    }

    private void nextOrder() {
        int next = (order() + 1) % PcGame.ORDER_COUNT;
        PocketSounds.play(this, PocketSounds.NAV);
        android.preference.PreferenceManager.getDefaultSharedPreferences(this).edit().putInt(KEY_ORDER, next).apply();
        bar.setOrder(orderLabel(next), true);
        showFromTheTop();
        slideIn(0, 14);
    }

    /** L2 / R2: the filter before or after this one, among those on the bar. */
    @Override
    protected boolean onTrigger(int direction) {
        bar.pressed(direction);
        setFilter(PcGame.nextFilter(shownFilters, filter, direction), direction);
        return true;
    }

    private void setFilter(int next, int direction) {
        if (next == filter) {
            return;
        }
        filter = next;
        PocketSounds.play(this, PocketSounds.NAV);
        showFromTheTop();
        slideIn(26 * direction, 0);
    }

    /** The games again after they were asked for in another way: from the first one. */
    private void showFromTheTop() {
        heroPos = -1;
        heroKey = null;
        focusKey = null;
        show(all);
    }

    /** The games come in from the side they were asked from (dp). */
    private void slideIn(float dx, float dy) {
        if (!PocketMotion.on(carousel)) {
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        carousel.setAlpha(0f);
        carousel.setTranslationX(dx * d);
        carousel.setTranslationY(dy * d);
        carousel.animate().alpha(1f).translationX(0f).translationY(0f).setStartDelay(0).setDuration(320)
                .setInterpolator(PocketMotion.DECELERATE).start();
    }


    // ---- Playing, installing ------------------------------------------------------------------

    private void primary(PcGame g) {
        if (g.isInstalled()) {
            play(g);
        }
        else if (g.isBusy()) {
            Toast.makeText(this, getString(R.string.pocket_pclib_installing, Math.max(0, g.progress)), Toast.LENGTH_SHORT).show();
        }
        else if (g.installCommand() != null) {
            List<StreamMenuView.Item> items = new ArrayList<>();
            items.add(StreamMenuView.Item.confirm(getString(R.string.pocket_pclib_install_on, pcName), () -> install(g)));
            PocketSounds.play(this, PocketSounds.OPEN);
            showConsolePanel(g.name, getString(R.string.pocket_pclib_install_sub), null, items);
        }
        else {
            Toast.makeText(this, getString(R.string.pocket_pclib_install_elsewhere, g.storeLabel()), Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Apollo's entry for the game when it has one; otherwise Apollo's Desktop, and the stream
     * asks the PC to start the game once it's up (so it opens on the streamed screen).
     */
    private boolean claimLaunch(PcGame g) {
        if (isFinishing() || isDestroyed() || g == null) return false;
        return com.limelight.pocket.core.HorizonLaunchRequests.shared().begin(
                com.limelight.pocket.core.HorizonLaunchTarget.pcLibrary(uuid, pageId(g), g.launchCommand()),
                android.os.SystemClock.elapsedRealtime()) != 0L;
    }

    private void play(PcGame g) {
        NvApp app = PcLibrary.apolloAppFor(this, uuid, g);
        if (app != null) {
            if (!claimLaunch(g)) return;
            finishWithStart(app.getAppId());
            return;
        }
        if (status != PcLibrary.OK) {
            explainHelper();
            return;
        }
        NvApp desktop = PcLibrary.desktopApp(this, uuid);
        if (desktop == null) {
            List<StreamMenuView.Item> items = new ArrayList<>();
            items.add(StreamMenuView.Item.action(getString(R.string.pocket_pclib_start_on_pc), () -> startOnPcOnly(g)));
            showConsolePanel(g.name, getString(R.string.pocket_pclib_no_desktop), null, items);
            return;
        }
        if (!claimLaunch(g)) return;
        String token = PcLaunchTicket.arm(uuid, desktop.getAppId(), g.launchCommand(), g.name, pageId(g));
        if (token != null) finishWithStart(desktop.getAppId(), token);
    }

    private void finishWithStart(int appId) { finishWithStart(appId, null); }

    private void finishWithStart(int appId, String commandToken) {
        PocketSounds.play(this, PocketSounds.SELECT);
        Intent result = new Intent();
        result.putExtra(RESULT_APP_ID, appId);
        if (commandToken != null) result.putExtra(PcLaunchTicket.EXTRA_TOKEN, commandToken);
        setResult(RESULT_OK, result);
        finish();
    }

    private void startOnPcOnly(PcGame g) {
        if (status != PcLibrary.OK) {
            explainHelper();
            return;
        }
        if (!claimLaunch(g)) return;
        PcLibrary.send(this, host, uuid, g.launchCommand(), reply -> {
            if (reply != null && reply.startsWith("OK")) {
                Toast.makeText(this, getString(R.string.pocket_pclib_started_on_pc, g.name), Toast.LENGTH_SHORT).show();
            }
            else {
                failed(reply);
            }
        });
    }

    private void install(final PcGame g) {
        if (status != PcLibrary.OK) {
            explainHelper();
            return;
        }
        String command = g.installCommand();
        if (command == null) {
            return;
        }
        PcLibrary.send(this, host, uuid, command, reply -> {
            if (reply != null && reply.startsWith("OK")) {
                PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                Toast.makeText(this, R.string.pocket_pclib_install_sent, Toast.LENGTH_LONG).show();
                g.state = PcGame.INSTALLING;
                g.progress = 0;
                adapter.notifyDataSetChanged();
                if (g.key().equals(heroKey)) {
                    updateHero(heroPos, false);
                }
                handler.removeCallbacks(poll);
                handler.postDelayed(poll, POLL_MS);
            }
            else if (reply != null && reply.startsWith("ERR nosteam")) {
                Toast.makeText(this, R.string.pocket_pclib_no_steam, Toast.LENGTH_LONG).show();
            }
            else {
                failed(reply);
            }
        });
    }

    /**
     * Opens Steam's install window on the PC (without answering it) and streams the PC's screen,
     * so you pick the drive and press Install yourself.
     */
    private void installPicking(final PcGame g) {
        if (status != PcLibrary.OK) {
            explainHelper();
            return;
        }
        String command = g.installCommand();
        final NvApp desktop = PcLibrary.desktopApp(this, uuid);
        if (command == null) {
            return;
        }
        if (desktop == null) {
            Toast.makeText(this, R.string.pocket_pclib_no_desktop, Toast.LENGTH_LONG).show();
            return;
        }
        hideConsolePanel();
        PcLibrary.send(this, host, uuid, command + " PICK", reply -> {
            if (reply != null && reply.startsWith("OK")) {
                Toast.makeText(this, R.string.pocket_pclib_install_pick_sent, Toast.LENGTH_LONG).show();
                finishWithStart(desktop.getAppId());
            }
            else if (reply != null && reply.startsWith("ERR nosteam")) {
                Toast.makeText(this, R.string.pocket_pclib_no_steam, Toast.LENGTH_LONG).show();
            }
            else {
                failed(reply);
            }
        });
    }

    private void failed(String reply) {
        if (reply == null) {
            Toast.makeText(this, R.string.pocket_pclib_no_helper_short, Toast.LENGTH_LONG).show();
        }
        else if (reply.startsWith("ERR auth")) {
            status = PcLibrary.NOT_LINKED;
            explainHelper();
        }
        else if (reply.startsWith("ERR unknown")) {
            Toast.makeText(this, R.string.pocket_pclib_old_helper, Toast.LENGTH_LONG).show();
        }
        else {
            Toast.makeText(this, getString(R.string.pocket_pclib_failed, reply.replaceFirst("^ERR ?", "")),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void showToast(int text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    /** Why the PC can't be asked, and what to do. */
    private void explainHelper() {
        List<StreamMenuView.Item> items = new ArrayList<>();
        if (status == PcLibrary.NOT_LINKED) {
            items.add(StreamMenuView.Item.action(getString(R.string.pocket_companion_pin_menu), this::askPin));
        }
        // Pocket Nexus PC set to another Wi-Fi port on the PC: the same one here
        items.add(StreamMenuView.Item.action(getString(R.string.pocket_companion_port), () -> {
            hideConsolePanel();
            com.limelight.pocket.PcCompanion.askWifiPort(this, host, uuid, pcName);
        }).withValue(String.valueOf(com.limelight.pocket.PocketPrefs.getCompanionPort(this, uuid))));
        items.add(StreamMenuView.Item.action(getString(R.string.horizon_pc_diagnostics), this::showHostDiagnostics));
        items.add(StreamMenuView.Item.action(getString(R.string.pocket_pclib_try_again), () -> load(false)));
        showConsolePanel(getString(R.string.pocket_pclib_helper_title), statusText(), null, items);
    }

    private boolean hostDiagnosticRunning;

    private void showHostDiagnostics() {
        if (hostDiagnosticRunning) { return; }
        hostDiagnosticRunning = true;
        Toast.makeText(this, R.string.horizon_pc_checking, Toast.LENGTH_SHORT).show();
        PcCompanion.diagnoseAsync(this, host, uuid, result -> {
            hostDiagnosticRunning = false;
            if (isFinishing() || isDestroyed()) { return; }
            List<StreamMenuView.Item> items = new ArrayList<>();
            items.add(StreamMenuView.Item.info(getString(R.string.horizon_pc_helper),
                    getString(result.reachable ? R.string.horizon_pc_reachable : R.string.horizon_pc_unreachable)));
            if (result.reachable) {
                items.add(StreamMenuView.Item.info(getString(R.string.horizon_pc_pairing),
                        getString(result.paired ? R.string.horizon_pc_linked : R.string.horizon_pc_unlinked)));
                items.add(StreamMenuView.Item.info(getString(R.string.horizon_pc_ping),
                        result.pong ? getString(R.string.horizon_pc_ms, result.roundTripMs)
                                : getString(R.string.horizon_pc_unavailable)));
                if (result.paired) {
                    items.add(StreamMenuView.Item.info(getString(R.string.horizon_pc_version),
                            result.version.isEmpty() ? getString(R.string.horizon_pc_unavailable) : result.version));
                    items.add(StreamMenuView.Item.note(result.status.isEmpty()
                            ? getString(R.string.horizon_pc_unavailable) : result.status));
                } else {
                    items.add(StreamMenuView.Item.action(getString(R.string.pocket_companion_pin_menu), this::askPin));
                }
            }
            items.add(StreamMenuView.Item.note(getString(R.string.horizon_pc_legacy)));
            items.add(StreamMenuView.Item.action(getString(R.string.horizon_pc_retest), this::showHostDiagnostics));
            showConsolePanel(getString(R.string.horizon_pc_diagnostics), pcName, null, items);
        });
    }

    private void askPin() {
        final EditText pin = new EditText(this);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER);
        pin.setHint("000000");
        pin.setTextSize(22);
        pin.setGravity(Gravity.CENTER);
        com.limelight.pocket.ConsoleActivity.showImmersive(new AlertDialog.Builder(this, R.style.PocketDialog)
                .setTitle(R.string.pocket_companion_pin_title)
                .setMessage(R.string.pocket_companion_pin_body)
                .setView(pin)
                .setPositiveButton(android.R.string.ok, (d, w) -> PcCompanion.runAsync(this, host, uuid,
                        "PAIR " + pin.getText().toString().trim(), reply -> {
                            if (reply != null && reply.startsWith("TOKEN")) {
                                Toast.makeText(this, R.string.pocket_companion_linked, Toast.LENGTH_SHORT).show();
                                load(false);
                            }
                            else if (reply == null) {
                                Toast.makeText(this, R.string.pocket_companion_missing, Toast.LENGTH_LONG).show();
                            }
                            else {
                                Toast.makeText(this, reply.startsWith("ERR locked") ? R.string.pocket_companion_locked
                                        : R.string.pocket_companion_wrong_pin, Toast.LENGTH_LONG).show();
                            }
                        }))
                .setNegativeButton(android.R.string.cancel, null)
                .create());
    }

    /** Art from SteamGridDB, Steam and IGDB for a game that has none (in the background). */
    private void scrape(final PcGame g, boolean force) {
        com.limelight.pocket.ArtScraper.Item item = new com.limelight.pocket.ArtScraper.Item(uuid, pageId(g), shownName(g));
        try {
            item.steamAppId = g.artSteamId.isEmpty() ? 0 : Integer.parseInt(g.artSteamId);
        } catch (NumberFormatException ignored) {
        }
        com.limelight.pocket.ArtScraper.scrape(this, item, force, changed -> {
            if (isFinishing()) {
                return;
            }
            if (changed) {
                refreshArt();
            }
            else if (force) {
                showToast(R.string.pocket_art_found_nothing);
            }
        });
    }

    /** New art (found, or picked): the cards and the hero show it. */
    private void refreshArt() {
        adapter.notifyDataSetChanged();
        PcGame g = gameAt(heroPos);
        if (g != null) {
            heroKey = null;
            updateHero(heroPos, false);
        }
    }

    /** "Steam · 7.8 GB". */
    private String aboutLine(PcGame g) {
        String size = PcGame.sizeLabel(g.sizeMb);
        String kind = kindLabel(g);
        return g.storeLabel() + (kind.isEmpty() ? "" : "  \u00b7  " + kind) + (size.isEmpty() ? "" : "  \u00b7  " + size);
    }

    /** What the list says about a game beside its name: where it's from, and its hours or where it stands. */
    private void sayAbout(View card, PcGame g) {
        boolean away = !g.isInstalled() && !g.isBusy();
        String end = g.isBusy() ? getString(R.string.pocket_pclib_installing, Math.max(0, g.progress))
                : away ? getString(R.string.pocket_pclib_filter_not_installed) : PcGame.playtimeLabel(minutesPlayed(g));
        LibraryLayout.say(card, aboutLine(g), end, away || g.isBusy() ? "DOWNLOAD" : "TIMER", g.isBusy());
    }

    /** "Tool", "App", "Demo" (nothing for games). */
    private String kindLabel(PcGame g) {
        if (PcGame.KIND_TOOL.equals(g.kind)) {
            return getString(R.string.pocket_pclib_kind_tool);
        }
        if (PcGame.KIND_APP.equals(g.kind)) {
            return getString(R.string.pocket_pclib_kind_app);
        }
        if (PcGame.KIND_DEMO.equals(g.kind)) {
            return getString(R.string.pocket_pclib_kind_demo);
        }
        return "";
    }

    // ---- PC apps ----------------------------------------------------------------------------

    /** Lists the PC's programs (Start menu, desktop): the one picked opens from here from now on. */
    private void addPcApp() {
        if (status != PcLibrary.OK) {
            explainHelper();
            return;
        }
        showToast(R.string.pocket_pclib_looking);
        PcLibrary.programs(this, host, uuid, (programs, error) -> {
            if (isFinishing()) {
                return;
            }
            if (programs == null) {
                failed(error == null || "unreachable".equals(error) ? null
                        : ("auth".equals(error) ? "ERR auth" : error));
                return;
            }
            if (programs.isEmpty()) {
                showToast(R.string.pocket_pclib_no_programs);
                return;
            }
            List<StreamMenuView.Item> items = new ArrayList<>();
            for (final PcLibrary.Program p : programs) {
                items.add(StreamMenuView.Item.action(p.name, () -> PcLibrary.send(this, host, uuid, "ADDAPP " + p.id, reply -> {
                    if (reply != null && reply.startsWith("OK")) {
                        PocketSounds.play(this, PocketSounds.TOGGLE_ON);
                        Toast.makeText(this, getString(R.string.pocket_pclib_app_added, p.name), Toast.LENGTH_SHORT).show();
                        focusKey = PcGame.PC_APP + ":" + p.id;
                        load(false);
                    }
                    else {
                        failed(reply);
                    }
                })).withValue(p.where.isEmpty() ? null : p.where));
            }
            PocketSounds.play(this, PocketSounds.OPEN);
            showConsolePanel(getString(R.string.pocket_pclib_add_app), getString(R.string.pocket_pclib_add_app_sub), null, items);
        });
    }

    /** Hides a game from the row (or brings it back), with a word on where it went. */
    private void setHidden(PcGame g, boolean hide) {
        HiddenGames.set(this, uuid, g, hide);
        PocketSounds.play(this, hide ? PocketSounds.TOGGLE_OFF : PocketSounds.TOGGLE_ON);
        Toast.makeText(this, getString(hide ? R.string.pocket_pclib_hidden_done : R.string.pocket_pclib_unhidden_done,
                shownName(g)), Toast.LENGTH_SHORT).show();
        if (filter == PcGame.FILTER_HIDDEN && HiddenGames.get(this, uuid).isEmpty()) {
            // Nothing left under Hidden: back to every game
            filter = PcGame.FILTER_ALL;
        }
        else {
            // The game beside it is next (hiding a few in a row doesn't start at the top each time)
            int at = adapter.indexOf(g);
            PcGame beside = gameAt(at + 1) != null ? gameAt(at + 1) : gameAt(at - 1);
            focusKey = at >= 0 && beside != null ? beside.key() : null;
        }
        heroPos = -1;
        heroKey = null;
        show(all);
    }

    private void removeApp(PcGame g) {
        PcLibrary.send(this, host, uuid, "REMOVEAPP " + g.id, reply -> {
            if (reply != null && reply.startsWith("OK")) {
                PocketSounds.play(this, PocketSounds.TOGGLE_OFF);
                load(false);
            }
            else {
                failed(reply);
            }
        });
    }

    /**
     * Whose settings a game streams with: Apollo's entry when it has one (the same settings as in
     * the library), else the game's own (it streams through Desktop).
     */
    private int profileId(PcGame g) {
        NvApp app = PcLibrary.apolloAppFor(this, uuid, g);
        return app != null ? app.getAppId() : pageId(g);
    }

    // ---- The game's page ----------------------------------------------------------------------

    /** Library games have no Apollo id: a stable negative one stands in (art, favourites, info). */
    /** The game's name here (a name given on the handheld wins: its details are looked up by it). */
    private String shownName(PcGame g) {
        return com.limelight.pocket.PocketPrefs.customName(this, uuid, pageId(g), g.name);
    }

    private void rename(final PcGame g) {
        final android.widget.EditText field = new android.widget.EditText(this);
        field.setSingleLine(true);
        field.setText(shownName(g));
        field.setSelectAllOnFocus(true);
        com.limelight.pocket.ConsoleActivity.showImmersive(new android.app.AlertDialog.Builder(this, R.style.PocketDialog)
                .setTitle(R.string.pocket_rename)
                .setView(field)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String name = field.getText().toString().trim();
                    com.limelight.pocket.PocketPrefs.setCustomName(this, uuid, pageId(g), name.equals(g.name) ? null : name);
                    adapter.notifyDataSetChanged();
                    int at = carouselAdapter != null ? carouselAdapter.getFocusedPosition() : -1;
                    if (at >= 0) {
                        updateHero(at, false);
                    }
                })
                .setNeutralButton(R.string.pocket_rename_reset, (d, w) -> {
                    com.limelight.pocket.PocketPrefs.setCustomName(this, uuid, pageId(g), null);
                    adapter.notifyDataSetChanged();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create());
    }

    private static int pageId(PcGame g) {
        return -1 - (g.key().hashCode() & 0x3FFFFFFF);
    }

    // ---- The Steam account --------------------------------------------------------------------

    /** Asks for the Steam account and a Web API key, checks them, links them. */
    public static void askToLink(final Activity activity, final Runnable onLinked) {
        float d = activity.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * d);
        box.setPadding(pad, pad / 2, pad, 0);
        final EditText account = new EditText(activity);
        account.setSingleLine(true);
        account.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        account.setHint(R.string.pocket_steam_account_hint);
        account.setText(SteamAccount.steamId(activity));
        final EditText key = new EditText(activity);
        key.setSingleLine(true);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        key.setHint(R.string.pocket_steam_key_hint);
        key.setText(SteamAccount.apiKey(activity));
        box.addView(account);
        box.addView(key);
        AlertDialog.Builder b = new AlertDialog.Builder(activity, R.style.PocketDialog)
                .setTitle(R.string.pocket_steam_link)
                .setMessage(R.string.pocket_steam_link_message)
                .setView(box)
                .setPositiveButton(android.R.string.ok, (dlg, w) -> {
                    final String a = account.getText().toString();
                    final String k = key.getText().toString();
                    Toast.makeText(activity, R.string.pocket_steam_checking, Toast.LENGTH_SHORT).show();
                    final Handler main = new Handler(Looper.getMainLooper());
                    new Thread(() -> {
                        final int error = SteamAccount.link(activity.getApplicationContext(), a, k);
                        main.post(() -> {
                            if (error == 0) {
                                String name = SteamAccount.name(activity);
                                Toast.makeText(activity, activity.getString(R.string.pocket_steam_linked,
                                        name.isEmpty() ? SteamAccount.steamId(activity) : name), Toast.LENGTH_LONG).show();
                                if (onLinked != null) {
                                    onLinked.run();
                                }
                            }
                            else {
                                Toast.makeText(activity, error, Toast.LENGTH_LONG).show();
                            }
                        });
                    }, "PocketSteamLink").start();
                })
                .setNegativeButton(android.R.string.cancel, null);
        if (SteamAccount.linked(activity)) {
            b.setNeutralButton(R.string.pocket_steam_unlink, (dlg, w) -> {
                SteamAccount.unlink(activity);
                Toast.makeText(activity, R.string.pocket_steam_unlinked, Toast.LENGTH_SHORT).show();
                if (onLinked != null) {
                    onLinked.run();
                }
            });
        }
        ConsoleActivity.showImmersive(b.create());
    }

    // ---- Cards --------------------------------------------------------------------------------

    private final class GamesAdapter extends BaseAdapter {
        private final List<PcGame> games = new ArrayList<>();

        void set(List<PcGame> list) {
            games.clear();
            games.addAll(list);
            notifyDataSetChanged();
        }

        int indexOf(PcGame g) {
            for (int i = 0; i < games.size(); i++) {
                if (games.get(i).key().equals(g.key())) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        public int getCount() {
            return games.size();
        }

        @Override
        public PcGame getItem(int position) {
            return games.get(position);
        }

        @Override
        public long getItemId(int position) {
            return games.get(position).key().hashCode();
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final View card;
            if (convertView != null) {
                card = convertView;
            }
            else {
                card = LayoutInflater.from(PcLibraryActivity.this).inflate(R.layout.app_grid_item, parent, false);
                com.limelight.pocket.ui.PocketFonts.dress(card);
            }
            final PcGame g = games.get(position);
            final ImageView image = card.findViewById(R.id.grid_image);
            final TextView text = card.findViewById(R.id.grid_text);
            ImageView overlay = card.findViewById(R.id.grid_overlay);
            if (overlay != null) {
                overlay.setVisibility(View.GONE);
            }
            text.setText(shownName(g));
            card.setContentDescription(shownName(g));
            sayAbout(card, g);
            badge(card, g);
            // Not on the PC: the cover is dimmed and grey
            boolean onPc = g.isInstalled() || g.isBusy();
            if (onPc) {
                image.clearColorFilter();
                image.setImageAlpha(255);
            }
            else {
                ColorMatrix grey = new ColorMatrix();
                grey.setSaturation(0.15f);
                image.setColorFilter(new ColorMatrixColorFilter(grey));
                image.setImageAlpha(150);
            }
            final String tag = g.key() + "|" + g.artSteamId + "|" + com.limelight.pocket.PocketArt.version()
                    + "|" + shownName(g);
            if (tag.equals(image.getTag()) && image.getDrawable() != null) {
                return card;
            }
            image.setTag(tag);
            text.setVisibility(View.VISIBLE);
            // A cover picked or found for it (any store) first, then Steam's
            Bitmap own = com.limelight.pocket.ui.HeroArt.cachedCard(PcLibraryActivity.this, uuid, pageId(g), g.name);
            if (own != null) {
                image.setImageBitmap(own);
                text.setVisibility(View.GONE);
                return card;
            }
            image.setImageDrawable(null);
            com.limelight.pocket.ui.HeroArt.loadCardAsync(PcLibraryActivity.this, uuid, pageId(g), g.name, ownArt -> {
                if (!tag.equals(image.getTag())) {
                    return;
                }
                if (ownArt != null) {
                    setCover(g, image, text, ownArt);
                }
                else if (!g.artSteamId.isEmpty()) {
                    steamCover(g, image, text, tag);
                }
                else {
                    // Nothing yet: SteamGridDB, Steam, IGDB are asked in the background
                    setCover(g, image, text, madeCover(g));
                    scrape(g, false);
                }
            });
            return card;
        }

        private void steamCover(final PcGame g, final ImageView image, final TextView text, final String tag) {
            final int width = Math.round(150 * getResources().getDisplayMetrics().density);
            RemoteImages.load(PcLibraryActivity.this, SteamParsers.coverUrl(g.artSteamId), width, bitmap -> {
                if (!tag.equals(image.getTag())) {
                    return;
                }
                if (bitmap != null) {
                    setCover(g, image, text, bitmap);
                    return;
                }
                // Not every game has the tall cover: the wide header, cropped, still reads well
                RemoteImages.load(PcLibraryActivity.this, SteamParsers.headerUrl(g.artSteamId), width * 2, wide -> {
                    if (tag.equals(image.getTag())) {
                        setCover(g, image, text, wide != null ? wide : madeCover(g));
                    }
                });
            });
        }

        /** A game with no cover anywhere: one made from its name, in the shape of the cards. */
        private Bitmap madeCover(PcGame g) {
            return PlaceholderArt.forCard(PcLibraryActivity.this, shownName(g));
        }

        private void setCover(PcGame g, ImageView image, TextView text, Bitmap bitmap) {
            image.setImageBitmap(bitmap);
            text.setVisibility(View.GONE);
            if (pane != null && g.key().equals(heroKey)) {
                pane.cover(bitmap);
            }
            if (PocketPrefs.animationsEnabled(PcLibraryActivity.this)) {
                image.setAlpha(0f);
                image.animate().alpha(1f).setDuration(220).start();
            }
        }

        private static final String LEVEL = "pocket_card_level";

        /**
         * Where it's from (only when the games shown are from more than one store), an arrow in the
         * other corner when it isn't on the PC, and while it is on its way there, how far.
         */
        private void badge(View card, PcGame g) {
            ViewGroup mask = card.findViewById(R.id.grid_mask);
            float d = getResources().getDisplayMetrics().density;
            // (in the list the words beside the icon say all of it)
            boolean line = LibraryLayout.isList(PcLibraryActivity.this);
            CardTag.apply(mask, mixedStores && !line ? g.storeLabel() : "", CardTag.colorFor(g.storeLabel()), null);

            ImageView corner = card.findViewById(R.id.grid_overlay);
            boolean away = !g.isInstalled() && !g.isBusy() && !line;
            if (corner != null && away) {
                int side = Math.round((LibraryLayout.cardWidthDp(PcLibraryActivity.this) < 80f ? 18 : 24) * d);
                ViewGroup.LayoutParams lp = corner.getLayoutParams();
                if (lp.width != side) {
                    lp.width = side;
                    lp.height = side;
                    int pad = Math.round(side * 0.22f);
                    corner.setPadding(pad, pad, pad, pad);
                    corner.setLayoutParams(lp);
                }
                corner.setImageDrawable(PocketIcons.drawable("DOWNLOAD", side, 0xFFFFFFFF));
                corner.setVisibility(View.VISIBLE);
            }

            LevelBar level = mask.findViewWithTag(LEVEL);
            if (!g.isBusy() || line) {
                if (level != null) {
                    level.setVisibility(View.GONE);
                }
                return;
            }
            if (level == null) {
                level = new LevelBar(PcLibraryActivity.this, com.limelight.pocket.ui.Skin.of(PcLibraryActivity.this));
                level.setTag(LEVEL);
                RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.round(5 * d));
                lp.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
                int m = Math.round(9 * d);
                lp.setMargins(m, 0, m, m);
                mask.addView(level, lp);
            }
            level.setVisibility(View.VISIBLE);
            level.set(Math.max(0, g.progress));
        }
    }
}
