package io.github.lida6666.teslaendrod.config;

import io.github.lida6666.teslaendrod.config.PerformanceGuard.ThrottleState;
import io.github.lida6666.teslaendrod.model.PerformanceProfile;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PerformanceGuardTest {

    @Test
    void evaluateReturnsNormalWhenHealthy() {
        assertEquals(ThrottleState.NORMAL, PerformanceGuard.evaluate(22.0, 20.0, 38.0, 46.0));
        assertEquals(ThrottleState.NORMAL, PerformanceGuard.evaluate(37.9, 18.5, 38.0, 46.0));
    }

    @Test
    void evaluateReturnsThrottledOnElevatedMsptOrLowTps() {
        assertEquals(ThrottleState.THROTTLED, PerformanceGuard.evaluate(38.0, 20.0, 38.0, 46.0));
        assertEquals(ThrottleState.THROTTLED, PerformanceGuard.evaluate(28.0, 18.2, 38.0, 46.0));
    }

    @Test
    void evaluateReturnsEmergencyOnSevereMsptOrVeryLowTps() {
        assertEquals(ThrottleState.EMERGENCY, PerformanceGuard.evaluate(46.0, 20.0, 38.0, 46.0));
        assertEquals(ThrottleState.EMERGENCY, PerformanceGuard.evaluate(30.0, 16.4, 38.0, 46.0));
    }

    @Test
    void profileLookupAndResourceOrdering() {
        assertEquals(PerformanceProfile.ECO, PerformanceProfile.fromId("eco"));
        assertEquals(PerformanceProfile.BALANCED, PerformanceProfile.fromId("BALANCED"));
        assertEquals(PerformanceProfile.ULTRA, PerformanceProfile.fromId("ultra"));
        assertNull(PerformanceProfile.fromId("nonexistent"));

        assertTrue(PerformanceProfile.ECO.maxActiveDisplays() < PerformanceProfile.BALANCED.maxActiveDisplays());
        assertTrue(PerformanceProfile.BALANCED.maxActiveDisplays() < PerformanceProfile.ULTRA.maxActiveDisplays());
        assertTrue(PerformanceProfile.ECO.maxParticlesPerTick() < PerformanceProfile.BALANCED.maxParticlesPerTick());
        assertTrue(PerformanceProfile.BALANCED.maxParticlesPerTick() < PerformanceProfile.ULTRA.maxParticlesPerTick());

        for (PerformanceProfile profile : PerformanceProfile.values()) {
            assertEquals(20, profile.pylonAttackIntervalTicks(), profile.id() + " should pulse every 20 ticks (1s)");
            assertEquals(0, profile.pylonAmbientIntervalTicks(), profile.id() + " should disable ambient arcs by default");
        }
    }
}
