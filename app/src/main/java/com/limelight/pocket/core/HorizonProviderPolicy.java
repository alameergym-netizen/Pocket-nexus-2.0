package com.limelight.pocket.core;

/**
 * Classifies existing launch paths without claiming capabilities from installation alone.
 * An external activity launch is never proof that a game session is running.
 * No IO, permissions, or changes to the existing launcher.
 */
public final class HorizonProviderPolicy {
    public enum Provider { PC_STREAM, PC_LIBRARY, CLOUD, RETRO, ANDROID, NATIVE, SHORTCUT, PC_BROWSER, NEXUS_TOOL, UNKNOWN }
    public enum Observation { INTERNAL_STREAM, EXTERNAL_UNCONFIRMED, PROVIDER_DEPENDENT, NOT_A_GAME, UNKNOWN }
    private HorizonProviderPolicy() {}
    public static Observation observation(Provider p) {
        if (p == null) return Observation.UNKNOWN;
        switch (p) {
            case PC_STREAM:
            case PC_LIBRARY:
                return Observation.INTERNAL_STREAM;
            case CLOUD:
                return Observation.PROVIDER_DEPENDENT;
            case RETRO:
            case ANDROID:
            case NATIVE:
            case SHORTCUT:
                return Observation.EXTERNAL_UNCONFIRMED;
            case PC_BROWSER:
            case NEXUS_TOOL:
                return Observation.NOT_A_GAME;
            default:
                return Observation.UNKNOWN;
        }
    }
}
