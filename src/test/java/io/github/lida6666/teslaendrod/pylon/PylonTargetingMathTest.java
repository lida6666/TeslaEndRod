package io.github.lida6666.teslaendrod.pylon;

import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PylonTargetingMathTest {

    @Test
    void effectiveRangeScalesWithLevelAndClampsBounds() {
        assertEquals(14.0, PylonTargetingMath.effectiveRange(14.0, 1.0, 1), 1e-6);
        assertEquals(16.0, PylonTargetingMath.effectiveRange(14.0, 1.0, 3), 1e-6);
        assertEquals(23.0, PylonTargetingMath.effectiveRange(14.0, 1.0, 10), 1e-6);
        // 超出 1~10 区间会被截断
        assertEquals(14.0, PylonTargetingMath.effectiveRange(14.0, 1.0, 0), 1e-6);
        assertEquals(23.0, PylonTargetingMath.effectiveRange(14.0, 1.0, 25), 1e-6);
        assertEquals(2.0, PylonTargetingMath.effectiveRange(0.5, 0.0, 1), 1e-6);
    }

    @Test
    void sphericalRangeRejectsCubeCornersOutsideRadius() {
        Vector3f origin = new Vector3f(0f, 64f, 0f);
        assertTrue(PylonTargetingMath.isWithinSphericalRange(origin, new Vector3f(14f, 64f, 0f), 14.0));
        assertFalse(PylonTargetingMath.isWithinSphericalRange(origin, new Vector3f(14.01f, 64f, 0f), 14.0));
        // 立方体角落 (10, 10, 10) 到原点距离约 17.32 > 14.0
        assertFalse(PylonTargetingMath.isWithinSphericalRange(origin, new Vector3f(10f, 74f, 10f), 14.0));
        assertTrue(PylonTargetingMath.isWithinSphericalRange(origin, new Vector3f(8f, 72f, 8f), 14.0));
        assertFalse(PylonTargetingMath.isWithinSphericalRange(origin, new Vector3f(0f, 64f, 0f), 0.0));
    }

    @Test
    void effectiveTargetCapTreatsZeroAsUnlimited() {
        assertEquals(Integer.MAX_VALUE, PylonTargetingMath.effectiveTargetCap(0));
        assertEquals(Integer.MAX_VALUE, PylonTargetingMath.effectiveTargetCap(-3));
        assertEquals(16, PylonTargetingMath.effectiveTargetCap(16));
    }

    @Test
    void pulseSchedulingFiresEveryTwentyTicksWithoutSkippingAfterDelay() {
        assertFalse(PylonTargetingMath.shouldTriggerPulse(5L, -1L));
        assertTrue(PylonTargetingMath.shouldTriggerPulse(1L, 0L));

        long next = PylonTargetingMath.scheduleNextAttackTick(100L, 20);
        assertEquals(120L, next);
        assertFalse(PylonTargetingMath.shouldTriggerPulse(119L, next));
        assertTrue(PylonTargetingMath.shouldTriggerPulse(120L, next));
        // 轮询延迟到 tick 123 时仍会触发，不会漏攻
        assertTrue(PylonTargetingMath.shouldTriggerPulse(123L, next));
        assertEquals(143L, PylonTargetingMath.scheduleNextAttackTick(123L, 20));
        assertEquals(124L, PylonTargetingMath.scheduleNextAttackTick(123L, 0));
    }
}
