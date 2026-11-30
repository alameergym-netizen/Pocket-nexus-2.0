package com.limelight.pocket;

import android.os.CancellationSignal;
import android.os.Looper;

import com.limelight.nvstream.http.ComputerDetails;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
@LooperMode(LooperMode.Mode.PAUSED)
public class ConnectionCheckOwnershipTest {
    @Test public void onlyTheCurrentReadCanDeliverItsQueuedResult() throws Exception {
        AtomicInteger callbacks = new AtomicInteger();
        CancellationSignal first = new CancellationSignal();
        Thread completed = ConnectionCheck.run(RuntimeEnvironment.getApplication(), Collections.emptyList(),
                first, result -> callbacks.addAndGet(10));
        completed.join(5000);
        assertFalse(completed.isAlive());
        first.cancel();
        Thread replacement = ConnectionCheck.run(RuntimeEnvironment.getApplication(), Collections.emptyList(),
                new CancellationSignal(), result -> callbacks.incrementAndGet());
        replacement.join(5000);
        assertFalse(replacement.isAlive());
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, callbacks.get());
    }

    @Test public void closingTheCheckStopsProbingTheSelectedPc() throws Exception {
        CancellationSignal read = new CancellationSignal();
        AtomicInteger callbacks = new AtomicInteger();
        try (ServerSocket server = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(5000);
            ComputerDetails pc = new ComputerDetails();
            pc.name = "Local fixture";
            pc.activeAddress = new ComputerDetails.AddressTuple("127.0.0.1", server.getLocalPort());
            Thread worker = ConnectionCheck.run(RuntimeEnvironment.getApplication(), Collections.singletonList(pc),
                    read, result -> callbacks.incrementAndGet());
            try (Socket first = server.accept()) {
                read.cancel();
                worker.join(3000);
                assertFalse(worker.isAlive());
                shadowOf(Looper.getMainLooper()).idle();
                assertEquals(0, callbacks.get());
                server.setSoTimeout(300);
                try (Socket unexpected = server.accept()) {
                    fail("A cancelled check connected to the PC again");
                } catch (SocketTimeoutException expected) {
                    // The fixture received only the initial probe.
                }
            } finally {
                read.cancel();
            }
        }
    }
}
