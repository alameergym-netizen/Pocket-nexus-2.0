package com.limelight.pocket.core;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.limelight.pocket.core.HorizonProviderPolicy.Provider;
import static com.limelight.pocket.core.HorizonProviderPolicy.Observation;

public class HorizonProviderPolicyTest {
    @Test public void launchTargetsCarryTheirProvider() {
        assertEquals(Provider.PC_STREAM, HorizonLaunchTarget.pc("pc", 1).provider);
        assertEquals(Provider.PC_LIBRARY, HorizonLaunchTarget.pcLibrary("pc", 1, "cmd").provider);
        assertEquals(Provider.CLOUD, HorizonLaunchTarget.cloud("service", "url").provider);
    }
    @Test public void unknownInputIsConservative() {
        assertEquals(Observation.UNKNOWN, HorizonProviderPolicy.observation(null));
        assertEquals(Observation.UNKNOWN, HorizonProviderPolicy.observation(Provider.UNKNOWN));
    }
    @Test public void externalLaunchCannotClaimConfirmedSession() {
        for (Provider p : new Provider[]{Provider.RETRO, Provider.ANDROID, Provider.NATIVE, Provider.SHORTCUT}) {
            assertEquals(Observation.EXTERNAL_UNCONFIRMED, HorizonProviderPolicy.observation(p));
        }
        assertEquals(Observation.PROVIDER_DEPENDENT, HorizonProviderPolicy.observation(Provider.CLOUD));
    }
    @Test public void toolsAreNotGameSessions() {
        assertEquals(Observation.NOT_A_GAME, HorizonProviderPolicy.observation(Provider.PC_BROWSER));
        assertEquals(Observation.NOT_A_GAME, HorizonProviderPolicy.observation(Provider.NEXUS_TOOL));
    }
    @Test public void pcPathsUseInternalStreamObservation() {
        assertEquals(Observation.INTERNAL_STREAM, HorizonProviderPolicy.observation(Provider.PC_STREAM));
        assertEquals(Observation.INTERNAL_STREAM, HorizonProviderPolicy.observation(Provider.PC_LIBRARY));
    }
}
