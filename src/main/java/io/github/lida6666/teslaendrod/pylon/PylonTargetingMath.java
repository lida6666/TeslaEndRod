package io.github.lida6666.teslaendrod.pylon;

import org.joml.Vector3f;

/**
 * 纯几何与脉冲调度计算工具（无 Bukkit 依赖，供单元测试直接验证）。
 */
public final class PylonTargetingMath {

    private PylonTargetingMath() {
    }

    public static double effectiveRange(double baseRange, double rangePerLevel, int level) {
        int safeLevel = Math.clamp(level, 1, 10);
        return Math.max(2.0, baseRange) + Math.max(0.0, rangePerLevel) * (safeLevel - 1);
    }

    public static boolean isWithinSphericalRange(Vector3f origin, Vector3f target, double range) {
        if (range <= 0.0) {
            return false;
        }
        return origin.distanceSquared(target) <= range * range;
    }

    public static int effectiveTargetCap(int configuredMaxTargets) {
        return configuredMaxTargets <= 0 ? Integer.MAX_VALUE : configuredMaxTargets;
    }

    public static boolean shouldTriggerPulse(long currentTick, long nextAttackTick) {
        return nextAttackTick >= 0L && currentTick >= nextAttackTick;
    }

    public static long scheduleNextAttackTick(long currentTick, int intervalTicks) {
        return currentTick + Math.max(1, intervalTicks);
    }
}
