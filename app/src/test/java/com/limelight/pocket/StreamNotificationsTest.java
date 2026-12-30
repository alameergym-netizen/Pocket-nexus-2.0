package com.limelight.pocket;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A phone notification's title over the game: the app, then who it is from. */
public class StreamNotificationsTest {
    @Test
    public void theTitleIsTheAppThenTheSender() {
        assertEquals("WhatsApp  \u00b7  Ahmad", StreamNotifications.titleFor("WhatsApp", "Ahmad"));
        assertEquals("Discord", StreamNotifications.titleFor("Discord", null));
        assertEquals("Discord", StreamNotifications.titleFor("Discord", "  "));
        assertEquals("Gmail", StreamNotifications.titleFor("Gmail", "Gmail"));
    }
}
