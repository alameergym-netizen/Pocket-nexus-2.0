package com.limelight.pocket.mouse;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The mouse and the keyboard say of themselves what they then send, and Linux gets it laid out as it wants it. */
public class UhidTest {

    /** The bits of what a device sends, added up from what it says of itself. */
    private static int bitsSent(byte[] descriptor) {
        int size = 0;
        int count = 0;
        int bits = 0;
        int open = 0;
        for (int i = 0; i < descriptor.length; ) {
            int item = descriptor[i] & 0xFF;
            int bytes = (item & 3) == 3 ? 4 : item & 3;
            int value = 0;
            for (int b = 0; b < bytes; b++) {
                value |= (descriptor[i + 1 + b] & 0xFF) << 8 * b;
            }
            switch (item & 0xFC) {
                case 0x74:
                    size = value;
                    break;
                case 0x94:
                    count = value;
                    break;
                case 0x80:
                    bits += size * count;
                    break;
                case 0xA0:
                    open++;
                    break;
                case 0xC0:
                    open--;
                    break;
                default:
                    break;
            }
            i += 1 + bytes;
        }
        assertEquals("every collection is closed", 0, open);
        return bits;
    }

    @Test
    public void theySendWhatTheySayTheyDo() {
        assertEquals(MouseMotor.REPORT * 8, bitsSent(Uhid.MOUSE));
        assertEquals(Uhid.KEYS_REPORT * 8, bitsSent(Uhid.KEYBOARD));
    }

    @Test
    public void aDeviceIsPluggedInAsLinuxWantsIt() {
        byte[] event = Uhid.create(Uhid.MOUSE_NAME, 7, Uhid.MOUSE);
        assertEquals(280 + Uhid.MOUSE.length, event.length);
        ByteBuffer b = ByteBuffer.wrap(event).order(ByteOrder.nativeOrder());
        assertEquals("UHID_CREATE2", 11, b.getInt(0));
        byte[] name = Uhid.MOUSE_NAME.getBytes(StandardCharsets.UTF_8);
        assertArrayEquals(name, Arrays.copyOfRange(event, 4, 4 + name.length));
        assertEquals("the name ends", 0, event[4 + name.length]);
        assertEquals(Uhid.MOUSE.length, b.getShort(260));
        assertEquals(7, b.getInt(268));
        assertArrayEquals(Uhid.MOUSE, Arrays.copyOfRange(event, 280, event.length));
    }

    @Test
    public void whatItSendsIsWrapped() {
        ByteBuffer b = ByteBuffer.wrap(Uhid.input(new byte[]{1, 2, 3})).order(ByteOrder.nativeOrder());
        assertEquals(9, b.capacity());
        assertEquals("UHID_INPUT2", 12, b.getInt(0));
        assertEquals(3, b.getShort(4));
        assertEquals(3, b.get(8));
        assertEquals("UHID_DESTROY", 1, Uhid.kind(Uhid.destroy()));
    }

    @Test
    public void eachKeyHasItsOwnBit() {
        Set<String> all = new HashSet<>();
        for (int key : Uhid.KEYS) {
            byte[] r = Uhid.keys(Uhid.CTRL, key);
            assertEquals(Uhid.KEYS_REPORT, r.length);
            assertEquals(Uhid.CTRL, r[0]);
            int bits = 0;
            for (int i = 1; i < r.length; i++) {
                bits += Integer.bitCount(r[i] & 0xFF);
            }
            assertEquals(1, bits);
            assertTrue("two keys on one bit", all.add(Arrays.toString(r)));
        }
        assertArrayEquals("none is down", new byte[Uhid.KEYS_REPORT], Uhid.keys(0, 0));
    }

    /** With a Q Android would take it for a full keyboard, and hide the one on the screen. */
    @Test
    public void itIsNoFullKeyboard() {
        for (int key : Uhid.KEYS) {
            assertFalse(key == 0x14);
        }
        assertTrue(Uhid.KEYS.length <= (Uhid.KEYS_REPORT - 1) * 8);
    }
}
