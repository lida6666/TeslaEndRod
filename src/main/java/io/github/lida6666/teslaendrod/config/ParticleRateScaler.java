package io.github.lida6666.teslaendrod.config;

import org.jetbrains.annotations.Nullable;

/**
 * 粒子特效率（0% ~ 200%）纯计算缩放工具（无 Bukkit 依赖，供单元测试直接验证）。
 * <p>
 * 协同缩放采样步长、外晕层抽稀、预算、余晖帧数与装饰频率，使电弧保持全长不断裂的同时显著降低发包带宽。
 */
public final class ParticleRateScaler {

    public static final int DEFAULT_PERCENT = 50;
    public static final int MIN_PERCENT = 0;
    public static final int MAX_PERCENT = 200;

    private ParticleRateScaler() {
    }

    public static int clampPercent(int rawPercent) {
        return Math.clamp(rawPercent, MIN_PERCENT, MAX_PERCENT);
    }

    /**
     * 解析 YAML 中的粒子百分比（支持整数 {@code 50}、小数 {@code 50.0} 及字符串 {@code "50%"} / {@code " 30 % "}）。
     */
    public static int parsePercent(@Nullable Object raw, int defaultPercent) {
        int fallback = clampPercent(defaultPercent);
        if (raw == null) {
            return fallback;
        }
        if (raw instanceof Number number) {
            double val = number.doubleValue();
            return Double.isFinite(val) ? clampPercent((int) Math.round(val)) : fallback;
        }
        String text = raw.toString().trim();
        if (text.isEmpty()) {
            return fallback;
        }
        if (text.endsWith("%")) {
            text = text.substring(0, text.length() - 1).trim();
        }
        try {
            double val = Double.parseDouble(text);
            return Double.isFinite(val) ? clampPercent((int) Math.round(val)) : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    public static int scaleBudget(int baseBudget, int percent) {
        int p = clampPercent(percent);
        if (p <= 0 || baseBudget <= 0) {
            return 0;
        }
        return Math.max(12, (int) Math.round(baseBudget * (p / 100.0)));
    }

    /**
     * 外晕 {@code DUST_COLOR_TRANSITION} 抽稀步进：
     * {@code 0} = 关闭外晕（1~35%），{@code 2} = 隔点发送（36~74%），{@code 1} = 全发（75~200%）。
     */
    public static int coronaStride(int percent) {
        int p = clampPercent(percent);
        if (p <= 35) {
            return 0;
        }
        return p < 75 ? 2 : 1;
    }

    /**
     * 根据外晕抽稀比例协同调整采样步长，确保总发包密度近似正比于 {@code percent} 且 {@code 100%} 保持原值。
     */
    public static double scaleStep(double baseStep, int percent) {
        int p = clampPercent(percent);
        if (p <= 0) {
            return Double.POSITIVE_INFINITY;
        }
        double rate = p / 100.0;
        if (p <= 35) {
            return Math.clamp(baseStep / (2.0 * rate), 0.06, 2.0);
        }
        if (p < 75) {
            return Math.clamp((baseStep * 0.75) / rate, 0.06, 2.0);
        }
        return Math.clamp(baseStep / rate, 0.06, 2.0);
    }

    public static int scaleCount(int baseCount, int percent, int minWhenEnabled) {
        int p = clampPercent(percent);
        if (p <= 0 || baseCount <= 0) {
            return 0;
        }
        return Math.max(minWhenEnabled, (int) Math.round(baseCount * (p / 100.0)));
    }

    public static int scaleInterval(int baseInterval, int percent) {
        int p = clampPercent(percent);
        if (p <= 0) {
            return 0;
        }
        return Math.max(1, (int) Math.round(baseInterval * 100.0 / p));
    }

    public static int scaleAfterglowTicks(int lifeTicks, int percent) {
        int p = clampPercent(percent);
        if (p < 40 || lifeTicks <= 1) {
            return 0;
        }
        if (p < 80) {
            return Math.max(1, (lifeTicks - 1) / 2);
        }
        return lifeTicks - 1;
    }
}
