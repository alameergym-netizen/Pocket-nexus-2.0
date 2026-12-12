package com.limelight.pocket.core;

import java.util.Arrays;

/** Immutable process-local launch identity. Never persisted or logged (URLs/commands may be private). */
public final class HorizonLaunchTarget {
    public final HorizonProviderPolicy.Provider provider;
    private final String[] fields;

    private HorizonLaunchTarget(HorizonProviderPolicy.Provider provider, String... fields) {
        this.provider = provider;
        this.fields = fields.clone();
    }
    public static HorizonLaunchTarget pc(String uuid, int appId) {
        return new HorizonLaunchTarget(HorizonProviderPolicy.Provider.PC_STREAM,
                uuid == null ? "" : uuid, Integer.toString(appId));
    }
    /** Shortcut host/UUID identity without conflating UUID-only games with numeric app IDs. */
    public static HorizonLaunchTarget pcShortcut(String host, String appUuid, int appId, String appName) {
        if (appUuid == null || appUuid.isEmpty()) {
            if (appId > 0) return pc(host, appId);
        }
        String h = host == null ? "" : host;
        if (appUuid != null && !appUuid.isEmpty()) {
            return new HorizonLaunchTarget(HorizonProviderPolicy.Provider.PC_STREAM, h, "uuid", appUuid);
        }
        return new HorizonLaunchTarget(HorizonProviderPolicy.Provider.PC_STREAM, h,
                "shortcut", appName == null ? "" : appName);
    }
    public enum PcAppMatch { IDLE, SAME, DIFFERENT, UNKNOWN }

    /** A missing UUID is not an identity. Positive numeric IDs remain a legacy fallback. */
    public static PcAppMatch compareRunningPcApp(int runningId, String runningUuid, int requestedId, String requestedUuid) {
        boolean runningHasUuid = runningUuid != null && !runningUuid.trim().isEmpty();
        boolean requestedHasUuid = requestedUuid != null && !requestedUuid.trim().isEmpty();
        if (runningId == 0 && !runningHasUuid) return PcAppMatch.IDLE;
        if (runningHasUuid && requestedHasUuid) {
            return runningUuid.equalsIgnoreCase(requestedUuid) ? PcAppMatch.SAME : PcAppMatch.DIFFERENT;
        }
        if (runningId > 0 && requestedId > 0) {
            return runningId == requestedId ? PcAppMatch.SAME : PcAppMatch.DIFFERENT;
        }
        return PcAppMatch.UNKNOWN;
    }

    public static boolean sameRunningPcApp(int runningId, String runningUuid, int requestedId, String requestedUuid) {
        return compareRunningPcApp(runningId, runningUuid, requestedId, requestedUuid) == PcAppMatch.SAME;
    }
    public static HorizonLaunchTarget cloud(String service, String url) {
        return new HorizonLaunchTarget(HorizonProviderPolicy.Provider.CLOUD,
                service == null ? "" : service, url == null ? "" : url);
    }
    /** A game of the PC's own library (by its page id and launch command). */
    public static HorizonLaunchTarget pcLibrary(String uuid, int pageId, String command) {
        return new HorizonLaunchTarget(HorizonProviderPolicy.Provider.PC_LIBRARY,
                uuid == null ? "" : uuid, Integer.toString(pageId), command == null ? "" : command);
    }
    public boolean isGameRequest() {
        switch (HorizonProviderPolicy.observation(provider)) {
            case INTERNAL_STREAM:
            case EXTERNAL_UNCONFIRMED:
            case PROVIDER_DEPENDENT: return true;
            default: return false;
        }
    }
    @Override public boolean equals(Object obj) {
        if (!(obj instanceof HorizonLaunchTarget)) return false;
        HorizonLaunchTarget other = (HorizonLaunchTarget)obj;
        return provider == other.provider && Arrays.equals(fields, other.fields);
    }
    @Override public int hashCode() { return 31 * provider.hashCode() + Arrays.hashCode(fields); }
}
