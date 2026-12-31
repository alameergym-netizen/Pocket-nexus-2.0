package com.limelight.pocket.keyboard;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** What the controller keyboard keeps of what is copied, and what it doesn't. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class ClipsTest {

    private static final long NOW = 1_000_000_000L;
    private final Clips clips = new Clips();

    private void copy(String text, long at) {
        clips.copied(text, false, false, at);
    }

    private String shown(long now) {
        StringBuilder b = new StringBuilder();
        for (Clips.Clip c : clips.shown(now)) {
            b.append(b.length() > 0 ? "|" : "").append(c.text);
        }
        return b.toString();
    }

    @Test
    public void theNewestComesFirstAndOnlyOnce() {
        copy("one", NOW);
        copy("two", NOW + 2000);
        copy("one", NOW + 4000);
        assertEquals("one|two", shown(NOW + 5000));
        // Android tells of the same copy twice now and then
        copy("one", NOW + 4100);
        assertEquals("one|two", shown(NOW + 5000));
        copy("   ", NOW + 6000);
        assertEquals("one|two", shown(NOW + 7000));
    }

    @Test
    public void whatWasJustCopiedIsOfferedOnce() {
        assertNull(clips.fresh(NOW));
        copy("code", NOW);
        assertEquals("code", clips.fresh(NOW + 1000).text);
        assertNull("too long ago", clips.fresh(NOW + Clips.FRESH_MS + 1));
        clips.passed();
        assertNull(clips.fresh(NOW + 1000));
        copy("next", NOW + 9000);
        assertEquals("next", clips.fresh(NOW + 9000).text);
    }

    @Test
    public void afterAnHourOnlyThePinnedStay() {
        copy("address", NOW);
        copy("gone", NOW + 2000);
        clips.pin(clips.shown(NOW + 3000).get(1));
        assertEquals("gone|address", shown(NOW + 3000));
        assertEquals("address", shown(NOW + Clips.KEEP_MS + 5000));

        // And they are there the next time
        Clips again = new Clips();
        again.load(clips.save());
        List<Clips.Clip> all = again.shown(NOW);
        assertEquals(1, all.size());
        assertEquals("address", all.get(0).text);
        assertTrue(all.get(0).pinned);
        again.load("");
        again.load("not what was written");
        assertEquals(1, again.shown(NOW).size());
    }

    @Test
    public void aPinnedOneCopiedAgainStaysPinned() {
        copy("address", NOW);
        clips.pin(clips.shown(NOW).get(0));
        copy("other", NOW + 2000);
        copy("address", NOW + 4000);
        clips.clear();
        assertEquals("address", shown(NOW + 5000));
    }

    @Test
    public void aPrivateOneIsNeverKept() {
        clips.copied("hunter2", true, false, NOW);
        Clips.Clip secret = clips.shown(NOW).get(0);
        assertEquals("it can be pasted", "hunter2", clips.fresh(NOW).text);
        clips.pin(secret);
        assertEquals("[]", clips.save());
        copy("next", NOW + 2000);
        assertEquals("another copy takes it away", "next", shown(NOW + 3000));
        clips.copied("hunter3", true, false, NOW + 4000);
        clips.emptied();
        assertEquals("next", shown(NOW + 5000));
        assertNull(clips.fresh(NOW + 5000));
    }

    @Test
    public void itNeverGrowsWithoutEnd() {
        for (int i = 0; i < 200; i++) {
            copy("text " + i, NOW + i * 2000L);
        }
        int all = clips.shown(NOW + 400000).size();
        assertTrue("" + all, all <= 30 && all >= 10);
        StringBuilder book = new StringBuilder();
        for (int i = 0; i <= Clips.LONGEST; i++) {
            book.append('a');
        }
        copy(book.toString(), NOW + 500000);
        assertEquals("a whole book is only offered", all, clips.shown(NOW + 500000).size());
        assertEquals(Clips.LONGEST + 1, clips.fresh(NOW + 500000).text.length());
    }

    @Test
    public void oneCanBeTakenAway() {
        copy("one", NOW);
        copy("two", NOW + 2000);
        clips.remove(clips.shown(NOW + 3000).get(0));
        assertEquals("one", shown(NOW + 3000));
        assertNull(clips.fresh(NOW + 3000));
    }
}
