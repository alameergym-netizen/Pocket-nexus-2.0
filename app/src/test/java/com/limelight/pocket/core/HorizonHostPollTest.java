package com.limelight.pocket.core;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.ComputerDetails.AddressTuple;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static org.junit.Assert.*;

public class HorizonHostPollTest {
    private static AddressTuple address(int port) { return new AddressTuple("127.0.0.1", port); }

    @Test(timeout = 5000) public void failedLocalRouteFallsBackToOneManualProbe() throws Exception {
        ComputerDetails host = new ComputerDetails();
        host.localAddress = address(1);
        host.manualAddress = address(2);
        host.remoteAddress = address(2);
        AtomicInteger calls = new AtomicInteger();
        ComputerDetails response = new ComputerDetails();
        ComputerDetails result = HorizonHostPoll.poll(host, route -> {
            calls.incrementAndGet();
            if (route.equals(host.localAddress)) throw new IllegalStateException("Transport unavailable");
            return response;
        });
        assertSame(response, result);
        assertSame(host.manualAddress, result.activeAddress);
        assertEquals(2, calls.get());
    }

    @Test(timeout = 5000) public void fasterWanResponseCannotOverrideWorkingLocalRoute() throws Exception {
        ComputerDetails host = new ComputerDetails();
        host.localAddress = address(1);
        host.remoteAddress = address(2);
        CountDownLatch remoteQueried = new CountDownLatch(1);
        ComputerDetails result = HorizonHostPoll.poll(host, route -> {
            if (route.equals(host.remoteAddress)) remoteQueried.countDown();
            else await(remoteQueried);
            return new ComputerDetails();
        });
        assertSame(host.localAddress, result.activeAddress);
    }

    @Test(timeout = 5000) public void stoppingDiscoveryInterruptsEveryPendingAddress() throws Exception {
        ComputerDetails host = new ComputerDetails();
        host.localAddress = address(1);
        host.ipv6Address = address(2);
        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch stopped = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<Throwable> outcome = new AtomicReference<>();
        Thread discovery = new Thread(() -> {
            try {
                HorizonHostPoll.poll(host, route -> {
                    started.countDown();
                    try { release.await(); }
                    catch (InterruptedException cancelled) { stopped.countDown(); }
                    return null;
                });
            } catch (InterruptedException cancelled) { outcome.set(cancelled); }
        });
        discovery.start();
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS));
            discovery.interrupt();
            discovery.join(2000);
            assertFalse(discovery.isAlive());
            assertTrue(outcome.get() instanceof InterruptedException);
            assertTrue(stopped.await(2, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            discovery.interrupt();
        }
    }

    private static void await(CountDownLatch signal) {
        try { assertTrue(signal.await(2, TimeUnit.SECONDS)); }
        catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
    }
}
