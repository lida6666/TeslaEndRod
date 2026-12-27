package io.github.lida6666.teslaendrod.config;

import org.bukkit.Bukkit;

/**
 * 动态 TPS / MSPT 自动降级保护器。
 * 每 20 tick 采样一次服务端 MSPT 与 TPS，在低配服负载升高时自动限制粒子与 BlockDisplay。
 */
public final class PerformanceGuard {

    public enum ThrottleState {
        NORMAL("正常"),
        THROTTLED("一级限流"),
        EMERGENCY("应急保护");

        private final String label;

        ThrottleState(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private final PluginConfig config;
    private ThrottleState state = ThrottleState.NORMAL;
    private double lastMspt;
    private double lastTps = 20.0;

    public PerformanceGuard(PluginConfig config) {
        this.config = config;
    }

    /**
     * 纯函数判定当前节流级别，便于 JUnit 单元测试。
     */
    public static ThrottleState evaluate(double mspt, double tps, double throttleMspt, double emergencyMspt) {
        if (mspt >= emergencyMspt || tps < 16.5) {
            return ThrottleState.EMERGENCY;
        }
        if (mspt >= throttleMspt || tps < 18.5) {
            return ThrottleState.THROTTLED;
        }
        return ThrottleState.NORMAL;
    }

    public void tick(long currentTick) {
        if (!config.tpsGuardEnabled()) {
            state = ThrottleState.NORMAL;
            return;
        }
        if (currentTick % 20 != 0) {
            return;
        }
        lastMspt = Bukkit.getAverageTickTime();
        double[] tpsArr = Bukkit.getTPS();
        lastTps = tpsArr.length > 0 ? tpsArr[0] : 20.0;
        state = evaluate(lastMspt, lastTps, config.tpsGuardThrottleMspt(), config.tpsGuardEmergencyMspt());
    }

    public ThrottleState state() {
        return state;
    }

    public double lastMspt() {
        return lastMspt;
    }

    public double lastTps() {
        return lastTps;
    }

    public int effectiveParticleBudget(int baseBudget) {
        return switch (state) {
            case NORMAL -> baseBudget;
            case THROTTLED -> Math.max(100, baseBudget / 2);
            case EMERGENCY -> Math.max(60, baseBudget / 4);
        };
    }

    public boolean allowDisplaySpawn() {
        return state == ThrottleState.NORMAL;
    }

    public boolean allowDecorativeEffects() {
        return state != ThrottleState.EMERGENCY;
    }
}
