package com.limelight.pocket.keyboard;

import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

/**
 * The text box that is typed into. Most can be read back. A game's own, or a PC's at the other end
 * of the stream, can't: for those the keyboard goes by what it typed itself since it came up, so
 * the text shows and words can be suggested there too (it is never kept or learned from).
 */
final class Field {

    /** Android, as far as a text box needs it. */
    interface Phone {
        /** Null when the box is gone. */
        InputConnection connection();

        /** Presses a key and lets it go. */
        void key(int code);
    }

    static final int TEXT = 0;
    static final int EMAIL = 1;
    static final int SITE = 2;
    static final int NUMBER = 3;
    /** Our own stream says so in the box's private options. */
    static final String STREAM = "com.limelight.stream";

    /** How much is read round the cursor. */
    private static final int NEAR = 96;

    private final Phone phone;
    final EditorInfo info;
    final int kind;
    /** It can't be read back. */
    final boolean blind;
    /** What is typed goes to a PC. */
    final boolean pc;
    /** A password: shown as dots, nothing suggested. */
    final boolean secret;
    /** Words can be suggested. */
    final boolean words;
    /** Words can be learned from it. */
    final boolean learns;
    private final StringBuilder own = new StringBuilder();
    private int at;

    Field(Phone phone, EditorInfo info, String us) {
        this.phone = phone;
        this.info = info != null ? info : new EditorInfo();
        int type = this.info.inputType;
        int cls = type & InputType.TYPE_MASK_CLASS;
        int var = type & InputType.TYPE_MASK_VARIATION;
        boolean text = cls == InputType.TYPE_CLASS_TEXT;
        pc = STREAM.equals(this.info.privateImeOptions) || (type == InputType.TYPE_NULL && us.equals(this.info.packageName));
        blind = pc || type == InputType.TYPE_NULL;
        secret = !blind && ((text && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
                || (cls == InputType.TYPE_CLASS_NUMBER && var == InputType.TYPE_NUMBER_VARIATION_PASSWORD));
        if (blind) {
            kind = TEXT;
        }
        else if (text) {
            kind = var == InputType.TYPE_TEXT_VARIATION_URI ? SITE : var == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                    || var == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ? EMAIL : TEXT;
        }
        else {
            kind = NUMBER;
        }
        words = !secret && kind != NUMBER && (blind || (type & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) == 0);
        learns = !blind && !secret && kind == TEXT && words
                && (this.info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0;
    }

    /** The same box as this one (Android tells of it again now and then). */
    boolean same(EditorInfo other) {
        return other != null && other.fieldId == info.fieldId && other.inputType == info.inputType
                && TextUtils.equals(other.packageName, info.packageName);
    }

    private InputConnection ic() {
        return phone.connection();
    }

    boolean there() {
        return ic() != null;
    }

    String before() {
        if (blind) {
            return own.substring(Math.max(0, at - NEAR), at);
        }
        InputConnection ic = ic();
        CharSequence s = ic != null ? ic.getTextBeforeCursor(NEAR, 0) : null;
        return s != null ? s.toString() : "";
    }

    String after() {
        if (blind) {
            return own.substring(at, Math.min(own.length(), at + NEAR / 2));
        }
        InputConnection ic = ic();
        CharSequence s = ic != null ? ic.getTextAfterCursor(NEAR / 2, 0) : null;
        return s != null ? s.toString() : "";
    }

    /** The next letter should be a big one (where the box asks for that). */
    boolean capital() {
        int flags = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_CAP_WORDS
                | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS;
        InputConnection ic = ic();
        return !blind && kind == TEXT && (info.inputType & flags) != 0 && ic != null
                && ic.getCursorCapsMode(info.inputType) != 0;
    }

    /** Types it at the cursor (in place of what is selected). */
    void type(String text) {
        over(0, text);
    }

    /** Types it in place of the last n letters. */
    void over(int n, String text) {
        InputConnection ic = ic();
        if (ic == null) {
            return;
        }
        if (blind) {
            n = Math.min(n, at);
            String old = own.substring(at - n, at);
            int same = 0;
            while (same < n && same < text.length() && old.charAt(same) == text.charAt(same)) {
                same++;
            }
            // Only what is different is taken back and typed again
            if (same > 0 && same < text.length() && Character.isLowSurrogate(text.charAt(same))) {
                same--;
            }
            for (int i = same; i < n; i++) {
                phone.key(KeyEvent.KEYCODE_DEL);
            }
            if (same < text.length()) {
                ic.commitText(text.substring(same), 1);
            }
            own.replace(at - n, at, text);
            at += text.length() - n;
            if (own.length() > 4000) {
                forget();
            }
            return;
        }
        ic.beginBatchEdit();
        if (n > 0) {
            ic.deleteSurroundingText(n, 0);
        }
        if (!text.isEmpty()) {
            ic.commitText(text, 1);
        }
        ic.endBatchEdit();
    }

    /** Takes back the last letter, or what is selected. */
    void delete() {
        InputConnection ic = ic();
        if (ic == null) {
            return;
        }
        if (blind) {
            phone.key(KeyEvent.KEYCODE_DEL);
            if (at > 0) {
                int one = at > 1 && Character.isLowSurrogate(own.charAt(at - 1)) ? 2 : 1;
                own.delete(at - one, at);
                at -= one;
            }
            return;
        }
        CharSequence selected = ic.getSelectedText(0);
        if (selected != null && selected.length() > 0) {
            ic.commitText("", 1);
        }
        else {
            phone.key(KeyEvent.KEYCODE_DEL);
        }
    }

    /** Takes back the last word, with the space after it. */
    void deleteWord() {
        String before = before();
        int i = before.length();
        while (i > 0 && Character.isWhitespace(before.charAt(i - 1))) {
            i--;
        }
        while (i > 0 && !Character.isWhitespace(before.charAt(i - 1))) {
            i--;
        }
        if (i == before.length()) {
            delete();
            return;
        }
        over(before.length() - i, "");
    }

    /** The cursor moves by one. */
    void move(int way) {
        phone.key(way < 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT);
        if (blind) {
            if (at + way < 0 || at + way > own.length()) {
                forget(); // (among letters it didn't type)
            }
            else {
                at += way;
            }
        }
    }

    /** The box's own action (search, send, next), or a new line. */
    void enter() {
        InputConnection ic = ic();
        if (ic == null) {
            return;
        }
        int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        if (blind || (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
                || action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED) {
            phone.key(KeyEvent.KEYCODE_ENTER);
        }
        else {
            ic.performEditorAction(action);
        }
        forget();
    }

    /** Select all, copy, cut or paste (android.R.id): a PC gets the keys that do it there. */
    void edit(int action) {
        InputConnection ic = ic();
        if (ic == null) {
            return;
        }
        if (!blind) {
            ic.performContextMenuAction(action);
            return;
        }
        forget();
        chord(ic, action == android.R.id.selectAll ? KeyEvent.KEYCODE_A : action == android.R.id.copy ? KeyEvent.KEYCODE_C
                : action == android.R.id.cut ? KeyEvent.KEYCODE_X : KeyEvent.KEYCODE_V);
    }

    private static void chord(InputConnection ic, int code) {
        int ctrl = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        press(ic, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT, ctrl);
        press(ic, KeyEvent.ACTION_DOWN, code, ctrl);
        press(ic, KeyEvent.ACTION_UP, code, ctrl);
        press(ic, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT, 0);
    }

    private static void press(InputConnection ic, int action, int code, int meta) {
        long now = SystemClock.uptimeMillis();
        ic.sendKeyEvent(new KeyEvent(now, now, action, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE));
    }

    /** Puts this in the box instead of all that is in it. */
    void replaceAll(String text) {
        InputConnection ic = ic();
        if (ic == null || blind) {
            return;
        }
        ic.beginBatchEdit();
        CharSequence before = ic.getTextBeforeCursor(2000, 0);
        CharSequence after = ic.getTextAfterCursor(2000, 0);
        ic.deleteSurroundingText(before != null ? before.length() : 0, after != null ? after.length() : 0);
        ic.commitText(text, 1);
        ic.endBatchEdit();
    }

    /** The same box, told of again: what was typed into it still stands there. */
    void keep(Field old) {
        if (blind && old.blind) {
            own.append(old.own);
            at = old.at;
        }
    }

    /** What it typed itself is no longer known to stand there. */
    void forget() {
        own.setLength(0);
        at = 0;
    }
}
