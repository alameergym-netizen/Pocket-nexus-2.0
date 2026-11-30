package com.limelight.pocket.core;

import com.limelight.LimeLog;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.ComputerDetails.AddressTuple;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/** Probe saved addresses concurrently, then prefer local, manual, WAN and IPv6 in that order. */
public final class HorizonHostPoll {
    public interface Probe {
        ComputerDetails query(AddressTuple address);
    }

    private HorizonHostPoll() {}

    public static ComputerDetails poll(ComputerDetails pc, Probe probe) throws InterruptedException {
        AddressTuple[] addresses = {pc.localAddress, pc.manualAddress, pc.remoteAddress, pc.ipv6Address};
        Map<AddressTuple, FutureTask<ComputerDetails>> attempts = new LinkedHashMap<>();
        try {
            for (AddressTuple address : addresses) {
                if (address == null || attempts.containsKey(address)) continue;
                FutureTask<ComputerDetails> attempt = new FutureTask<>(() -> probe.query(address));
                attempts.put(address, attempt);
                new Thread(attempt, "PC discovery - " + address).start();
            }
            for (Map.Entry<AddressTuple, FutureTask<ComputerDetails>> entry : attempts.entrySet()) {
                try {
                    ComputerDetails result = entry.getValue().get();
                    if (result != null) {
                        result.activeAddress = entry.getKey();
                        return result;
                    }
                } catch (ExecutionException failed) {
                    Throwable cause = failed.getCause();
                    if (cause instanceof Error) throw (Error) cause;
                    LimeLog.warning("PC discovery route failed: " + cause.getClass().getSimpleName());
                }
            }
            return null;
        } finally {
            for (FutureTask<ComputerDetails> attempt : attempts.values()) attempt.cancel(true);
        }
    }
}
