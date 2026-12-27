package io.github.lida6666.teslaendrod.model;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Locale;

/**
 * 服务端性能预设档位：默认 {@link #ECO} 专为 2h2g / 1G 堆内存服务器调优。
 */
public enum PerformanceProfile {

    ECO(
            "eco",
            "轻量省电 (2h2g/1G推荐)",
            80,
            550,
            16,
            48.0,
            0.24,
            0.65,
            4,
            2,
            false,
            false,
            2,
            10,
            6,
            16,
            4.0,
            10,
            10
    ),
    BALANCED(
            "balanced",
            "均衡画质 (4h4g/2G+)",
            180,
            1200,
            28,
            64.0,
            0.16,
            0.85,
            5,
            2,
            true,
            false,
            2,
            6,
            4,
            12,
            5.0,
            14,
            16
    ),
    ULTRA(
            "ultra",
            "极限拉满 (高配/单机)",
            600,
            4000,
            64,
            96.0,
            0.09,
            1.0,
            6,
            1,
            true,
            true,
            1,
            3,
            3,
            10,
            7.0,
            20,
            24
    );

    private final String id;
    private final String displayName;
    private final int maxActiveDisplays;
    private final int maxParticlesPerTick;
    private final int maxActiveArcs;
    private final double viewDistance;
    private final double particleStep;
    private final double branchDensity;
    private final int subdivisionCap;
    private final int displayStride;
    private final boolean displaySheathEnabled;
    private final boolean displayOnForks;
    private final int streamIntervalTicks;
    private final int pylonAmbientIntervalTicks;
    private final int pylonBridgeIntervalTicks;
    private final int pylonAttackIntervalTicks;
    private final double conductiveSnapRadius;
    private final int novaAmbientBolts;
    private final int overchargeRadialBolts;

    PerformanceProfile(
            String id,
            String displayName,
            int maxActiveDisplays,
            int maxParticlesPerTick,
            int maxActiveArcs,
            double viewDistance,
            double particleStep,
            double branchDensity,
            int subdivisionCap,
            int displayStride,
            boolean displaySheathEnabled,
            boolean displayOnForks,
            int streamIntervalTicks,
            int pylonAmbientIntervalTicks,
            int pylonBridgeIntervalTicks,
            int pylonAttackIntervalTicks,
            double conductiveSnapRadius,
            int novaAmbientBolts,
            int overchargeRadialBolts
    ) {
        this.id = id;
        this.displayName = displayName;
        this.maxActiveDisplays = maxActiveDisplays;
        this.maxParticlesPerTick = maxParticlesPerTick;
        this.maxActiveArcs = maxActiveArcs;
        this.viewDistance = viewDistance;
        this.particleStep = particleStep;
        this.branchDensity = branchDensity;
        this.subdivisionCap = subdivisionCap;
        this.displayStride = displayStride;
        this.displaySheathEnabled = displaySheathEnabled;
        this.displayOnForks = displayOnForks;
        this.streamIntervalTicks = streamIntervalTicks;
        this.pylonAmbientIntervalTicks = pylonAmbientIntervalTicks;
        this.pylonBridgeIntervalTicks = pylonBridgeIntervalTicks;
        this.pylonAttackIntervalTicks = pylonAttackIntervalTicks;
        this.conductiveSnapRadius = conductiveSnapRadius;
        this.novaAmbientBolts = novaAmbientBolts;
        this.overchargeRadialBolts = overchargeRadialBolts;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public int maxActiveDisplays() { return maxActiveDisplays; }
    public int maxParticlesPerTick() { return maxParticlesPerTick; }
    public int maxActiveArcs() { return maxActiveArcs; }
    public double viewDistance() { return viewDistance; }
    public double particleStep() { return particleStep; }
    public double branchDensity() { return branchDensity; }
    public int subdivisionCap() { return subdivisionCap; }
    public int displayStride() { return displayStride; }
    public boolean displaySheathEnabled() { return displaySheathEnabled; }
    public boolean displayOnForks() { return displayOnForks; }
    public int streamIntervalTicks() { return streamIntervalTicks; }
    public int pylonAmbientIntervalTicks() { return pylonAmbientIntervalTicks; }
    public int pylonBridgeIntervalTicks() { return pylonBridgeIntervalTicks; }
    public int pylonAttackIntervalTicks() { return pylonAttackIntervalTicks; }
    public double conductiveSnapRadius() { return conductiveSnapRadius; }
    public int novaAmbientBolts() { return novaAmbientBolts; }
    public int overchargeRadialBolts() { return overchargeRadialBolts; }

    public static @Nullable PerformanceProfile fromId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(p -> p.id.equals(normalized) || p.name().toLowerCase(Locale.ROOT).equals(normalized))
                .findFirst()
                .orElse(null);
    }
}
