package io.github.lida6666.teslaendrod.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ParticleRateScalerTest {

    @Test
    void parsePercentAcceptsNumbersStringsPercentSignsAndClamps() {
        assertEquals(50, ParticleRateScaler.parsePercent(50, 100));
        assertEquals(75, ParticleRateScaler.parsePercent(75.4, 50));
        assertEquals(50, ParticleRateScaler.parsePercent("50%", 100));
        assertEquals(30, ParticleRateScaler.parsePercent(" 30 % ", 100));
        assertEquals(0, ParticleRateScaler.parsePercent(-10, 50));
        assertEquals(200, ParticleRateScaler.parsePercent("250%", 50));
        assertEquals(50, ParticleRateScaler.parsePercent(null, 50));
        assertEquals(50, ParticleRateScaler.parsePercent("invalid", 50));
        assertEquals(50, ParticleRateScaler.parsePercent("", 50));
        assertEquals(50, ParticleRateScaler.parsePercent(Double.NaN, 50));
    }

    @Test
    void scaleBudgetHandlesZeroClampsAndProportions() {
        assertEquals(0, ParticleRateScaler.scaleBudget(550, 0));
        assertEquals(0, ParticleRateScaler.scaleBudget(0, 100));
        assertEquals(12, ParticleRateScaler.scaleBudget(50, 10));
        assertEquals(275, ParticleRateScaler.scaleBudget(550, 50));
        assertEquals(550, ParticleRateScaler.scaleBudget(550, 100));
        assertEquals(1100, ParticleRateScaler.scaleBudget(550, 200));
    }

    @Test
    void coronaStrideAndStepKeepFullLengthDensityProportional() {
        assertEquals(0, ParticleRateScaler.coronaStride(25));
        assertEquals(0, ParticleRateScaler.coronaStride(35));
        assertEquals(2, ParticleRateScaler.coronaStride(36));
        assertEquals(2, ParticleRateScaler.coronaStride(50));
        assertEquals(1, ParticleRateScaler.coronaStride(75));
        assertEquals(1, ParticleRateScaler.coronaStride(100));

        double baseStep = 0.24;
        assertEquals(Double.POSITIVE_INFINITY, ParticleRateScaler.scaleStep(baseStep, 0));
        assertEquals(baseStep, ParticleRateScaler.scaleStep(baseStep, 100), 1e-6);
        assertEquals(0.36, ParticleRateScaler.scaleStep(baseStep, 50), 1e-6);
        assertEquals(0.48, ParticleRateScaler.scaleStep(baseStep, 25), 1e-6);
        assertEquals(0.12, ParticleRateScaler.scaleStep(baseStep, 200), 1e-6);

        // 验证每格平均发包数（核心 1 + 外晕比例）/ step 在各档位近似等于 100% 基准的 percent%
        double basePacketsPerBlock = 2.0 / baseStep;
        for (int p : new int[]{25, 50, 75, 100, 150, 200}) {
            int stride = ParticleRateScaler.coronaStride(p);
            double packetsPerSample = stride == 0 ? 1.0 : (1.0 + 1.0 / stride);
            double actualDensity = packetsPerSample / ParticleRateScaler.scaleStep(baseStep, p);
            double expectedDensity = basePacketsPerBlock * (p / 100.0);
            assertEquals(expectedDensity, actualDensity, 0.05, "Mismatch packet density at " + p + "%");
        }
    }

    @Test
    void scaleCountAndIntervalRespectZeroAndMinimums() {
        assertEquals(0, ParticleRateScaler.scaleCount(8, 0, 1));
        assertEquals(1, ParticleRateScaler.scaleCount(8, 5, 1));
        assertEquals(4, ParticleRateScaler.scaleCount(8, 50, 1));
        assertEquals(8, ParticleRateScaler.scaleCount(8, 100, 1));
        assertEquals(16, ParticleRateScaler.scaleCount(8, 200, 1));

        assertEquals(0, ParticleRateScaler.scaleInterval(10, 0));
        assertEquals(40, ParticleRateScaler.scaleInterval(10, 25));
        assertEquals(20, ParticleRateScaler.scaleInterval(10, 50));
        assertEquals(10, ParticleRateScaler.scaleInterval(10, 100));
        assertEquals(5, ParticleRateScaler.scaleInterval(10, 200));
        assertEquals(1, ParticleRateScaler.scaleInterval(1, 200));
    }

    @Test
    void scaleAfterglowTicksFollowsStepTiers() {
        assertEquals(0, ParticleRateScaler.scaleAfterglowTicks(6, 0));
        assertEquals(0, ParticleRateScaler.scaleAfterglowTicks(6, 39));
        assertEquals(2, ParticleRateScaler.scaleAfterglowTicks(6, 40));
        assertEquals(1, ParticleRateScaler.scaleAfterglowTicks(3, 50));
        assertEquals(5, ParticleRateScaler.scaleAfterglowTicks(6, 80));
        assertEquals(5, ParticleRateScaler.scaleAfterglowTicks(6, 150));
        assertEquals(0, ParticleRateScaler.scaleAfterglowTicks(1, 100));
    }
}
