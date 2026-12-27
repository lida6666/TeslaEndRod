package io.github.lida6666.teslaendrod.config;

import io.github.lida6666.teslaendrod.model.PerformanceProfile;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 强类型配置封装，支持性能预设切换（eco / balanced / ultra）、自动索敌参数与热重载。
 */
public final class PluginConfig {

    private final JavaPlugin plugin;

    private PerformanceProfile profile;
    private double viewDistance;
    private int maxActiveDisplays;
    private int maxParticlesPerTick;
    private int maxActiveArcs;
    private int maxPylonsTickedPerTick;
    private boolean tpsGuardEnabled;
    private double tpsGuardThrottleMspt;
    private double tpsGuardEmergencyMspt;

    private double baseRange;
    private double rangePerLevel;
    private int baseChainTargets;
    private int chainTargetsPerLevel;
    private double chainJumpRange;

    private boolean autoAimEnabled;
    private double autoAimConeAngleDegrees;
    private double autoAimMinConeRadius;
    private boolean autoAimRequireLineOfSight;
    private boolean autoAimPrioritizeHostiles;
    private double firstPersonClearRadius;
    private double flashMinEyeDistance;

    private double particleStep;
    private double branchDensity;
    private int subdivisionCap;
    private int displayStride;
    private boolean displaySheathEnabled;
    private boolean displayOnForks;
    private int streamIntervalTicks;
    private int novaAmbientBolts;
    private int overchargeRadialBolts;
    private boolean enableBlockDisplayBeams;
    private boolean enableTrailStreamers;
    private boolean enableColoredFlashes;
    private boolean enableSonicBoomOnOvercharge;
    private boolean enableHandCorona;
    private double conductiveBlockSnapRadius;

    private boolean damageEnabled;
    private boolean damagePvp;
    private boolean damageHurtTamedPets;
    private double continuousDamagePerHit;
    private double snapDamage;
    private double chainStormDamage;
    private double novaDamage;
    private double overchargeDamage;
    private double damageLevelMultiplier;

    private int cooldownSnap;
    private int cooldownChainStorm;
    private int cooldownTeslaNova;
    private int cooldownOverchargeBeam;

    private boolean pylonEnabled;
    private int pylonAmbientArcIntervalTicks;
    private int pylonBridgeIntervalTicks;
    private double pylonBridgeRange;
    private double pylonAttackRange;
    private double pylonRangePerLevel;
    private boolean pylonAttackHostiles;
    private double pylonAttackDamage;
    private int pylonAttackIntervalTicks;
    private int pylonMaxTargetsPerPulse;
    private boolean pylonRequireLineOfSight;
    private boolean pylonRedstonePulse;

    private boolean soundEnabled;
    private double soundVolumeMultiplier;

    public PluginConfig(JavaPlugin plugin) {
        this.plugin = plugin;
        plugin.saveDefaultConfig();
        reload();
    }

    public void reload() {
        plugin.reloadConfig();
        FileConfiguration c = plugin.getConfig();

        PerformanceProfile parsed = PerformanceProfile.fromId(c.getString("performance.profile", "eco"));
        profile = parsed != null ? parsed : PerformanceProfile.ECO;

        double rawView = c.getDouble("performance.view-distance", -1.0);
        viewDistance = rawView > 0.0 ? Math.clamp(rawView, 16.0, 160.0) : profile.viewDistance();

        int rawDisplays = c.getInt("performance.max-active-displays", -1);
        maxActiveDisplays = rawDisplays > 0 ? Math.clamp(rawDisplays, 10, 2000) : profile.maxActiveDisplays();

        int rawParticles = c.getInt("performance.max-particles-per-tick", -1);
        maxParticlesPerTick = rawParticles > 0 ? Math.clamp(rawParticles, 80, 12000) : profile.maxParticlesPerTick();

        int rawArcs = c.getInt("performance.max-active-arcs", -1);
        maxActiveArcs = rawArcs > 0 ? Math.clamp(rawArcs, 4, 256) : profile.maxActiveArcs();

        maxPylonsTickedPerTick = Math.clamp(c.getInt("performance.max-pylons-ticked-per-tick", 12), 1, 128);
        tpsGuardEnabled = c.getBoolean("performance.tps-guard.enabled", true);
        tpsGuardThrottleMspt = Math.clamp(c.getDouble("performance.tps-guard.throttle-mspt", 38.0), 20.0, 100.0);
        tpsGuardEmergencyMspt = Math.clamp(c.getDouble("performance.tps-guard.emergency-mspt", 46.0), tpsGuardThrottleMspt + 1.0, 200.0);

        baseRange = Math.max(4.0, c.getDouble("arc.base-range", 26.0));
        rangePerLevel = Math.max(0.0, c.getDouble("arc.range-per-level", 6.0));
        baseChainTargets = Math.max(1, c.getInt("arc.base-chain-targets", 3));
        chainTargetsPerLevel = Math.max(0, c.getInt("arc.chain-targets-per-level", 2));
        chainJumpRange = Math.max(2.0, c.getDouble("arc.chain-jump-range", 11.0));

        autoAimEnabled = c.getBoolean("arc.auto-aim.enabled", true);
        autoAimConeAngleDegrees = Math.clamp(c.getDouble("arc.auto-aim.cone-angle-degrees", 24.0), 5.0, 60.0);
        autoAimMinConeRadius = Math.clamp(c.getDouble("arc.auto-aim.min-cone-radius", 3.0), 0.8, 8.0);
        autoAimRequireLineOfSight = c.getBoolean("arc.auto-aim.require-line-of-sight", true);
        autoAimPrioritizeHostiles = c.getBoolean("arc.auto-aim.prioritize-hostiles", true);
        firstPersonClearRadius = Math.clamp(c.getDouble("arc.first-person-clear-radius", 2.8), 0.0, 6.0);
        flashMinEyeDistance = Math.clamp(c.getDouble("arc.flash-min-eye-distance", 5.0), 0.0, 24.0);

        double rawStep = c.getDouble("arc.particle-step", -1.0);
        particleStep = rawStep > 0.0 ? Math.clamp(rawStep, 0.04, 0.75) : profile.particleStep();

        double rawDensity = c.getDouble("arc.branch-density", -1.0);
        branchDensity = rawDensity > 0.0 ? Math.clamp(rawDensity, 0.2, 3.0) : profile.branchDensity();

        double rawSnap = c.getDouble("arc.conductive-block-snap-radius", -1.0);
        conductiveBlockSnapRadius = rawSnap >= 0.0 ? Math.min(8.0, rawSnap) : profile.conductiveSnapRadius();

        subdivisionCap = profile.subdivisionCap();
        displayStride = profile.displayStride();
        displaySheathEnabled = profile.displaySheathEnabled();
        displayOnForks = profile.displayOnForks();
        streamIntervalTicks = profile.streamIntervalTicks();
        novaAmbientBolts = profile.novaAmbientBolts();
        overchargeRadialBolts = profile.overchargeRadialBolts();

        enableBlockDisplayBeams = c.getBoolean("arc.enable-block-display-beams", true);
        enableTrailStreamers = c.getBoolean("arc.enable-trail-streamers", true);
        enableColoredFlashes = c.getBoolean("arc.enable-colored-flashes", true);
        enableSonicBoomOnOvercharge = c.getBoolean("arc.enable-sonic-boom-on-overcharge", true);
        enableHandCorona = c.getBoolean("arc.enable-hand-corona", true);

        damageEnabled = c.getBoolean("damage.enabled", true);
        damagePvp = c.getBoolean("damage.pvp", false);
        damageHurtTamedPets = c.getBoolean("damage.hurt-tamed-pets", false);
        continuousDamagePerHit = Math.max(0.0, c.getDouble("damage.continuous-damage-per-hit", 2.5));
        snapDamage = Math.max(0.0, c.getDouble("damage.snap-damage", 7.0));
        chainStormDamage = Math.max(0.0, c.getDouble("damage.chain-storm-damage", 8.5));
        novaDamage = Math.max(0.0, c.getDouble("damage.nova-damage", 10.0));
        overchargeDamage = Math.max(0.0, c.getDouble("damage.overcharge-damage", 16.0));
        damageLevelMultiplier = Math.max(0.0, c.getDouble("damage.damage-level-multiplier", 0.25));

        cooldownSnap = Math.max(0, c.getInt("cooldown-ticks.snap", 5));
        cooldownChainStorm = Math.max(0, c.getInt("cooldown-ticks.chain-storm", 22));
        cooldownTeslaNova = Math.max(0, c.getInt("cooldown-ticks.tesla-nova", 45));
        cooldownOverchargeBeam = Math.max(0, c.getInt("cooldown-ticks.overcharge-beam", 55));

        pylonEnabled = c.getBoolean("pylon.enabled", true);
        int rawAmbient = c.getInt("pylon.ambient-arc-interval-ticks", 0);
        pylonAmbientArcIntervalTicks = rawAmbient < 0 ? profile.pylonAmbientIntervalTicks() : rawAmbient;
        pylonBridgeIntervalTicks = profile.pylonBridgeIntervalTicks();
        pylonBridgeRange = Math.max(0.0, c.getDouble("pylon.bridge-range", 0.0));
        pylonAttackRange = Math.max(2.0, c.getDouble("pylon.attack-range", 14.0));
        pylonRangePerLevel = Math.max(0.0, c.getDouble("pylon.range-per-level", 1.0));
        pylonAttackHostiles = c.getBoolean("pylon.attack-hostiles", true);
        pylonAttackDamage = Math.max(0.0, c.getDouble("pylon.attack-damage", 6.0));
        int rawAttackInterval = c.getInt("pylon.attack-interval-ticks", 20);
        pylonAttackIntervalTicks = rawAttackInterval > 0 ? Math.max(2, rawAttackInterval) : profile.pylonAttackIntervalTicks();
        pylonMaxTargetsPerPulse = Math.max(0, c.getInt("pylon.max-targets-per-pulse", 16));
        pylonRequireLineOfSight = c.getBoolean("pylon.require-line-of-sight", true);
        pylonRedstonePulse = c.getBoolean("pylon.redstone-pulse-on-zap", true);

        soundEnabled = c.getBoolean("sound.enabled", true);
        soundVolumeMultiplier = Math.clamp(c.getDouble("sound.volume-multiplier", 1.0), 0.0, 2.5);
    }

    public void setProfileAndSave(PerformanceProfile newProfile) {
        plugin.getConfig().set("performance.profile", newProfile.id());
        plugin.saveConfig();
        reload();
    }

    public void setAutoAimEnabledAndSave(boolean enabled) {
        plugin.getConfig().set("arc.auto-aim.enabled", enabled);
        plugin.saveConfig();
        reload();
    }

    public void setAutoAimAngleAndSave(double angleDegrees) {
        plugin.getConfig().set("arc.auto-aim.cone-angle-degrees", Math.clamp(angleDegrees, 5.0, 60.0));
        plugin.saveConfig();
        reload();
    }

    public PerformanceProfile profile() { return profile; }
    public double viewDistance() { return viewDistance; }
    public int maxActiveDisplays() { return maxActiveDisplays; }
    public int maxParticlesPerTick() { return maxParticlesPerTick; }
    public int maxActiveArcs() { return maxActiveArcs; }
    public int maxPylonsTickedPerTick() { return maxPylonsTickedPerTick; }
    public boolean tpsGuardEnabled() { return tpsGuardEnabled; }
    public double tpsGuardThrottleMspt() { return tpsGuardThrottleMspt; }
    public double tpsGuardEmergencyMspt() { return tpsGuardEmergencyMspt; }

    public double baseRange() { return baseRange; }
    public double rangePerLevel() { return rangePerLevel; }
    public int baseChainTargets() { return baseChainTargets; }
    public int chainTargetsPerLevel() { return chainTargetsPerLevel; }
    public double chainJumpRange() { return chainJumpRange; }

    public boolean autoAimEnabled() { return autoAimEnabled; }
    public double autoAimConeAngleDegrees() { return autoAimConeAngleDegrees; }
    public double autoAimMinConeRadius() { return autoAimMinConeRadius; }
    public boolean autoAimRequireLineOfSight() { return autoAimRequireLineOfSight; }
    public boolean autoAimPrioritizeHostiles() { return autoAimPrioritizeHostiles; }
    public double firstPersonClearRadius() { return firstPersonClearRadius; }
    public double flashMinEyeDistance() { return flashMinEyeDistance; }

    public double particleStep() { return particleStep; }
    public double branchDensity() { return branchDensity; }
    public int subdivisionCap() { return subdivisionCap; }
    public int displayStride() { return displayStride; }
    public boolean displaySheathEnabled() { return displaySheathEnabled; }
    public boolean displayOnForks() { return displayOnForks; }
    public int streamIntervalTicks() { return streamIntervalTicks; }
    public int novaAmbientBolts() { return novaAmbientBolts; }
    public int overchargeRadialBolts() { return overchargeRadialBolts; }
    public boolean enableBlockDisplayBeams() { return enableBlockDisplayBeams; }
    public boolean enableTrailStreamers() { return enableTrailStreamers; }
    public boolean enableColoredFlashes() { return enableColoredFlashes; }
    public boolean enableSonicBoomOnOvercharge() { return enableSonicBoomOnOvercharge; }
    public boolean enableHandCorona() { return enableHandCorona; }
    public double conductiveBlockSnapRadius() { return conductiveBlockSnapRadius; }

    public boolean damageEnabled() { return damageEnabled; }
    public boolean damagePvp() { return damagePvp; }
    public boolean damageHurtTamedPets() { return damageHurtTamedPets; }
    public double continuousDamagePerHit() { return continuousDamagePerHit; }
    public double snapDamage() { return snapDamage; }
    public double chainStormDamage() { return chainStormDamage; }
    public double novaDamage() { return novaDamage; }
    public double overchargeDamage() { return overchargeDamage; }
    public double damageLevelMultiplier() { return damageLevelMultiplier; }

    public int cooldownSnap() { return cooldownSnap; }
    public int cooldownChainStorm() { return cooldownChainStorm; }
    public int cooldownTeslaNova() { return cooldownTeslaNova; }
    public int cooldownOverchargeBeam() { return cooldownOverchargeBeam; }

    public boolean pylonEnabled() { return pylonEnabled; }
    public int pylonAmbientArcIntervalTicks() { return pylonAmbientArcIntervalTicks; }
    public int pylonBridgeIntervalTicks() { return pylonBridgeIntervalTicks; }
    public double pylonBridgeRange() { return pylonBridgeRange; }
    public double pylonAttackRange() { return pylonAttackRange; }
    public double pylonRangePerLevel() { return pylonRangePerLevel; }
    public boolean pylonAttackHostiles() { return pylonAttackHostiles; }
    public double pylonAttackDamage() { return pylonAttackDamage; }
    public int pylonAttackIntervalTicks() { return pylonAttackIntervalTicks; }
    public int pylonMaxTargetsPerPulse() { return pylonMaxTargetsPerPulse; }
    public boolean pylonRequireLineOfSight() { return pylonRequireLineOfSight; }
    public boolean pylonRedstonePulse() { return pylonRedstonePulse; }

    public boolean soundEnabled() { return soundEnabled; }
    public double soundVolumeMultiplier() { return soundVolumeMultiplier; }
}
