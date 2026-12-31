package com.limelight.pocket.keyboard;

import android.app.Application;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Typing into a box that can be read back, and into one that can't (a PC's, a game's). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class FieldTest {

    /** Keeps what it is told, as a box would. */
    static final class Box implements Field.Phone {
        final List<String> did = new ArrayList<>();
        final InputConnection connection;

        Box() {
            connection = new BaseInputConnection(new View(RuntimeEnvironment.getApplication()), true) {
                @Override
                public boolean commitText(CharSequence text, int cursor) {
                    did.add("'" + text + "'");
                    return super.commitText(text, cursor);
                }

                @Override
                public boolean sendKeyEvent(KeyEvent event) {
                    did.add((event.getAction() == KeyEvent.ACTION_DOWN ? "+" : "-") + event.getKeyCode()
                            + (event.isCtrlPressed() ? "c" : ""));
                    return true;
                }

                @Override
                public boolean performEditorAction(int action) {
                    did.add("action " + action);
                    return true;
                }
            };
        }

        @Override
        public InputConnection connection() {
            return connection;
        }

        @Override
        public void key(int code) {
            did.add("key " + code);
        }

        String take() {
            String all = String.join(" ", did);
            did.clear();
            return all;
        }
    }

    private final Box box = new Box();

    private Field field(int type) {
        return field(type, null);
    }

    private Field field(int type, String options) {
        EditorInfo info = new EditorInfo();
        info.inputType = type;
        info.packageName = "some.app";
        info.privateImeOptions = options;
        return new Field(box, info, "our.app");
    }

    @Test
    public void aPlainBoxIsReadBack() {
        Field f = field(InputType.TYPE_CLASS_TEXT);
        assertTrue(f.words && f.learns && !f.blind && !f.secret);
        f.type("he");
        assertEquals("he", f.before());
        f.over(2, "hello ");
        assertEquals("hello ", f.before());
        f.type("two words");
        f.deleteWord();
        assertEquals("hello two ", f.before());
        f.deleteWord();
        assertEquals("hello ", f.before());
        f.replaceAll("Elden Ring");
        assertEquals("Elden Ring", f.before());
        assertEquals("", f.after());
    }

    @Test
    public void aPcsBoxGoesByWhatWasTyped() {
        Field f = field(InputType.TYPE_NULL, Field.STREAM);
        assertTrue(f.pc && f.blind && f.words);
        assertFalse("nothing of a stream is learned", f.learns);
        f.type("h");
        f.type("e");
        assertEquals("he", f.before());
        box.take();
        // Only what is missing is typed
        f.over(2, "hello ");
        assertEquals("'llo '", box.take());
        assertEquals("hello ", f.before());
        // What is wrong is taken back letter by letter
        f.type("wat");
        box.take();
        f.over(3, "want ");
        assertEquals("key 67 'nt '", box.take());
        assertEquals("hello want ", f.before());
        f.delete();
        assertEquals("key 67", box.take());
        assertEquals("hello want", f.before());
        f.deleteWord();
        assertEquals("hello ", f.before());
        assertEquals("key 67 key 67 key 67 key 67", box.take());
    }

    @Test
    public void theCursorIsFollowedAsFarAsItCanBe() {
        Field f = field(InputType.TYPE_NULL, Field.STREAM);
        f.type("abc");
        f.move(-1);
        assertEquals("ab", f.before());
        assertEquals("c", f.after());
        f.move(1);
        f.move(1);
        assertEquals("beyond what it typed it knows nothing", "", f.before());
        f.type("gone");
        f.enter();
        assertEquals("", f.before());
    }

    @Test
    public void copyAndPasteGoToThePcAsKeys() {
        Field f = field(InputType.TYPE_NULL, Field.STREAM);
        f.edit(android.R.id.copy);
        assertEquals("+113c +31c -31c -113", box.take());
        f.edit(android.R.id.selectAll);
        assertEquals("+113c +29c -29c -113", box.take());
    }

    @Test
    public void theSameBoxKeepsWhatWasTyped() {
        Field f = field(InputType.TYPE_NULL, Field.STREAM);
        f.type("hel");
        Field again = field(InputType.TYPE_NULL, Field.STREAM);
        assertTrue(f.same(again.info));
        again.keep(f);
        assertEquals("hel", again.before());
    }

    @Test
    public void whatItIsForIsKnown() {
        assertEquals(Field.EMAIL, field(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS).kind);
        assertEquals(Field.SITE, field(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI).kind);
        assertEquals(Field.NUMBER, field(InputType.TYPE_CLASS_NUMBER).kind);
        assertEquals(Field.NUMBER, field(InputType.TYPE_CLASS_PHONE).kind);
        for (int secret : new int[]{InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD}) {
            Field f = field(secret);
            assertTrue(f.secret && !f.words && !f.learns);
        }
        assertFalse(field(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).words);
        assertFalse("an address is not learned", field(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI).learns);
    }

    @Test
    public void aBoxCanAskNotToBeLearnedFrom() {
        EditorInfo info = new EditorInfo();
        info.inputType = InputType.TYPE_CLASS_TEXT;
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        Field f = new Field(box, info, "our.app");
        assertTrue(f.words);
        assertFalse(f.learns);
    }

    @Test
    public void enterDoesWhatTheBoxIsFor() {
        EditorInfo info = new EditorInfo();
        info.inputType = InputType.TYPE_CLASS_TEXT;
        info.imeOptions = EditorInfo.IME_ACTION_SEARCH;
        new Field(box, info, "our.app").enter();
        assertEquals("action " + EditorInfo.IME_ACTION_SEARCH, box.take());
        field(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE).enter();
        assertEquals("key " + KeyEvent.KEYCODE_ENTER, box.take());
    }
}
