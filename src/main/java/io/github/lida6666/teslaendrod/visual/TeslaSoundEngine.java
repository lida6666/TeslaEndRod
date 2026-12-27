package io.github.lida6666.teslaendrod.visual;

import io.github.lida6666.teslaendrod.config.PluginConfig;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * 分层特斯拉电弧音效合成器：组合雷电、守卫者激光、信标低鸣、紫水晶与三叉戟音色。
 */
public final class TeslaSoundEngine {

    private final PluginConfig config;

    public TeslaSoundEngine(PluginConfig config) {
        this.config = config;
    }

    public void playSnapCrack(Location loc) {
        play(loc, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.45f, 1.88f);
        play(loc, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.55f, 1.95f);
    }

    public void playContinuousHum(Location origin, Location target, long tick) {
        if (tick % 4 == 0) {
            play(origin, Sound.BLOCK_BEACON_AMBIENT, 0.40f, 1.95f);
            play(origin, Sound.ENTITY_GUARDIAN_ATTACK, 0.30f, 1.80f + (tick % 3) * 0.08f);
        }
        if (tick % 3 == 0) {
            play(target, Sound.ENTITY_BREEZE_SHOOT, 0.22f, 2.0f);
        }
        if (tick % 6 == 0) {
            play(origin, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.25f, 1.95f);
        }
    }

    public void playChainZap(Location loc, int hopIndex) {
        float pitch = Math.min(2.0f, 1.55f + hopIndex * 0.08f);
        play(loc, Sound.ITEM_TRIDENT_THUNDER, 0.35f, pitch);
        play(loc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.22f, 2.0f);
    }

    public void playNovaCharge(Location loc) {
        play(loc, Sound.ENTITY_WARDEN_SONIC_CHARGE, 0.85f, 1.70f);
        play(loc, Sound.BLOCK_BEACON_ACTIVATE, 0.60f, 1.85f);
    }

    public void playNovaDetonate(Location loc) {
        play(loc, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.75f, 1.55f);
        play(loc, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.65f, 1.45f);
        play(loc, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.65f, 1.75f);
    }

    public void playOverchargeBeam(Location origin, Location target) {
        play(origin, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.85f, 1.30f);
        play(origin, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.75f, 1.60f);
        play(target, Sound.ITEM_TRIDENT_THUNDER, 0.60f, 1.35f);
        play(target, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.55f, 1.70f);
    }

    public void playPylonActivate(Location loc) {
        play(loc, Sound.BLOCK_BEACON_ACTIVATE, 0.55f, 1.8f);
        play(loc, Sound.BLOCK_COPPER_BULB_TURN_ON, 0.70f, 1.4f);
    }

    public void playPylonStrike(Location loc) {
        play(loc, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.35f, 1.92f);
        play(loc, Sound.BLOCK_COPPER_BULB_TURN_ON, 0.45f, 1.80f);
    }

    public void playPylonHum(Location loc) {
        play(loc, Sound.ENTITY_BREEZE_SHOOT, 0.12f, 2.0f);
        play(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.14f, 1.9f);
    }

    public void playShockTick(Location loc) {
        play(loc, Sound.ENTITY_BREEZE_SHOOT, 0.10f, 1.95f);
    }

    public void playSwitchChime(Player player, float pitch) {
        if (!config.soundEnabled()) {
            return;
        }
        float mul = (float) config.soundVolumeMultiplier();
        if (mul <= 0f) {
            return;
        }
        Location loc = player.getLocation();
        player.playSound(loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.65f * mul, pitch);
        player.playSound(loc, Sound.BLOCK_COPPER_BULB_TURN_ON, 0.55f * mul, Math.min(2.0f, pitch + 0.15f));
    }

    private void play(Location loc, Sound sound, float volume, float pitch) {
        if (!config.soundEnabled()) {
            return;
        }
        World world = loc.getWorld();
        if (world == null) {
            return;
        }
        float v = volume * (float) config.soundVolumeMultiplier();
        if (v <= 0f) {
            return;
        }
        world.playSound(loc, sound, v, Math.clamp(pitch, 0.5f, 2.0f));
    }
}
