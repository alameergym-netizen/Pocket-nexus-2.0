package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Your PCs: a card per PC, then Add a PC; the facts follow the focus; updates change cards in place. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, qualifiers = "w731dp-h411dp-land")
public class PcsScreenTest {

    private final AtomicInteger opened = new AtomicInteger(-1);
    private final AtomicInteger options = new AtomicInteger(-1);
    private final AtomicInteger adds = new AtomicInteger();

    private PcsScreen screen() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        PcsScreen screen = new PcsScreen(activity, new PcsScreen.Listener() {
            @Override
            public void onPcOpen(int index, View card) {
                opened.set(index);
            }

            @Override
            public void onPcOptions(int index, View card) {
                options.set(index);
            }

            @Override
            public void onAddPc() {
                adds.incrementAndGet();
            }
        });
        activity.setContentView(screen);
        return screen;
    }

    /** Lays the screen out at the Retroid's size: Android hands keys only to views that have one. */
    private static void layOut(View screen) {
        int w = View.MeasureSpec.makeMeasureSpec(1462, View.MeasureSpec.EXACTLY);
        int h = View.MeasureSpec.makeMeasureSpec(822, View.MeasureSpec.EXACTLY);
        screen.measure(w, h);
        screen.layout(0, 0, 1462, 822);
    }

    private static PcsScreen.Pc pc(String uuid, String name, String state) {
        return new PcsScreen.Pc(uuid, name, state, PcsScreen.DOT_ONLINE, "USB-C", null,
                "Wi-Fi · " + uuid, "Ready: A on it while it sleeps");
    }

    private static TextView find(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())
                && view.getVisibility() == View.VISIBLE) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = find(group.getChildAt(i), text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** The focusable frame a card's words sit in. */
    private static View cardOf(TextView words) {
        return (View) words.getParent().getParent();
    }

    @Test
    public void everyPcThenAddAPcAndTheFactsFollowTheFocus() {
        PcsScreen screen = screen();
        List<PcsScreen.Pc> pcs = Arrays.asList(pc("10.0.0.2", "GAMING-PC", "Online"),
                pc("10.0.0.3", "LIVING-ROOM", "Asleep"));
        screen.show(pcs, 1, "1080p · 120 FPS");
        assertTrue(screen.isShowing());
        assertEquals(1, screen.focusedIndex());
        assertNotNull(find(screen, "GAMING-PC"));
        assertNotNull(find(screen, "Add a PC"));
        assertNotNull(find(screen, "2 PCs · 2 online"));
        // The focused PC's facts
        assertNotNull(find(screen, "Wi-Fi · 10.0.0.3"));
        assertNotNull(find(screen, "1080p · 120 FPS"));

        cardOf(find(screen, "GAMING-PC")).requestFocus();
        assertEquals(0, screen.focusedIndex());
        assertNotNull(find(screen, "Wi-Fi · 10.0.0.2"));
        assertNull(find(screen, "Wi-Fi · 10.0.0.3"));
    }

    @Test
    public void aOpensYAsksForOptionsAndTheLastCardAddsAPc() {
        PcsScreen screen = screen();
        screen.show(Arrays.asList(pc("a", "GAMING-PC", "Online")), 0, null);
        layOut(screen);
        View card = cardOf(find(screen, "GAMING-PC"));
        card.performClick();
        assertEquals(0, opened.get());
        assertTrue(card.requestFocus());
        card.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_Y));
        card.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_Y));
        assertEquals(0, options.get());

        View add = cardOf(find(screen, "Add a PC"));
        assertTrue(add.requestFocus());
        assertEquals(1, screen.focusedIndex());
        add.performClick();
        assertEquals(1, adds.get());
        // Y on the Add card is not a PC's options
        options.set(-1);
        add.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_Y));
        assertEquals(-1, options.get());
    }

    @Test
    public void theStreamReadsLikeTheSettings() {
        assertEquals("1080p  \u00b7  120 FPS  \u00b7  HEVC  \u00b7  80 Mbps",
                PcsScreen.streamWords(1080, 120f, 80000, "FORCE_HEVC", false));
        assertEquals("720p  \u00b7  60 FPS  \u00b7  H.264  \u00b7  7.5 Mbps  \u00b7  HDR",
                PcsScreen.streamWords(720, 59.94f, 7500, "FORCE_H264", true));
        assertEquals("1440p  \u00b7  20 Mbps", PcsScreen.streamWords(1440, 0f, 20000, "AUTO", false));
        assertEquals("", PcsScreen.streamWords(0, 0f, 0, null, false));
    }

    @Test
    public void anUpdateChangesTheCardInPlaceAndKeepsTheFocus() {
        PcsScreen screen = screen();
        screen.show(Arrays.asList(pc("a", "GAMING-PC", "Asleep"), pc("b", "STUDIO", "Offline")), 1, null);
        TextView name = find(screen, "GAMING-PC");
        screen.update(Arrays.asList(pc("a", "GAMING-PC", "Online"), pc("b", "STUDIO", "Offline")), null);
        assertSame(name, find(screen, "GAMING-PC"));
        assertNotNull(find(screen, "Online"));
        assertEquals(1, screen.focusedIndex());

        // A PC went away: the cards are rebuilt, the focus stays as close as it can
        screen.update(Arrays.asList(pc("a", "GAMING-PC", "Online")), null);
        assertNull(find(screen, "STUDIO"));
        assertEquals(0, screen.focusedIndex());

        screen.hide();
        assertFalse(screen.isShowing());
    }
}
