package com.limelight.binding.audio;

import android.app.Application;
import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

import com.limelight.nvstream.jni.MoonBridge;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;
import org.robolectric.shadows.AudioDeviceInfoBuilder;
import static org.robolectric.Shadows.shadowOf;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertSame;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, application = Application.class)
public class HorizonAudioOutputTest {
    @Test public void staleRoutePanelCannotChangeAReplacementStream() {
        RoutingTrack track = playingTrack();
        RoutingTrack replacement = playingTrack();
        try {
            HorizonAudioRoute.register(track, new HorizonAudioStats());
            HorizonAudioRoute.Snapshot oldPanel = HorizonAudioRoute.snapshot();
            assertNotNull(oldPanel);
            HorizonAudioRoute.register(replacement, new HorizonAudioStats());
            HorizonAudioRoute.Snapshot current = HorizonAudioRoute.snapshot();
            HorizonAudioRoute.clear(track);
            assertFalse(HorizonAudioRoute.requestOutput(RuntimeEnvironment.getApplication(), oldPanel, null));
            assertEquals(0, replacement.requests);
            assertTrue(HorizonAudioRoute.requestOutput(RuntimeEnvironment.getApplication(), current, null));
            assertEquals(1, replacement.requests);
            replacement.accepts = false;
            assertFalse(HorizonAudioRoute.requestOutput(RuntimeEnvironment.getApplication(), current, null));
            assertEquals(2, replacement.requests);
            HorizonAudioRoute.clear(replacement);
            assertFalse(HorizonAudioRoute.requestOutput(RuntimeEnvironment.getApplication(), current, null));
            assertEquals(2, replacement.requests);
        } finally {
            HorizonAudioRoute.clear(track);
            HorizonAudioRoute.clear(replacement);
            track.release();
            replacement.release();
        }
    }

    @Test public void deadTrackResumesWithFreshAudioAndRetainsDeliveryErrors() {
        RecoveringRenderer renderer = new RecoveringRenderer();
        try {
            renderer.open();
            RoutingTrack initial = renderer.outputs.get(0);
            HorizonAudioRoute.Snapshot oldPanel = HorizonAudioRoute.snapshot();
            Context context = RuntimeEnvironment.getApplication();
            AudioDeviceInfo headset = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_USB_HEADSET).build();
            AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            shadowOf(manager).addOutputDevice(headset, false);
            assertTrue(HorizonAudioRoute.requestOutput(context, oldPanel, headset));
            renderer.playDecodedAudio(new short[]{1, 2}, 0);
            initial.dead = true;
            renderer.playDecodedAudio(new short[]{3, 4}, 0);

            assertEquals(2, renderer.outputs.size());
            assertEquals(AudioTrack.STATE_UNINITIALIZED, initial.getState());
            assertFalse(HorizonAudioRoute.requestOutput(RuntimeEnvironment.getApplication(), oldPanel, null));
            HorizonAudioRoute.Snapshot recovered = HorizonAudioRoute.snapshot();
            assertNotNull(recovered);
            assertEquals(1, recovered.delivery.writeErrors);
            assertEquals(-1, recovered.delivery.queuedAudioMs(2, 48000, 0, 1, 1), 0);
            RoutingTrack current = renderer.outputs.get(1);
            assertSame(headset, current.preferred);
            assertEquals(1, current.requests);
            assertEquals(0, current.writes);
            renderer.playDecodedAudio(new short[]{5, 6}, 0);
            assertEquals(1, current.writes);
            assertEquals(5, current.firstSample);
        } finally { renderer.cleanup(); }
    }

    @Test public void serverRestartBacksOffAndAnOldStreamCannotReopenAfterStop() {
        RecoveringRenderer renderer = new RecoveringRenderer();
        RoutingTrack other = null;
        try {
            renderer.open();
            RoutingTrack failed = renderer.outputs.get(0);
            failed.dead = true;
            renderer.unavailable = true;
            short[] block = {1, 2};
            renderer.playDecodedAudio(block, 0);
            for (int i = 0; i < 20; i++) renderer.playDecodedAudio(block, 0);
            assertEquals(2, renderer.attempts);
            assertEquals(1, failed.writes);

            renderer.unavailable = false;
            ShadowSystemClock.advanceBy(Duration.ofMillis(1100));
            renderer.playDecodedAudio(block, 0);
            assertEquals(3, renderer.attempts);
            other = playingTrack();
            HorizonAudioRoute.register(other, new HorizonAudioStats());
            renderer.outputs.get(1).dead = true;
            renderer.playDecodedAudio(block, 0);
            renderer.stop();
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2));
            renderer.playDecodedAudio(block, 0);
            renderer.cleanup();
            assertEquals(3, renderer.attempts);
            assertTrue(HorizonAudioRoute.owns(other));
        } finally {
            renderer.cleanup();
            if (other != null) {
                HorizonAudioRoute.clear(other);
                other.release();
            }
        }
    }

    private static final class RecoveringRenderer extends AndroidAudioRenderer {
        final List<RoutingTrack> outputs = new ArrayList<>();
        int attempts;
        boolean unavailable;
        int bufferBytes;
        boolean lowLatency;

        RecoveringRenderer() { super(RuntimeEnvironment.getApplication(), false); }

        void open() {
            assertEquals(0, setup(new MoonBridge.AudioConfiguration(2, 3), 48000, 240));
            start();
        }

        @Override AudioTrack createAudioTrack(int channels, int rate, int bytes, boolean low) {
            attempts++;
            assertEquals(AudioFormat.CHANNEL_OUT_STEREO, channels);
            assertEquals(48000, rate);
            if (outputs.isEmpty()) {
                bufferBytes = bytes;
                lowLatency = low;
            } else {
                assertEquals(bufferBytes, bytes);
                assertEquals(lowLatency, low);
            }
            if (unavailable) throw new IllegalStateException("Audio server restarting");
            RoutingTrack output = new RoutingTrack();
            outputs.add(output);
            return output;
        }
    }

    private static RoutingTrack playingTrack() {
        RoutingTrack track = new RoutingTrack();
        track.play();
        return track;
    }

    /** Simulate the platform accepting or refusing a routing request after Nexus checks ownership. */
    private static final class RoutingTrack extends AudioTrack {
        int requests;
        int writes;
        short firstSample;
        boolean dead;

        @Override public int write(short[] data, int offset, int length) {
            writes++;
            firstSample = data[offset];
            return dead ? AudioTrack.ERROR_DEAD_OBJECT : length;
        }
        boolean accepts = true;
        AudioDeviceInfo preferred;

        RoutingTrack() {
            super(AudioManager.STREAM_MUSIC, 48000, AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT, 32768, AudioTrack.MODE_STREAM);
        }

        @Override public boolean setPreferredDevice(AudioDeviceInfo device) {
            requests++;
            if (accepts) preferred = device;
            return accepts;
        }
    }
}
