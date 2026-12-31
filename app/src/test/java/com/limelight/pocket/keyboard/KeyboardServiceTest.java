package com.limelight.pocket.keyboard;

import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.InputType;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowLooper;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The controller keyboard as a whole: buttons in, text out. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, qualifiers = "w711dp-h400dp-land-432dpi")
public class KeyboardServiceTest {

    /** Always on the screen, over a text box of the test's own. */
    public static class Keyboard extends PocketKeyboardService {
        final FieldTest.Box box = new FieldTest.Box();

        @Override
        boolean up() {
            return true;
        }

        /** (It clicks as it types: there is nothing to hear it here.) */
        @Override
        public Object getSystemService(String name) {
            return AUDIO_SERVICE.equals(name) ? null : super.getSystemService(name);
        }

        @Override
        public InputConnection connection() {
            return box.connection;
        }

        @Override
        public void key(int code) {
            box.key(code);
            if (code == KeyEvent.KEYCODE_DEL) {
                box.connection.deleteSurroundingText(1, 0);
            }
        }
    }

    private Keyboard keyboard;
    private KeyboardView view;

    @Before
    public void aFrameEverySixteenMs() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
    }

    private void open(int type, int options, String own) throws Exception {
        keyboard = Robolectric.buildService(Keyboard.class).create().get();
        view = (KeyboardView) keyboard.onCreateInputView();
        view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST));
        view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
        start(type, options, own);
        for (int i = 0; i < 1000 && !keyboard.wordsReady(); i++) {
            Thread.sleep(10);
        }
        assertTrue("the word lists are read", keyboard.wordsReady());
        ShadowLooper.idleMainLooper();
    }

    private void start(int type, int options, String own) {
        EditorInfo info = new EditorInfo();
        info.inputType = type;
        info.imeOptions = options;
        info.privateImeOptions = own;
        info.packageName = "some.app";
        keyboard.onStartInput(info, false);
        keyboard.onStartInputView(info, false);
    }

    private void openText() throws Exception {
        open(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_DONE, null);
    }

    private String text() {
        return keyboard.box.connection.getTextBeforeCursor(100, 0).toString();
    }

    private void type(String letters) {
        for (int i = 0; i < letters.length(); i++) {
            keyboard.onKey(new KeyboardView.Key(KeyboardView.CHAR, letters.substring(i, i + 1), 1f));
        }
    }

    private void down(int code, int repeat) {
        assertTrue(keyboard.onKeyDown(code, new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, repeat, 0, 1, 0, 0,
                InputDevice.SOURCE_GAMEPAD)));
    }

    private void lift(int code) {
        assertTrue(keyboard.onKeyUp(code, new KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, 0, 1, 0, 0,
                InputDevice.SOURCE_GAMEPAD)));
    }

    private void press(int code) {
        down(code, 0);
        lift(code);
    }

    /** The light on the key that says this. */
    private void choose(String key) {
        for (int line = 0; line < 6; line++) {
            for (int i = 0; i < 12; i++) {
                if (view.selected().text.equals(key) && view.selected().type == KeyboardView.CHAR) {
                    return;
                }
                press(KeyEvent.KEYCODE_DPAD_RIGHT);
            }
            press(KeyEvent.KEYCODE_DPAD_DOWN);
        }
        throw new AssertionError("no " + key);
    }

    private void copy(String what) {
        ((ClipboardManager) RuntimeEnvironment.getApplication().getSystemService(Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("test", what));
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void l3TakesTheFirstSuggestion() throws Exception {
        openText();
        type("redem");
        assertEquals("redemption", view.best().text);
        press(KeyEvent.KEYCODE_BUTTON_THUMBL);
        assertEquals("redemption ", text());
        // The space is there already, and a full stop goes before it
        press(KeyEvent.KEYCODE_BUTTON_Y);
        assertEquals("redemption ", text());
        type("wat");
        press(KeyEvent.KEYCODE_BUTTON_THUMBL);
        String two = text();
        assertTrue(two, two.startsWith("redemption wa") && two.endsWith(" "));
        type(".");
        assertEquals(two.trim() + ".", text());
    }

    @Test
    public void xRightAfterASuggestionTakesItBack() throws Exception {
        openText();
        type("redem");
        press(KeyEvent.KEYCODE_BUTTON_THUMBL);
        assertEquals("redemption ", text());
        press(KeyEvent.KEYCODE_BUTTON_X);
        assertEquals("what was typed is back", "redem", text());
        press(KeyEvent.KEYCODE_BUTTON_X);
        assertEquals("then it deletes as ever", "rede", text());

        // Once something else was typed the suggestion stays
        type("m");
        press(KeyEvent.KEYCODE_BUTTON_THUMBL);
        type("a");
        press(KeyEvent.KEYCODE_BUTTON_X);
        press(KeyEvent.KEYCODE_BUTTON_X);
        assertEquals("redemption", text());

        // In a stream it goes back key by key
        open(InputType.TYPE_NULL, 0, PocketKeyboardService.STREAM_FIELD);
        type("wat");
        press(KeyEvent.KEYCODE_BUTTON_THUMBL);
        assertEquals("water ", text());
        keyboard.box.take();
        press(KeyEvent.KEYCODE_BUTTON_X);
        assertEquals("key 67 key 67 key 67", keyboard.box.take());
        assertEquals("wat", text());
    }

    @Test
    public void aSuggestionCanBePickedWithTheDPad() throws Exception {
        openText();
        type("cyberp");
        for (int i = 0; i < 6 && view.selected().type != KeyboardView.CHIP; i++) {
            press(KeyEvent.KEYCODE_DPAD_UP);
        }
        assertEquals(KeyboardView.CHIP, view.selected().type);
        press(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals("Cyberpunk ", text());
    }

    @Test
    public void twoSpacesAreAFullStop() throws Exception {
        openText();
        type("ok");
        press(KeyEvent.KEYCODE_BUTTON_Y);
        press(KeyEvent.KEYCODE_BUTTON_Y);
        assertEquals("ok. ", text());
    }

    @Test
    public void heldALetterGivesItsNumber() throws Exception {
        openText();
        choose("e");
        down(KeyEvent.KEYCODE_BUTTON_A, 0);
        assertEquals("typed at once", "e", text());
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
        assertTrue(view.formsOpen());
        down(KeyEvent.KEYCODE_BUTTON_A, 5);
        lift(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals("3", text());
        // B leaves the letter as it was
        choose("e");
        down(KeyEvent.KEYCODE_BUTTON_A, 0);
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
        press(KeyEvent.KEYCODE_BUTTON_B);
        lift(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals("3e", text());
        // A letter with no other forms comes again and again
        choose("g");
        down(KeyEvent.KEYCODE_BUTTON_A, 0);
        down(KeyEvent.KEYCODE_BUTTON_A, 1);
        lift(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals("3egg", text());
    }

    @Test
    public void aQuickThumbOpensNothing() throws Exception {
        // On to the next letter with A still down: no bubble over the last one
        openText();
        choose("e");
        down(KeyEvent.KEYCODE_BUTTON_A, 0);
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
        assertFalse(view.formsOpen());
        lift(KeyEvent.KEYCODE_BUTTON_A);
        press(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals("er", text());
    }

    @Test
    public void heldDeleteTakesWholeWords() throws Exception {
        openText();
        keyboard.box.connection.commitText("one two three four", 1);
        for (int i = 0; i < 14; i++) {
            down(KeyEvent.KEYCODE_BUTTON_X, i);
        }
        assertEquals("one ", text());
        down(KeyEvent.KEYCODE_BUTTON_X, 16);
        assertEquals("", text());
    }

    @Test
    public void whatWasCopiedIsOneButtonAway() throws Exception {
        openText();
        copy("https://example.com/a");
        assertEquals(Suggestion.CLIP, view.best().kind);
        press(KeyEvent.KEYCODE_BUTTON_THUMBL);
        assertEquals("https://example.com/a", text());
        assertTrue("offered once", view.best() == null || view.best().kind != Suggestion.CLIP);

        // And it is on the page, where Y pins it and X takes it away
        copy("second");
        keyboard.onKey(new KeyboardView.Key(KeyboardView.CLIPBOARD, "", 1f));
        assertTrue(view.onClips());
        view.layNow();
        assertEquals("second", view.selected().text);
        press(KeyEvent.KEYCODE_BUTTON_Y);
        assertTrue(view.selected().clip.pinned);
        press(KeyEvent.KEYCODE_BUTTON_X);
        assertEquals("https://example.com/a", view.selected().text);
        press(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals("https://example.com/ahttps://example.com/a", text());
        assertTrue("back to the letters", view.onLetters());
    }

    @Test
    public void aPasswordIsNeitherFinishedNorLearned() throws Exception {
        open(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, EditorInfo.IME_ACTION_DONE, null);
        type("wa");
        assertNull(view.best());
        type("ter");
        press(KeyEvent.KEYCODE_BUTTON_Y);
        keyboard.onFinishInputView(true);
        assertEquals("", saved());
        // What was copied can be pasted, unseen
        start(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, EditorInfo.IME_ACTION_DONE, null);
        copy("hunter2");
        press(KeyEvent.KEYCODE_BUTTON_Y);
        assertNotNull(view.best());
        assertFalse(view.best().shown.contains("hunter"));
    }

    private static String saved() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("pocket_keyboard_words", Context.MODE_PRIVATE)
                .getString("saved", "");
    }

    @Test
    public void yourWordsAreKeptAndCanBeForgotten() throws Exception {
        openText();
        type("zorblax zorblax zorb");
        assertEquals("zorblax", view.best().text);
        keyboard.onFinishInputView(true);
        assertTrue(saved(), saved().contains("zorblax"));
        PocketKeyboardService.forgetWords(RuntimeEnvironment.getApplication());
        ShadowLooper.idleMainLooper();
        assertEquals("", saved());
        openText();
        type("zorb");
        assertTrue(view.best() == null || !"zorblax".equals(view.best().text));
    }

    @Test
    public void inTheStreamOnlyTheRestIsTyped() throws Exception {
        open(InputType.TYPE_NULL, 0, PocketKeyboardService.STREAM_FIELD);
        type("redem");
        keyboard.box.take();
        press(KeyEvent.KEYCODE_BUTTON_THUMBL);
        assertEquals("'ption '", keyboard.box.take());
        press(KeyEvent.KEYCODE_BUTTON_START);
        assertEquals("key " + KeyEvent.KEYCODE_ENTER, keyboard.box.take());
        assertNull("what was sent is gone from it", view.best());
        keyboard.onFinishInputView(true);
        assertEquals("nothing of it is learned", "", saved());
    }

    @Test
    public void theAppsNamesTakeTheWholeBox() throws Exception {
        open(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_SEARCH, null);
        keyboard.onDisplayCompletions(new CompletionInfo[]{new CompletionInfo(0, 0, "Elden Ring"),
                new CompletionInfo(1, 1, "Red Dead Redemption 2")});
        type("red d");
        assertEquals("Red Dead Redemption 2", view.best().text);
        press(KeyEvent.KEYCODE_BUTTON_THUMBL);
        assertEquals("Red Dead Redemption 2", text());
    }

    @Test
    public void theLanguagePickedInTheSettingsCounts() throws Exception {
        openText();
        assertEquals("en", view.language());
        PocketKeyboardService.prefs(RuntimeEnvironment.getApplication()).edit()
                .putString(PocketKeyboardService.KEY_LANG, "ar").commit();
        assertEquals("ar", PocketKeyboardService.language(RuntimeEnvironment.getApplication()));
        start(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_DONE, null);
        assertEquals("ar", view.language());
        assertTrue(view.onLetters());
    }

    @Test
    public void heldR3ChangesItsSizeAndPressedItGoesHome() throws Exception {
        openText();
        android.graphics.RectF was = view.panelRect();
        view.nudge(-80, -60);
        press(KeyEvent.KEYCODE_BUTTON_THUMBR);
        assertFalse("pressed, it goes back", view.sizing());
        assertEquals(0f, KeyboardPlace.now(keyboard).y(), 0f);
        down(KeyEvent.KEYCODE_BUTTON_THUMBR, 0);
        ShadowLooper.idleMainLooper(PocketKeyboardService.SIZE_MS + 40, TimeUnit.MILLISECONDS);
        lift(KeyEvent.KEYCODE_BUTTON_THUMBR);
        assertTrue("held, its size", view.sizing());
        view.grow(60, 40);
        press(KeyEvent.KEYCODE_BUTTON_THUMBR);
        assertFalse(view.sizing());
        assertEquals("kept", KeyboardPlace.OWN, KeyboardPlace.now(keyboard).size());
        assertEquals(was.width() + 60, view.panelRect().width(), 1.5f);
        assertEquals(was.height() + 40, view.panelRect().height(), 1.5f);
    }

    @Test
    public void bLeavesThePagesFirst() throws Exception {
        openText();
        keyboard.onKey(new KeyboardView.Key(KeyboardView.EMOJI, "", 1f));
        assertTrue(view.onEmoji());
        press(KeyEvent.KEYCODE_BUTTON_B);
        assertTrue(view.onLetters());
        press(KeyEvent.KEYCODE_BUTTON_R2);
        assertFalse(view.onLetters());
        press(KeyEvent.KEYCODE_BUTTON_R2);
        press(KeyEvent.KEYCODE_BUTTON_L2);
        assertTrue(view.shifted());
        press(KeyEvent.KEYCODE_BUTTON_SELECT);
        assertEquals("ar", view.language());
    }
}
