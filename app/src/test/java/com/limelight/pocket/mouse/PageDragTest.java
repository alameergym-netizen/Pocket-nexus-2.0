package com.limelight.pocket.mouse;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The finger that scrolls: near the pointer, with room to go, and never at Android's own edges. */
public class PageDragTest {
    private static final float W = 1920;
    private static final float H = 1080;

    @Test
    public void itTakesHoldAtThePointerWhenThereIsRoom() {
        PageDrag drag = new PageDrag();
        drag.begin(900, 700, 0, -1000, W, H);
        assertEquals(900, drag.x, 0);
        assertEquals(700, drag.y, 0);
    }

    @Test
    public void nearAnEdgeItTakesHoldWhereItHasRoomToGo() {
        PageDrag drag = new PageDrag();
        // Going up from the top of the screen: it starts lower
        drag.begin(900, 20, 0, -1000, W, H);
        assertTrue("room above: " + drag.y, drag.y >= H * (PageDrag.TOP + PageDrag.ROOM) - 1);
        drag.begin(900, H - 5, 0, 1000, W, H);
        assertTrue("room below: " + drag.y, drag.y <= H * (1 - PageDrag.BOTTOM - PageDrag.ROOM) + 1);
        // The edges are Android's (Back, Home, its panels)
        drag.begin(2, H - 2, 0, -1000, W, H);
        assertTrue(drag.x >= W * PageDrag.SIDE - 1);
        assertTrue(drag.y <= H * (1 - PageDrag.BOTTOM) + 1);
    }

    @Test
    public void itSaysWhenItHasRunOutOfScreen() {
        PageDrag drag = new PageDrag();
        drag.begin(900, 900, 0, -1000, W, H);
        int steps = 0;
        while (!drag.step(0, -1000, 0.01f)) {
            assertTrue("it ends", ++steps < 200);
        }
        assertEquals("at the edge, not past it", H * PageDrag.TOP, drag.y, 0.5f);
        assertTrue("a good way first: " + steps, steps > 45);
        drag.begin(900, 900, 0, -1000, W, H);
        assertFalse(drag.step(0, -1000, 0.01f));
    }
}
