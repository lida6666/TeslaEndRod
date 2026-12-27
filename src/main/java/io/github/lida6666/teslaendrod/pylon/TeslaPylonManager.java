package io.github.lida6666.teslaendrod.pylon;

import io.github.lida6666.teslaendrod.combat.ConductiveBlockFinder;
import io.github.lida6666.teslaendrod.combat.ShockStatusManager;
import io.github.lida6666.teslaendrod.combat.TeslaDischargeEngine;
import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.keys.TeslaKeys;
import io.github.lida6666.teslaendrod.math.ArcGeometry;
import io.github.lida6666.teslaendrod.math.ArcGeometry.ArcParams;
import io.github.lida6666.teslaendrod.math.ArcGeometry.ArcTree;
import io.github.lida6666.teslaendrod.model.ArcTheme;
import io.github.lida6666.teslaendrod.pylon.TeslaPylon.BlockKey;
import io.github.lida6666.teslaendrod.pylon.TeslaPylon.ChunkKey;
import io.github.lida6666.teslaendrod.visual.TeslaArcRenderer;
import io.github.lida6666.teslaendrod.visual.TeslaSoundEngine;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 管理已放置的特斯拉线圈末地烛电塔：
 * <ul>
 *     <li>基于区块 PDC 持久化，支持重启与区块重载自动恢复</li>
 *     <li>双电塔间自动拉起“雅各布天梯”共振等离子电弧桥</li>
 *     <li>周期性向附近避雷针 / 金属块 / 空气释放狂暴电晕电弧</li>
 *     <li>自动索敌并发射高压雷击保护周边区域</li>
 * </ul>
 */
public final class TeslaPylonManager {

    private final PluginConfig config;
    private final TeslaArcRenderer renderer;
    private final TeslaSoundEngine soundEngine;
    private final TeslaDischargeEngine dischargeEngine;
    private final ShockStatusManager shockManager;
    private final Map<BlockKey, TeslaPylon> pylons = new HashMap<>();
    private final Map<ChunkKey, Set<BlockKey>> byChunk = new HashMap<>();
    private final Random random = new Random();

    public TeslaPylonManager(
            PluginConfig config,
            TeslaArcRenderer renderer,
            TeslaSoundEngine soundEngine,
            TeslaDischargeEngine dischargeEngine,
            ShockStatusManager shockManager
    ) {
        this.config = config;
        this.renderer = renderer;
        this.soundEngine = soundEngine;
        this.dischargeEngine = dischargeEngine;
        this.shockManager = shockManager;
    }

    public int pylonCount() {
        return pylons.size();
    }

    public void loadAllCurrentlyLoadedChunks() {
        for (World world : Bukkit.getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                loadChunk(chunk);
            }
        }
    }

    public void loadChunk(Chunk chunk) {
        PersistentDataContainer pdc = chunk.getPersistentDataContainer();
        String raw = pdc.get(TeslaKeys.CHUNK_PYLONS, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return;
        }
        UUID worldId = chunk.getWorld().getUID();
        boolean dirty = false;
        for (String line : raw.split("\n")) {
            TeslaPylon pylon = TeslaPylon.deserializeLine(worldId, line);
            if (pylon == null) {
                dirty = true;
                continue;
            }
            if (chunk.getWorld().getBlockAt(pylon.x(), pylon.y(), pylon.z()).getType() != Material.END_ROD) {
                dirty = true;
                continue;
            }
            addInMemory(pylon);
        }
        if (dirty) {
            saveChunk(chunk);
        }
    }

    public void unloadChunk(Chunk chunk) {
        ChunkKey ck = new ChunkKey(chunk.getWorld().getUID(), chunk.getX(), chunk.getZ());
        Set<BlockKey> keys = byChunk.remove(ck);
        if (keys != null) {
            for (BlockKey k : keys) {
                pylons.remove(k);
            }
        }
    }

    public void registerPylon(Block block, int level, ArcTheme theme, @Nullable UUID ownerId) {
        TeslaPylon pylon = new TeslaPylon(
                block.getWorld().getUID(),
                block.getX(),
                block.getY(),
                block.getZ(),
                level,
                theme,
                ownerId
        );
        addInMemory(pylon);
        saveChunk(block.getChunk());

        Location tip = pylon.tipLocation(block.getWorld());
        soundEngine.playPylonActivate(tip);
        renderer.renderImpactBurst(block.getWorld(), TeslaDischargeEngine.toVec3f(tip), theme, 1.5f, 22, random.nextDouble());
    }

    public @Nullable TeslaPylon getPylon(Block block) {
        return pylons.get(BlockKey.of(block));
    }

    public @Nullable TeslaPylon removePylon(Block block) {
        BlockKey bk = BlockKey.of(block);
        TeslaPylon removed = pylons.remove(bk);
        if (removed != null) {
            Set<BlockKey> set = byChunk.get(removed.chunkKey());
            if (set != null) {
                set.remove(bk);
                if (set.isEmpty()) {
                    byChunk.remove(removed.chunkKey());
                }
            }
            saveChunk(block.getChunk());
        }
        return removed;
    }

    public void tick(long currentTick) {
        if (!config.pylonEnabled() || pylons.isEmpty()) {
            return;
        }

        double phase = (currentTick % 45) / 45.0;
        List<TeslaPylon> validPylons = new ArrayList<>(pylons.size());
        List<TeslaPylon> stalePylons = null;

        for (TeslaPylon pylon : pylons.values()) {
            World world = Bukkit.getWorld(pylon.worldId());
            if (world == null || !world.isChunkLoaded(pylon.x() >> 4, pylon.z() >> 4)) {
                continue;
            }
            Block block = world.getBlockAt(pylon.x(), pylon.y(), pylon.z());
            if (block.getType() != Material.END_ROD) {
                if (stalePylons == null) {
                    stalePylons = new ArrayList<>();
                }
                stalePylons.add(pylon);
                continue;
            }
            validPylons.add(pylon);
        }

        if (stalePylons != null) {
            for (TeslaPylon stale : stalePylons) {
                World world = Bukkit.getWorld(stale.worldId());
                if (world != null) {
                    removePylon(world.getBlockAt(stale.x(), stale.y(), stale.z()));
                }
            }
        }

        if (validPylons.isEmpty()) {
            return;
        }

        // 1. 双电塔共振“雅各布天梯”等离子电弧桥
        if (config.pylonBridgeRange() > 0.0 && currentTick % config.pylonAmbientArcIntervalTicks() == 0) {
            double bridgeSq = config.pylonBridgeRange() * config.pylonBridgeRange();
            for (int i = 0; i < validPylons.size(); i++) {
                TeslaPylon a = validPylons.get(i);
                World world = Bukkit.getWorld(a.worldId());
                if (world == null) {
                    continue;
                }
                Location tipA = a.tipLocation(world);
                for (int j = i + 1; j < validPylons.size(); j++) {
                    TeslaPylon b = validPylons.get(j);
                    if (!a.worldId().equals(b.worldId())) {
                        continue;
                    }
                    Location tipB = b.tipLocation(world);
                    if (tipA.distanceSquared(tipB) > bridgeSq) {
                        continue;
                    }
                    ArcParams bridgeParams = ArcParams.bridge().withBranchDensity(config.branchDensity());
                    ArcTree bridge = ArcGeometry.generateFractalArc(
                            TeslaDischargeEngine.toVec3f(tipA),
                            TeslaDischargeEngine.toVec3f(tipB),
                            bridgeParams,
                            random
                    );
                    renderer.spawnVolumetricArc(world, bridge, a.theme(), bridgeParams.baseThickness(), 4, true, false, phase + i * 0.17, 0.18f, 0.12f);
                    if (currentTick % 9 == 0) {
                        soundEngine.playPylonHum(tipA);
                    }
                }
            }
        }

        // 2. 单塔电晕冠辉、金属吸附放电与自动索敌
        for (TeslaPylon pylon : validPylons) {
            World world = Bukkit.getWorld(pylon.worldId());
            if (world == null) {
                continue;
            }
            Location tip = pylon.tipLocation(world);
            Vector3f tipVec = TeslaDischargeEngine.toVec3f(tip);
            ArcTheme theme = pylon.theme();

            // 尖端常驻电晕微光
            if (currentTick % 2 == 0) {
                TeslaArcRenderer.spawnParticle(world, Particle.ELECTRIC_SPARK, tip.getX(), tip.getY(), tip.getZ(), 2, 0.12, 0.12, 0.12, 0.05, null);
                Particle.DustOptions crown = new Particle.DustOptions(theme.sampleMidColor(phase), 0.9f);
                TeslaArcRenderer.spawnParticle(world, Particle.DUST, tip.getX(), tip.getY(), tip.getZ(), 2, 0.14, 0.14, 0.14, 0, crown);
            }

            // 环境放电
            if (currentTick % config.pylonAmbientArcIntervalTicks() == 0) {
                Location blockLoc = new Location(world, pylon.x(), pylon.y(), pylon.z());
                Location metal = ConductiveBlockFinder.findNearestConductiveBlock(tip, Math.min(9.0, config.conductiveBlockSnapRadius() + 2.0), blockLoc);
                Vector3f end;
                if (metal != null && random.nextFloat() < 0.72f) {
                    end = TeslaDischargeEngine.toVec3f(metal);
                } else {
                    float len = 2.6f + random.nextFloat() * 3.8f;
                    end = new Vector3f(tipVec).fma(len, renderer.randomUnitVector());
                }
                ArcTree arc = ArcGeometry.generateFractalArc(tipVec, end, ArcParams.snap().withBranchDensity(config.branchDensity() * 0.75), random);
                renderer.spawnVolumetricArc(world, arc, theme, 0.055f, 3, true, metal != null, phase + random.nextDouble() * 0.2);
            }

            // 自动攻击敌对生物
            if (config.pylonAttackHostiles() && currentTick % config.pylonAttackIntervalTicks() == 0) {
                double range = config.pylonAttackRange();
                int maxTargets = 1 + pylon.level() / 2;
                Player owner = pylon.ownerId() != null ? Bukkit.getPlayer(pylon.ownerId()) : null;
                double dmg = config.pylonAttackDamage() * (1.0 + (pylon.level() - 1) * config.damageLevelMultiplier());

                List<LivingEntity> hostiles = world.getNearbyEntities(tip, range, range * 0.75, range).stream()
                        .filter(Monster.class::isInstance)
                        .map(LivingEntity.class::cast)
                        .filter(e -> e.isValid() && !e.isDead())
                        .sorted(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(tip)))
                        .limit(maxTargets)
                        .toList();

                for (int idx = 0; idx < hostiles.size(); idx++) {
                    LivingEntity target = hostiles.get(idx);
                    Vector3f targetPos = TeslaDischargeEngine.centerOf(target);
                    ArcTree bolt = ArcGeometry.generateFractalArc(tipVec, targetPos, ArcParams.snap().withBranchDensity(config.branchDensity()), random);
                    renderer.spawnVolumetricArc(world, bolt, theme, 0.075f, 5, true, true, phase + idx * 0.15);
                    dischargeEngine.applyArcDamage(target, owner, tip, dmg, -1);
                    shockManager.applyShock(target, 30, theme);
                    soundEngine.playChainZap(target.getLocation(), idx);
                }
            }
        }
    }

    private void addInMemory(TeslaPylon pylon) {
        BlockKey bk = pylon.blockKey();
        pylons.put(bk, pylon);
        byChunk.computeIfAbsent(pylon.chunkKey(), k -> new HashSet<>()).add(bk);
    }

    private void saveChunk(Chunk chunk) {
        ChunkKey ck = new ChunkKey(chunk.getWorld().getUID(), chunk.getX(), chunk.getZ());
        Set<BlockKey> keys = byChunk.get(ck);
        PersistentDataContainer pdc = chunk.getPersistentDataContainer();
        if (keys == null || keys.isEmpty()) {
            pdc.remove(TeslaKeys.CHUNK_PYLONS);
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (BlockKey bk : keys) {
            TeslaPylon pylon = pylons.get(bk);
            if (pylon != null) {
                if (!sb.isEmpty()) {
                    sb.append('\n');
                }
                sb.append(pylon.serializeLine());
            }
        }
        if (sb.isEmpty()) {
            pdc.remove(TeslaKeys.CHUNK_PYLONS);
        } else {
            pdc.set(TeslaKeys.CHUNK_PYLONS, PersistentDataType.STRING, sb.toString());
        }
    }
}
