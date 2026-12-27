package io.github.lida6666.teslaendrod.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * 强类型配置封装，支持热重载。
 */
public final class PluginConfig {

    private final JavaPlugin plugin;

    private double baseRange;
    private double rangePerLevel;
    private int baseChainTargets;
    private int chainTargetsPerLevel;
    private double chainJumpRange;
    private double particleStep;
    private double branchDensity;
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
    private double pylonBridgeRange;
    private double pylonAttackRange;
    private boolean pylonAttackHostiles;
    private double pylonAttackDamage;
    private int pylonAttackIntervalTicks;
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

        baseRange = Math.max(4.0, c.getDouble("arc.base-range", 26.0));
        rangePerLevel = Math.max(0.0, c.getDouble("arc.range-per-level", 6.0));
        baseChainTargets = Math.max(1, c.getInt("arc.base-chain-targets", 3));
        chainTargetsPerLevel = Math.max(0, c.getInt("arc.chain-targets-per-level", 2));
        chainJumpRange = Math.max(2.0, c.getDouble("arc.chain-jump-range", 11.0));
        particleStep = Math.clamp(c.getDouble("arc.particle-step", 0.09), 0.04, 0.75);
        branchDensity = Math.clamp(c.getDouble("arc.branch-density", 1.0), 0.2, 3.0);
        enableBlockDisplayBeams = c.getBoolean("arc.enable-block-display-beams", true);
        enableTrailStreamers = c.getBoolean("arc.enable-trail-streamers", true);
        enableColoredFlashes = c.getBoolean("arc.enable-colored-flashes", true);
        enableSonicBoomOnOvercharge = c.getBoolean("arc.enable-sonic-boom-on-overcharge", true);
        enableHandCorona = c.getBoolean("arc.enable-hand-corona", true);
        conductiveBlockSnapRadius = Math.max(0.0, c.getDouble("arc.conductive-block-snap-radius", 7.0));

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
        pylonAmbientArcIntervalTicks = Math.max(1, c.getInt("pylon.ambient-arc-interval-ticks", 3));
        pylonBridgeRange = Math.max(0.0, c.getDouble("pylon.bridge-range", 18.0));
        pylonAttackRange = Math.max(2.0, c.getDouble("pylon.attack-range", 14.0));
        pylonAttackHostiles = c.getBoolean("pylon.attack-hostiles", true);
        pylonAttackDamage = Math.max(0.0, c.getDouble("pylon.attack-damage", 4.5));
        pylonAttackIntervalTicks = Math.max(2, c.getInt("pylon.attack-interval-ticks", 10));
        pylonRedstonePulse = c.getBoolean("pylon.redstone-pulse-on-zap", true);

        soundEnabled = c.getBoolean("sound.enabled", true);
        soundVolumeMultiplier = Math.clamp(c.getDouble("sound.volume-multiplier", 1.0), 0.0, 2.5);
    }

    public double baseRange() { return baseRange; }
    public double rangePerLevel() { return rangePerLevel; }
    public int baseChainTargets() { return baseChainTargets; }
    public int chainTargetsPerLevel() { return chainTargetsPerLevel; }
    public double chainJumpRange() { return chainJumpRange; }
    public double particleStep() { return particleStep; }
    public double branchDensity() { return branchDensity; }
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
    public double pylonBridgeRange() { return pylonBridgeRange; }
    public double pylonAttackRange() { return pylonAttackRange; }
    public boolean pylonAttackHostiles() { return pylonAttackHostiles; }
    public double pylonAttackDamage() { return pylonAttackDamage; }
    public int pylonAttackIntervalTicks() { return pylonAttackIntervalTicks; }
    public boolean pylonRedstonePulse() { return pylonRedstonePulse; }

    public boolean soundEnabled() { return soundEnabled; }
    public double soundVolumeMultiplier() { return soundVolumeMultiplier; }
}
