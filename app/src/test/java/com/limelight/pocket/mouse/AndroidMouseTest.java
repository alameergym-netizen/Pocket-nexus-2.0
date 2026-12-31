package com.limelight.pocket.mouse;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.Application;
import android.content.SharedPreferences;
import android.graphics.PathMeasure;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.WindowManager;

import com.limelight.R;
import com.limelight.pocket.PocketPrefs;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowChoreographer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

/** The mouse for Android: what the buttons do on the screen, and when the app has the focus. */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 33, application = Application.class, qualifiers = "w800dp-h450dp-land-mdpi")
public class AndroidMouseTest {

    /** Android, as far as the mouse knows it: what its finger did, in order. */
    private static final class Android implements AndroidMouse.Hands {
        final List<String> did = new ArrayList<>();
        final List<float[]> places = new ArrayList<>();
        final List<MouseAction> asked = new ArrayList<>();
        int backs;
        int keyboards;
        int swaps;
        int offs;
        private boolean down;
        private int lastStretch = -1;

        @Override
        public boolean touch(GestureDescription g, AccessibilityService.GestureResultCallback done) {
            GestureDescription.StrokeDescription s = g.getStroke(0);
            PathMeasure way = new PathMeasure(s.getPath(), false);
            float[] to = new float[2];
            if (way.getLength() > 0) {
                way.getPosTan(way.getLength(), to, null);
                places.add(to);
            }
            if (!down) {
                did.add("down");
            }
            else if (way.getLength() > 0 && !"move".equals(did.get(did.size() - 1))) {
                did.add("move");
            }
            down = s.willContinue();
            if (!down) {
                did.add("up");
            }
            new Handler(Looper.getMainLooper()).postDelayed(() -> done.onCompleted(g), s.getDuration());
            return true;
        }

        @Override
        public void does(MouseAction action) {
            asked.add(action);
            backs += action == MouseAction.BACK ? 1 : 0;
        }

        @Override
        public void off() {
            offs++;
        }

        @Override
        public void swap() {
            swaps++;
        }

        @Override
        public boolean keyboard() {
            keyboards++;
            return true;
        }

        @Override
        public String offWith() {
            return "L3+R3";
        }
    }

    /** The helper that holds the real mouse, as far as this side knows it: what it was told. */
    private static final class Helper implements RealMouse.Link {
        final List<String> told = new ArrayList<>();

        @Override
        public void tell(int what, int a, int b, int c) {
            switch (what) {
                case MouseHand.AIM:
                    told.add("aim " + Math.round(Float.intBitsToFloat(a)) + " " + Math.round(Float.intBitsToFloat(b))
                            + (c != 0 ? " runs" : ""));
                    break;
                case MouseHand.WHEEL:
                    told.add("wheel " + Math.round(Float.intBitsToFloat(a)) + " " + Math.round(Float.intBitsToFloat(b)));
                    break;
                case MouseHand.BUTTONS:
                    told.add("buttons " + a);
                    break;
                default:
                    told.add("key " + a + " " + b);
                    break;
            }
        }
    }

    private final Helper helper = new Helper();
    private Android android;
    private AndroidMouse mouse;

    @Before
    public void setUp() {
        // One frame every 8 ms of the clock (a frame that asks for the next one must not run on by itself)
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(8));
        android = new Android();
        mouse = new AndroidMouse(RuntimeEnvironment.getApplication(), android);
        assertTrue(mouse.start(false));
        mouse.focus(true);
        run(300);
    }

    @After
    public void tearDown() {
        mouse.stop();
        run(400);
    }

    private static void run(int ms) {
        for (int t = 0; t < ms; t += 8) {
            shadowOf(Looper.getMainLooper()).idleFor(8, TimeUnit.MILLISECONDS);
        }
    }

    private void press(int code) {
        assertTrue(mouse.key(code, true, false));
    }

    private void release(int code) {
        assertTrue(mouse.key(code, false, false));
    }

    @Test
    public void aTapEndsWithTheAppInFocus() {
        press(KeyEvent.KEYCODE_BUTTON_A);
        run(60);
        assertEquals("[down]", android.did.toString());
        assertTrue(mouse.hasFocus());
        release(KeyEvent.KEYCODE_BUTTON_A);
        run(24);
        assertFalse("lent to the app", mouse.hasFocus());
        assertEquals("not before the app has the focus", "[down]", android.did.toString());
        mouse.focus(false);
        run(16);
        assertEquals("[down, up]", android.did.toString());
        run(120);
        assertTrue("and taken back", mouse.hasFocus());
    }

    @Test
    public void aTapWorksThoughAndroidNeverSaysTheFocusMoved() {
        press(KeyEvent.KEYCODE_BUTTON_A);
        run(40);
        release(KeyEvent.KEYCODE_BUTTON_A);
        run(400);
        assertEquals("[down, up]", android.did.toString());
        assertTrue(mouse.hasFocus());
    }

    @Test
    public void theStickMovesThePointerAndNothingElse() {
        float x = mouse.pointerX();
        float y = mouse.pointerY();
        mouse.sticks(1f, 0f, 0f, 0f);
        run(240);
        mouse.sticks(0f, 0f, 0f, 0f);
        run(80);
        assertTrue("it went right: " + (mouse.pointerX() - x), mouse.pointerX() - x > 60);
        assertEquals(y, mouse.pointerY(), 0.01f);
        float rest = mouse.pointerX();
        run(300);
        assertEquals("and stays there", rest, mouse.pointerX(), 0f);
        mouse.sticks(1f, 1f, 0f, 0f);
        run(8000);
        assertTrue("never off the screen", mouse.pointerX() <= 799 && mouse.pointerY() <= 449);
        assertTrue(android.did.isEmpty());
    }

    @Test
    public void heldAndMovedItDragsAndLeavesTheFocusAlone() {
        press(KeyEvent.KEYCODE_BUTTON_A);
        mouse.sticks(1f, 0f, 0f, 0f);
        run(400);
        release(KeyEvent.KEYCODE_BUTTON_A);
        assertTrue(mouse.hasFocus());
        run(60);
        assertEquals("[down, move, up]", android.did.toString());
        float[] end = android.places.get(android.places.size() - 1);
        assertTrue("the finger went with the pointer: " + end[0], end[0] > 460);
        for (float[] at : android.places) {
            assertEquals("whole pixels, or Android drops it", Math.round(at[0]), at[0], 0.001f);
        }
    }

    @Test
    public void aHairOfMovementIsStillATap() {
        press(KeyEvent.KEYCODE_BUTTON_A);
        mouse.sticks(0.3f, 0f, 0f, 0f);
        run(60);
        release(KeyEvent.KEYCODE_BUTTON_A);
        run(400);
        assertEquals("[down, up]", android.did.toString());
    }

    @Test
    public void xIsALongPressHoweverShort() {
        press(KeyEvent.KEYCODE_BUTTON_X);
        run(40);
        release(KeyEvent.KEYCODE_BUTTON_X);
        run(300);
        assertEquals("still down", "[down]", android.did.toString());
        run(900);
        assertEquals("[down, up]", android.did.toString());
    }

    @Test
    public void theRightStickScrollsAndThePageStopsWithIt() {
        // Down on the stick shows what is further down: the finger goes up
        mouse.sticks(0f, 0f, 0f, 0.8f);
        run(100);
        assertEquals("[down, move]", android.did.toString());
        float first = android.places.get(0)[1];
        float then = android.places.get(android.places.size() - 1)[1];
        assertTrue("up the screen: " + first + " to " + then, then < first);
        mouse.sticks(0f, 0f, 0f, 0f);
        run(200);
        assertEquals("[down, move, up]", android.did.toString());
        // For as long as it is held it takes hold again and again
        android.did.clear();
        mouse.sticks(0f, 0f, 0f, 1f);
        run(1500);
        mouse.sticks(0f, 0f, 0f, 0f);
        run(200);
        int holds = 0;
        for (String s : android.did) {
            holds += "down".equals(s) ? 1 : 0;
        }
        assertTrue("several times: " + android.did, holds >= 3);
        assertEquals("up", android.did.get(android.did.size() - 1));
    }

    @Test
    public void backGoesToTheApp() {
        press(KeyEvent.KEYCODE_BUTTON_B);
        release(KeyEvent.KEYCODE_BUTTON_B);
        assertEquals(0, android.backs);
        mouse.focus(false);
        assertEquals(1, android.backs);
        run(300);
        assertTrue(mouse.hasFocus());
        assertEquals(1, android.backs);
    }

    @Test
    public void whileTheKeyboardIsUpTheButtonsAreItsOwn() {
        press(KeyEvent.KEYCODE_BUTTON_Y);
        run(120);
        assertEquals(1, android.keyboards);
        mouse.keyboard(true);
        run(1500);
        assertFalse(mouse.hasFocus());
        assertFalse(mouse.key(KeyEvent.KEYCODE_BUTTON_A, true, false));
        assertFalse(mouse.key(KeyEvent.KEYCODE_BUTTON_A, false, false));
        mouse.keyboard(false);
        run(200);
        assertTrue(mouse.hasFocus());
        press(KeyEvent.KEYCODE_BUTTON_A);
        release(KeyEvent.KEYCODE_BUTTON_A);
    }

    @Test
    public void aStickLetGoWhileTheFocusWasAwayDoesNotRunOn() {
        mouse.sticks(0.6f, 0f, 0f, 0f);
        run(40);
        mouse.focus(false);
        run(500);
        float x = mouse.pointerX();
        run(200);
        assertEquals("it came to rest", x, mouse.pointerX(), 0f);
        // Back in focus with the stick pushed, and no word of it
        mouse.sticks(0.6f, 0f, 0f, 0f);
        mouse.focus(false);
        mouse.focus(true);
        run(500);
        x = mouse.pointerX();
        run(200);
        assertEquals(x, mouse.pointerX(), 0f);
    }

    @Test
    public void exactlyOneFocusFlagIsSet() {
        int both = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        assertEquals(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM, AndroidMouse.flags(true) & both);
        assertEquals(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, AndroidMouse.flags(false) & both);
        assertTrue((AndroidMouse.flags(true) & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0);
    }

    // ---- A real mouse --------------------------------------------------------------------------

    /** From here on it is a real one. */
    private void real() {
        mouse.use(helper, 0);
        assertTrue(mouse.isReal());
        run(16);
        assertEquals("[]", helper.told.toString());
    }

    /** The app underneath gets the focus it was lent. */
    private void lent() {
        run(16);
        assertFalse("lent to the app", mouse.hasFocus());
        mouse.focus(false);
        run(8);
    }

    /** And the mouse has it again. */
    private void back() {
        run(200);
        assertTrue("taken back", mouse.hasFocus());
        mouse.focus(true);
    }

    @Test
    public void aIsTheLeftButtonAndBTheRight() {
        real();
        press(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals("at once", "[buttons 1]", helper.told.toString());
        release(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals("not before the app has the focus", "[buttons 1]", helper.told.toString());
        lent();
        assertEquals("[buttons 1, buttons 0]", helper.told.toString());
        back();
        helper.told.clear();
        press(KeyEvent.KEYCODE_BUTTON_B);
        assertEquals("[buttons 2]", helper.told.toString());
        release(KeyEvent.KEYCODE_BUTTON_B);
        lent();
        assertEquals("[buttons 2, buttons 0]", helper.told.toString());
        assertTrue("no finger touches anything", android.did.isEmpty());
        assertEquals("[]", android.asked.toString());
    }

    @Test
    public void howeverFastTwoClicksStayTwo() {
        real();
        for (int i = 0; i < 2; i++) {
            press(KeyEvent.KEYCODE_BUTTON_A);
            release(KeyEvent.KEYCODE_BUTTON_A);
        }
        lent();
        assertEquals("[buttons 1, buttons 0, buttons 1, buttons 0]", helper.told.toString());
    }

    @Test
    public void theStickMovesItAndL2Slowly() {
        real();
        mouse.sticks(1f, 0f, 0f, 0f);
        assertEquals("[aim 440 0 runs]", helper.told.toString());
        press(KeyEvent.KEYCODE_BUTTON_L2);
        release(KeyEvent.KEYCODE_BUTTON_L2);
        press(KeyEvent.KEYCODE_BUTTON_R2);
        release(KeyEvent.KEYCODE_BUTTON_R2);
        mouse.sticks(0f, 0f, 0f, 0f);
        assertEquals("[aim 440 0 runs, aim 132 0, aim 440 0 runs, aim 880 0 runs, aim 440 0 runs, aim 0 0]",
                helper.told.toString());
    }

    @Test
    public void thePadAndTheOtherStickTurnTheWheel() {
        real();
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        assertTrue(mouse.key(KeyEvent.KEYCODE_DPAD_DOWN, true, true));
        release(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        release(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals("[wheel -10 0, wheel 0 0, wheel 0 10, wheel 0 0]", helper.told.toString());
        helper.told.clear();
        mouse.sticks(0f, 0f, 0f, -1f);
        mouse.sticks(0f, 0f, 0.2f, -1f);
        mouse.sticks(0f, 0f, 0f, 0f);
        assertEquals("one way at a time", "[wheel 22 0, wheel 0 0]", helper.told.toString());
    }

    @Test
    public void heldAMomentAButtonDoesItsOtherThing() {
        real();
        press(KeyEvent.KEYCODE_BUTTON_START);
        run(200);
        assertEquals("[]", android.asked.toString());
        release(KeyEvent.KEYCODE_BUTTON_START);
        assertEquals("[QUICK_PANEL]", android.asked.toString());
        run(600);
        press(KeyEvent.KEYCODE_BUTTON_START);
        run(AndroidMouse.HOLD_MS + 16);
        assertEquals("[QUICK_PANEL, POWER]", android.asked.toString());
        release(KeyEvent.KEYCODE_BUTTON_START);
        run(600);
        assertEquals("[QUICK_PANEL, POWER]", android.asked.toString());
        // Another button right after it: the first was only pressed, and comes first
        press(KeyEvent.KEYCODE_BUTTON_L1);
        press(KeyEvent.KEYCODE_BUTTON_R1);
        release(KeyEvent.KEYCODE_BUTTON_R1);
        release(KeyEvent.KEYCODE_BUTTON_L1);
        run(600);
        assertEquals("[QUICK_PANEL, POWER, RECENTS, HOME]", android.asked.toString());
    }

    @Test
    public void xGoesBackInTheAppUnderneath() {
        real();
        press(KeyEvent.KEYCODE_BUTTON_X);
        release(KeyEvent.KEYCODE_BUTTON_X);
        assertEquals(0, android.backs);
        lent();
        assertEquals(1, android.backs);
        back();
        assertEquals(1, android.backs);
    }

    @Test
    public void bothSticksTogetherOnlySwitchItOff() {
        real();
        press(KeyEvent.KEYCODE_BUTTON_THUMBL);
        press(KeyEvent.KEYCODE_BUTTON_THUMBR);
        run(300);
        release(KeyEvent.KEYCODE_BUTTON_THUMBL);
        release(KeyEvent.KEYCODE_BUTTON_THUMBR);
        run(300);
        assertEquals("[]", helper.told.toString());
        // Each on its own still does what it does: the middle button, and holding on to something
        press(KeyEvent.KEYCODE_BUTTON_THUMBL);
        assertEquals("[]", helper.told.toString());
        release(KeyEvent.KEYCODE_BUTTON_THUMBL);
        run(400);
        assertEquals("[buttons 4, buttons 0]", helper.told.toString());
        helper.told.clear();
        press(KeyEvent.KEYCODE_BUTTON_THUMBR);
        release(KeyEvent.KEYCODE_BUTTON_THUMBR);
        run(2000);
        assertEquals("[buttons 1]", helper.told.toString());
        press(KeyEvent.KEYCODE_BUTTON_THUMBR);
        release(KeyEvent.KEYCODE_BUTTON_THUMBR);
        run(400);
        assertEquals("[buttons 1, buttons 0]", helper.told.toString());
    }

    @Test
    public void theTwoOnTheBackCopyAndPaste() {
        real();
        press(MouseButton.M1.code);
        release(MouseButton.M1.code);
        assertEquals("[]", helper.told.toString());
        lent();
        assertEquals("[key 1 6]", helper.told.toString());
        run(80);
        assertFalse("the app keeps the focus until the key is up", mouse.hasFocus());
        back();
        press(MouseButton.M2.code);
        run(AndroidMouse.HOLD_MS + 16);
        lent();
        release(MouseButton.M2.code);
        run(300);
        assertEquals("held it marks everything", "[key 1 6, key 1 4]", helper.told.toString());
    }

    @Test
    public void aButtonDoesWhatItWasGiven() {
        real();
        SharedPreferences prefs = PocketPrefs.prefs(RuntimeEnvironment.getApplication());
        MouseButtons.set(prefs, true, MouseButton.X, false, MouseAction.VOLUME_UP);
        MouseButtons.set(prefs, true, MouseButton.Y, false, MouseAction.SWAP);
        MouseButtons.set(prefs, true, MouseButton.L1, false, MouseAction.CLICK);
        press(KeyEvent.KEYCODE_BUTTON_X);
        assertEquals("[VOLUME_UP]", android.asked.toString());
        run(AndroidMouse.HOLD_MS + 400);
        assertTrue("again and again while it is down: " + android.asked, android.asked.size() > 3);
        release(KeyEvent.KEYCODE_BUTTON_X);
        int times = android.asked.size();
        run(600);
        assertEquals("until it is let go", times, android.asked.size());
        press(KeyEvent.KEYCODE_BUTTON_Y);
        release(KeyEvent.KEYCODE_BUTTON_Y);
        assertEquals(1, android.swaps);
        press(KeyEvent.KEYCODE_BUTTON_L1);
        assertEquals("[buttons 1]", helper.told.toString());
        release(KeyEvent.KEYCODE_BUTTON_L1);
        run(300);
        assertEquals("what it did when held is not for a button that clicks", times, android.asked.size());
    }

    @Test
    public void theFingerStandsInForARealMouse() {
        mouse.stop();
        run(300);
        assertTrue(mouse.start(true));
        mouse.focus(true);
        run(200);
        press(KeyEvent.KEYCODE_BUTTON_A);
        release(KeyEvent.KEYCODE_BUTTON_A);
        run(200);
        assertEquals("nothing yet: the real one is on its way", "[]", android.did.toString());
        run(AndroidMouse.WAIT_MS);
        mouse.focus(true);
        press(KeyEvent.KEYCODE_BUTTON_A);
        run(40);
        release(KeyEvent.KEYCODE_BUTTON_A);
        run(400);
        assertEquals("it didn't come", "[down, up]", android.did.toString());
        assertFalse(mouse.isReal());
        // Late is better than never
        real();
        press(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals("[buttons 1]", helper.told.toString());
        // And if it is lost, nothing stays pressed and the finger goes on
        mouse.use(null, R.string.pocket_am_real_lost);
        assertFalse(mouse.isReal());
        assertEquals("[buttons 1, buttons 0]", helper.told.toString());
        release(KeyEvent.KEYCODE_BUTTON_A);
        run(300);
        android.did.clear();
        press(KeyEvent.KEYCODE_BUTTON_A);
        run(40);
        release(KeyEvent.KEYCODE_BUTTON_A);
        run(400);
        assertEquals("[down, up]", android.did.toString());
    }

    @Test
    public void whileTheKeyboardIsUpNothingIsHeld() {
        real();
        mouse.sticks(0.5f, 0f, 0f, 0f);
        press(KeyEvent.KEYCODE_BUTTON_A);
        helper.told.clear();
        mouse.keyboard(true);
        assertEquals("[aim 0 0, buttons 0]", helper.told.toString());
        assertFalse(mouse.key(KeyEvent.KEYCODE_BUTTON_A, false, false));
        mouse.keyboard(false);
        run(200);
        helper.told.clear();
        press(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals("[buttons 1]", helper.told.toString());
    }

    @Test
    public void theButtonsOnTheBackAreKnownWithOrWithoutBeingLearned() {
        Application app = RuntimeEnvironment.getApplication();
        assertEquals(MouseButton.M1.code, AndroidMouse.codeOf(app, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_C)));
        assertEquals(KeyEvent.KEYCODE_F1, AndroidMouse.codeOf(app, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F1)));
        PocketPrefs.prefs(app).edit().putString(PocketPrefs.KEY_M2_HOTKEY, "k:" + KeyEvent.KEYCODE_F1).commit();
        assertEquals(MouseButton.M2.code, AndroidMouse.codeOf(app, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F1)));
        assertEquals("A stays A", KeyEvent.KEYCODE_BUTTON_A,
                AndroidMouse.codeOf(app, new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A)));
    }

    // ---- The service --------------------------------------------------------------------------

    private static boolean send(AndroidMouseService service, int code, boolean down) {
        return service.onKeyEvent(new KeyEvent(down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP, code));
    }

    @Test
    public void bothSticksPressedInSwitchItAndNothingElseIsTaken() {
        AndroidMouseService service = Robolectric.buildService(AndroidMouseService.class).create().get();
        try {
            service.onServiceConnected();
            assertFalse(AndroidMouseService.isOn());
            assertFalse("with the mouse off every button is the app's", send(service, KeyEvent.KEYCODE_BUTTON_A, true));
            assertFalse(send(service, KeyEvent.KEYCODE_BUTTON_A, false));
            assertFalse(send(service, KeyEvent.KEYCODE_BUTTON_THUMBL, true));
            run(600);
            assertFalse("one stick is no shortcut", AndroidMouseService.isOn());
            assertFalse(send(service, KeyEvent.KEYCODE_BUTTON_THUMBR, true));
            run(100);
            assertFalse("not at a touch", AndroidMouseService.isOn());
            run(500);
            assertTrue(AndroidMouseService.isOn());
            // Their release goes where their press went
            assertFalse(send(service, KeyEvent.KEYCODE_BUTTON_THUMBL, false));
            assertFalse(send(service, KeyEvent.KEYCODE_BUTTON_THUMBR, false));
            assertTrue("now the buttons are the mouse's", send(service, KeyEvent.KEYCODE_BUTTON_A, true));
            assertTrue(send(service, KeyEvent.KEYCODE_BUTTON_A, false));
            assertFalse("but never the volume", send(service, KeyEvent.KEYCODE_VOLUME_UP, true));
            // In a stream it goes off, and its shortcut is the game's
            AndroidMouseService.setStreamInFront(true);
            assertFalse(AndroidMouseService.isOn());
            send(service, KeyEvent.KEYCODE_BUTTON_THUMBL, true);
            send(service, KeyEvent.KEYCODE_BUTTON_THUMBR, true);
            run(800);
            assertFalse(AndroidMouseService.isOn());
        } finally {
            AndroidMouseService.setStreamInFront(false);
            service.onDestroy();
        }
        assertFalse("without its service there is nothing to switch", AndroidMouseService.toggle());
    }

    @Test
    public void aSingleButtonTakesLongerAndOffIsOff() {
        MouseShortcut s = new MouseShortcut();
        s.key(KeyEvent.KEYCODE_BUTTON_START, true);
        assertTrue(s.held(MouseShortcut.START));
        assertFalse(s.held(MouseShortcut.SELECT));
        assertFalse(s.held(MouseShortcut.STICKS));
        assertFalse(s.held(MouseShortcut.OFF));
        assertTrue(MouseShortcut.holdMs(MouseShortcut.START) > MouseShortcut.holdMs(MouseShortcut.STICKS));
        s.key(KeyEvent.KEYCODE_BUTTON_START, false);
        assertFalse(s.held(MouseShortcut.START));
    }
}
