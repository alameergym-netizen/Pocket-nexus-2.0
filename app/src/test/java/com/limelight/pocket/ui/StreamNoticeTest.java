package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The battery notice's colour by level: amber, orange, red. */
public class StreamNoticeTest {
    @Test
    public void theBatteryTurnsRedAsItEmpties() {
        assertEquals(StreamNotice.AMBER, StreamNotice.batteryColor(15));
        assertEquals(StreamNotice.AMBER, StreamNotice.batteryColor(11));
        assertEquals(0xFFFF8A4C, StreamNotice.batteryColor(10));
        assertEquals(StreamNotice.RED, StreamNotice.batteryColor(5));
        assertEquals(StreamNotice.RED, StreamNotice.batteryColor(1));
    }
}
