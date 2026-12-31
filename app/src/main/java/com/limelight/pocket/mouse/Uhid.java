package com.limelight.pocket.mouse;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * The words for Linux's own way to make a mouse or a keyboard that no cable leads to: what is
 * written to /dev/uhid as below, Android takes for one that was plugged in.
 */
final class Uhid {
    static final String DEVICE = "/dev/uhid";

    /** What it answers with first: Android opened the device, so it hears it from now on. */
    static final int OPEN = 4;
    /** The most it ever answers with at once. */
    static final int LONGEST = 4380;

    private static final int DESTROY = 1;
    private static final int CREATE2 = 11;
    private static final int INPUT2 = 12;
    /** (no cable, no radio) */
    private static final int BUS_VIRTUAL = 6;
    private static final int DESCRIPTOR_AT = 280;

    static final String MOUSE_NAME = "Pocket Nexus mouse";
    static final String KEYS_NAME = "Pocket Nexus keys";

    /** Five buttons, movement in two bytes each way, a wheel and a wheel sideways (MouseMotor.REPORT). */
    static final byte[] MOUSE = bytes(
            0x05, 0x01,             // Generic desktop
            0x09, 0x02,             // Mouse
            0xA1, 0x01,             // Application
            0x09, 0x01,             //   Pointer
            0xA1, 0x00,             //   Physical
            0x05, 0x09,             //     Buttons
            0x19, 0x01, 0x29, 0x05, //     1 to 5
            0x15, 0x00, 0x25, 0x01, //     up or down
            0x95, 0x05, 0x75, 0x01, //     a bit each
            0x81, 0x02,
            0x95, 0x01, 0x75, 0x03, //     (three bits left over)
            0x81, 0x01,
            0x05, 0x01,             //     Generic desktop
            0x09, 0x30, 0x09, 0x31, //     X, Y
            0x16, 0x01, 0x80,       //     -32767
            0x26, 0xFF, 0x7F,       //     to 32767
            0x75, 0x10, 0x95, 0x02, //     two bytes each
            0x81, 0x06,             //     since the last time
            0x09, 0x38,             //     Wheel
            0x15, 0x81, 0x25, 0x7F, //     -127 to 127
            0x75, 0x08, 0x95, 0x01,
            0x81, 0x06,
            0x05, 0x0C,             //     Consumer
            0x0A, 0x38, 0x02,       //     AC Pan: the wheel sideways
            0x15, 0x81, 0x25, 0x7F,
            0x75, 0x08, 0x95, 0x01,
            0x81, 0x06,
            0xC0,
            0xC0);

    static final int CTRL = 1;
    static final int SHIFT = 2;
    static final int ALT = 4;

    static final int KEY_A = 0x04;
    static final int KEY_C = 0x06;
    static final int KEY_V = 0x19;
    static final int KEY_X = 0x1B;
    static final int KEY_Z = 0x1D;
    static final int KEY_ENTER = 0x28;
    static final int KEY_ESC = 0x29;
    static final int KEY_BACKSPACE = 0x2A;
    static final int KEY_TAB = 0x2B;
    static final int KEY_SPACE = 0x2C;
    static final int KEY_HOME = 0x4A;
    static final int KEY_PAGE_UP = 0x4B;
    static final int KEY_DELETE = 0x4C;
    static final int KEY_END = 0x4D;
    static final int KEY_PAGE_DOWN = 0x4E;
    static final int KEY_RIGHT = 0x4F;
    static final int KEY_LEFT = 0x50;
    static final int KEY_DOWN = 0x51;
    static final int KEY_UP = 0x52;
    private static final int KEY_F5 = 0x3E;

    /**
     * The only keys it has, a bit each. There is no Q on purpose: Android takes a keyboard with
     * one for a full keyboard, and then no longer shows the one on the screen.
     */
    static final int[] KEYS = {KEY_A, KEY_C, KEY_V, KEY_X, KEY_Z, KEY_ENTER, KEY_ESC, KEY_BACKSPACE, KEY_TAB, KEY_SPACE,
            KEY_HOME, KEY_PAGE_UP, KEY_DELETE, KEY_END, KEY_PAGE_DOWN, KEY_RIGHT, KEY_LEFT, KEY_DOWN, KEY_UP, KEY_F5};
    private static final int KEY_BYTES = 3;
    /** Ctrl and the like, then the keys. */
    static final int KEYS_REPORT = 1 + KEY_BYTES;

    static final byte[] KEYBOARD = keyboard();

    private Uhid() {
    }

    private static byte[] bytes(int... all) {
        byte[] b = new byte[all.length];
        for (int i = 0; i < all.length; i++) {
            b[i] = (byte) all[i];
        }
        return b;
    }

    private static byte[] keyboard() {
        byte[] head = bytes(
                0x05, 0x01,             // Generic desktop
                0x09, 0x06,             // Keyboard
                0xA1, 0x01,             // Application
                0x05, 0x07,             //   Keys
                0x19, 0xE0, 0x29, 0xE7, //   Ctrl, Shift, Alt, Meta: left and right
                0x15, 0x00, 0x25, 0x01,
                0x75, 0x01, 0x95, 0x08,
                0x81, 0x02);
        int spare = KEY_BYTES * 8 - KEYS.length;
        byte[] tail = bytes(
                0x95, KEYS.length,
                0x81, 0x02,
                0x95, spare,            //   (bits left over)
                0x81, 0x01,
                0xC0);
        ByteBuffer b = ByteBuffer.allocate(head.length + KEYS.length * 2 + tail.length);
        b.put(head);
        for (int key : KEYS) {
            b.put((byte) 0x09).put((byte) key);
        }
        b.put(tail);
        return b.array();
    }

    /** Which keys are down (0: none). */
    static byte[] keys(int modifiers, int key) {
        byte[] r = new byte[KEYS_REPORT];
        r[0] = (byte) modifiers;
        for (int i = 0; i < KEYS.length; i++) {
            if (key != 0 && KEYS[i] == key) {
                r[1 + i / 8] |= (byte) (1 << i % 8);
            }
        }
        return r;
    }

    /** Plugs it in. */
    static byte[] create(String name, int product, byte[] descriptor) {
        ByteBuffer b = ByteBuffer.allocate(DESCRIPTOR_AT + descriptor.length).order(ByteOrder.nativeOrder());
        b.putInt(CREATE2);
        b.put(name.getBytes(StandardCharsets.UTF_8));
        b.position(4 + 128 + 64 + 64); // (the name, where it is plugged in, its number)
        b.putShort((short) descriptor.length);
        b.putShort((short) BUS_VIRTUAL);
        b.putInt(0x504E);
        b.putInt(product);
        b.putInt(1);
        b.putInt(0);
        b.put(descriptor);
        return b.array();
    }

    /** It moved, or a button did. */
    static byte[] input(byte[] report) {
        ByteBuffer b = ByteBuffer.allocate(6 + report.length).order(ByteOrder.nativeOrder());
        b.putInt(INPUT2);
        b.putShort((short) report.length);
        b.put(report);
        return b.array();
    }

    /** Pulls it out again. */
    static byte[] destroy() {
        return ByteBuffer.allocate(4).order(ByteOrder.nativeOrder()).putInt(DESTROY).array();
    }

    /** What kind of answer this is. */
    static int kind(byte[] answer) {
        return ByteBuffer.wrap(answer).order(ByteOrder.nativeOrder()).getInt();
    }
}
