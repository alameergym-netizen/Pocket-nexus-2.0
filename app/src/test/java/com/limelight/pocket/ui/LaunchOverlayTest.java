package com.limelight.pocket.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;

/** The connecting screen: its steps only go forward, and the stream's settings read as chips. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class, qualifiers = "w731dp-h411dp-land")
public class LaunchOverlayTest {

    @Test
    public void chipsReadLikeTheSettings() {
        assertEquals(Arrays.asList("1080p", "120 FPS", "HEVC", "80 Mbps"),
                LaunchOverlay.chips(1080, 120f, 80000, "FORCE_HEVC", false));
        assertEquals(Arrays.asList("720p", "60 FPS", "H.264", "7.5 Mbps", "HDR"),
                LaunchOverlay.chips(720, 59.94f, 7500, "FORCE_H264", true));
        // Auto codec and unknown values are left out
        assertEquals(Arrays.asList("1440p", "20 Mbps"), LaunchOverlay.chips(1440, 0f, 20000, "AUTO", false));
        assertEquals(0, LaunchOverlay.chips(0, 0f, 0, null, false).size());
    }

    @Test
    public void aWakeGoesThroughEveryStepAndNeverBack() {
        LaunchOverlay screen = new LaunchOverlay(RuntimeEnvironment.getApplication(), "Skyline Drift", "on GAMING-PC").asWake();
        assertEquals(LaunchOverlay.STEP_WAKE, screen.step());
        screen.awake();
        assertEquals(LaunchOverlay.STEP_START, screen.step());
        assertTrue(screen.stepLine(LaunchOverlay.STEP_WAKE).toString().startsWith("Awake"));
        screen.setLink("USB-C");
        screen.stage(false);
        assertEquals(LaunchOverlay.STEP_CONNECT, screen.step());
        assertEquals("USB-C", screen.stepLine(LaunchOverlay.STEP_CONNECT).toString());
        // A late "the game is starting" does not take it back
        screen.stage(true);
        screen.setStep(LaunchOverlay.STEP_START);
        assertEquals(LaunchOverlay.STEP_CONNECT, screen.step());
    }

    @Test
    public void theStreamsOwnCopyStartsWithThePcAwake() {
        LaunchOverlay screen = new LaunchOverlay(RuntimeEnvironment.getApplication(), "Hollow Tide", null);
        assertEquals(LaunchOverlay.STEP_START, screen.step());
        assertTrue(screen.stepLine(LaunchOverlay.STEP_WAKE).toString().startsWith("Awake"));
        screen.stage(true);
        screen.setStep(LaunchOverlay.STEP_CONNECT);
        assertEquals(LaunchOverlay.STEP_CONNECT, screen.step());
    }
}
