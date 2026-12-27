package io.github.lida6666.teslaendrod.pylon;

import io.github.lida6666.teslaendrod.combat.ConductiveBlockFinder;
import io.github.lida6666.teslaendrod.combat.ShockStatusManager;
import io.github.lida6666.teslaendrod.combat.TeslaDischargeEngine;
import io.github.lida6666.teslaendrod.config.PerformanceGuard;
import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.item.TeslaRodFactory;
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
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.LightningRod;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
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
 * 管理已放置的特斯拉避雷针 / 末地烛电塔（2h2g / 1G 性能优化版）：
 * <ul>
 *     <li>使用 {@link World#getType(int, int, int)} 校验方块有效性，避免高频 CraftBlock 分配</li>
 *     <li>玩家距离剔除：无人观看时完全跳过环境电弧、电晕与双塔桥渲染</li>
 *     <li>错峰分批执行 + 每 tick 最大轮询电塔上限，消除多塔同帧尖峰</li>
 *     <li>导电方块吸附目标缓存 100 tick（5 秒）</li>
 * </ul>
 */
public final class TeslaPylonManager {

    private static final class PylonRuntime {
        final int staggerOffset;
        @Nullable Vector3f cachedMetalTarget;
        long nextMetalScanTick;

        PylonRuntime(int staggerOffset) {
            this.staggerOffset = staggerOffset;
        }
    }

    private final JavaPlugin plugin;
    private final PluginConfig config;
    private final PerformanceGuard guard;
    private final TeslaArcRenderer renderer;
    private final TeslaSoundEngine soundEngine;
    private final TeslaDischargeEngine dischargeEngine;
    private final ShockStatusManager shockManager;
    private final Map<BlockKey, TeslaPylon> pylons = new HashMap<>();
    private final Map<BlockKey, PylonRuntime> runtimes = new HashMap<>();
    private final Map<ChunkKey, Set<BlockKey>> byChunk = new HashMap<>();
    private final Random random = new Random();
    private int roundRobinCursor;

    public TeslaPylonManager(
            JavaPlugin plugin,
            PluginConfig config,
            PerformanceGuard guard,
            TeslaArcRenderer renderer,
            TeslaSoundEngine soundEngine,
            TeslaDischargeEngine dischargeEngine,
            ShockStatusManager shockManager
    ) {
        this.plugin = plugin;
        this.config = config;
        this.guard = guard;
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
        World world = chunk.getWorld();
        UUID worldId = world.getUID();
        boolean dirty = false;
        for (String line : raw.split("\n")) {
            TeslaPylon pylon = TeslaPylon.deserializeLine(worldId, line);
            if (pylon == null) {
                dirty = true;
                continue;
            }
            if (!TeslaRodFactory.isSupportedCarrier(world.getType(pylon.x(), pylon.y(), pylon.z()))) {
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
                runtimes.remove(k);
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
                ownerId,
                block.getType()
        );
        addInMemory(pylon);
        saveChunk(block.getChunk());

        Location tip = pylon.tipLocation(block.getWorld());
        soundEngine.playPylonActivate(tip);
        renderer.renderImpactBurst(block.getWorld(), TeslaDischargeEngine.toVec3f(tip), theme, 1.5f, 18, random.nextDouble());
        pulseLightningRod(block);
    }

    public @Nullable TeslaPylon getPylon(Block block) {
        return pylons.get(BlockKey.of(block));
    }

    public @Nullable TeslaPylon removePylon(Block block) {
        BlockKey bk = BlockKey.of(block);
        TeslaPylon removed = pylons.remove(bk);
        runtimes.remove(bk);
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
        double viewDist = config.viewDistance();
        double defensePlayerRange = Math.max(viewDist, 64.0);
        boolean decorative = guard.allowDecorativeEffects();

        List<TeslaPylon> validPylons = new ArrayList<>(pylons.size());
        List<TeslaPylon> stalePylons = null;

        for (TeslaPylon pylon : pylons.values()) {
            World world = Bukkit.getWorld(pylon.worldId());
            if (world == null || !world.isChunkLoaded(pylon.x() >> 4, pylon.z() >> 4)) {
                continue;
            }
            if (!TeslaRodFactory.isSupportedCarrier(world.getType(pylon.x(), pylon.y(), pylon.z()))) {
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

        int totalValid = validPylons.size();
        if (totalValid == 0) {
            return;
        }

        // 1. 双电塔共振“雅各布天梯”等离子电弧桥（仅当至少一端有玩家可见时渲染）
        if (decorative && config.pylonBridgeRange() > 0.0
                && currentTick % config.pylonBridgeIntervalTicks() == 0) {
            double bridgeSq = config.pylonBridgeRange() * config.pylonBridgeRange();
            ArcParams bridgeParams = ArcParams.bridge()
                    .withBranchDensity(config.branchDensity())
                    .withSubdivisionCap(config.subdivisionCap());
            for (int i = 0; i < totalValid; i++) {
                TeslaPylon a = validPylons.get(i);
                World world = Bukkit.getWorld(a.worldId());
                if (world == null) {
                    continue;
                }
                boolean aViewed = renderer.hasNearbyPlayer(world, a.x() + 0.5, a.y() + 0.5, a.z() + 0.5, viewDist);
                Location tipA = null;
                for (int j = i + 1; j < totalValid; j++) {
                    TeslaPylon b = validPylons.get(j);
                    if (!a.worldId().equals(b.worldId())) {
                        continue;
                    }
                    double ddx = a.x() - b.x();
                    double ddy = a.y() - b.y();
                    double ddz = a.z() - b.z();
                    if (ddx * ddx + ddy * ddy + ddz * ddz > bridgeSq) {
                        continue;
                    }
                    if (!aViewed && !renderer.hasNearbyPlayer(world, b.x() + 0.5, b.y() + 0.5, b.z() + 0.5, viewDist)) {
                        continue;
                    }
                    if (tipA == null) {
                        tipA = a.tipLocation(world);
                    }
                    Location tipB = b.tipLocation(world);
                    ArcTree bridge = ArcGeometry.generateFractalArc(
                            TeslaDischargeEngine.toVec3f(tipA),
                            TeslaDischargeEngine.toVec3f(tipB),
                            bridgeParams,
                            random
                    );
                    renderer.spawnVolumetricArc(world, bridge, a.theme(), bridgeParams.baseThickness(), 4, true, false, phase + i * 0.17, 0.18f, 0.12f);
                    if (currentTick % 12 == 0) {
                        soundEngine.playPylonHum(tipA);
                    }
                }
            }
        }

        // 2. 单塔错峰轮询处理（受 maxPylonsTickedPerTick 硬上限约束）
        int budget = Math.min(totalValid, config.maxPylonsTickedPerTick());
        int startIdx = roundRobinCursor % totalValid;
        roundRobinCursor = (startIdx + budget) % totalValid;

        ArcParams ambientParams = ArcParams.snap()
                .withBranchDensity(config.branchDensity() * 0.70)
                .withSubdivisionCap(Math.min(config.subdivisionCap(), 3));
        ArcParams attackParams = ArcParams.snap()
                .withBranchDensity(config.branchDensity())
                .withSubdivisionCap(config.subdivisionCap());

        for (int n = 0; n < budget; n++) {
            TeslaPylon pylon = validPylons.get((startIdx + n) % totalValid);
            World world = Bukkit.getWorld(pylon.worldId());
            if (world == null) {
                continue;
            }
            double px = pylon.x() + 0.5;
            double py = pylon.y() + 0.5;
            double pz = pylon.z() + 0.5;
            boolean hasViewer = renderer.hasNearbyPlayer(world, px, py, pz, viewDist);
            boolean hasDefenseRangePlayer = hasViewer || renderer.hasNearbyPlayer(world, px, py, pz, defensePlayerRange);
            if (!hasDefenseRangePlayer) {
                continue;
            }

            PylonRuntime runtime = runtimes.computeIfAbsent(pylon.blockKey(), k -> new PylonRuntime(random.nextInt(16)));
            long staggered = currentTick + runtime.staggerOffset;
            Location tip = pylon.tipLocation(world);
            Vector3f tipVec = TeslaDischargeEngine.toVec3f(tip);
            ArcTheme theme = pylon.theme();

            // 尖端常驻电晕微光（每 4 tick）
            if (hasViewer && decorative && staggered % 4 == 0) {
                List<Player> receivers = renderer.collectReceivers(world, tip.getX(), tip.getY(), tip.getZ());
                renderer.spawnParticle(world, receivers, Particle.ELECTRIC_SPARK, tip.getX(), tip.getY(), tip.getZ(), 1, 0.12, 0.12, 0.12, 0.05, null, false);
            }

            // 环境放电（吸附目标缓存 100 tick = 5 秒）
            if (hasViewer && decorative && staggered % config.pylonAmbientArcIntervalTicks() == 0) {
                if (currentTick >= runtime.nextMetalScanTick) {
                    runtime.nextMetalScanTick = currentTick + 100L;
                    double scanRadius = Math.min(5.0, config.conductiveBlockSnapRadius() + 1.0);
                    Location blockLoc = new Location(world, pylon.x(), pylon.y(), pylon.z());
                    Location metal = ConductiveBlockFinder.findNearestConductiveBlock(tip, scanRadius, blockLoc);
                    runtime.cachedMetalTarget = metal != null ? TeslaDischargeEngine.toVec3f(metal) : null;
                }
                Vector3f end;
                boolean hitMetal = false;
                if (runtime.cachedMetalTarget != null && random.nextFloat() < 0.72f) {
                    end = runtime.cachedMetalTarget;
                    hitMetal = true;
                } else {
                    float len = 2.6f + random.nextFloat() * 3.4f;
                    end = new Vector3f(tipVec).fma(len, renderer.randomUnitVector());
                }
                ArcTree arc = ArcGeometry.generateFractalArc(tipVec, end, ambientParams, random);
                renderer.spawnVolumetricArc(world, arc, theme, 0.055f, 3, config.displaySheathEnabled(), hitMetal, phase + random.nextDouble() * 0.2);
            }

            // 自动攻击敌对生物
            if (config.pylonAttackHostiles() && staggered % config.pylonAttackIntervalTicks() == 0) {
                double range = config.pylonAttackRange();
                int maxTargets = 1 + pylon.level() / 2;
                Player owner = pylon.ownerId() != null ? Bukkit.getPlayer(pylon.ownerId()) : null;
                double dmg = config.pylonAttackDamage() * (1.0 + (pylon.level() - 1) * config.damageLevelMultiplier());

                List<LivingEntity> hostiles = world.getNearbyEntities(tip, range, range * 0.75, range, Monster.class::isInstance).stream()
                        .map(LivingEntity.class::cast)
                        .filter(e -> e.isValid() && !e.isDead())
                        .sorted(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(tip)))
                        .limit(maxTargets)
                        .toList();

                if (!hostiles.isEmpty()) {
                    pulseLightningRod(world.getBlockAt(pylon.x(), pylon.y(), pylon.z()));
                }

                for (int idx = 0; idx < hostiles.size(); idx++) {
                    LivingEntity target = hostiles.get(idx);
                    Vector3f targetPos = TeslaDischargeEngine.centerOf(target);
                    ArcTree bolt = ArcGeometry.generateFractalArc(tipVec, targetPos, attackParams, random);
                    renderer.spawnVolumetricArc(world, bolt, theme, 0.075f, 4, true, true, phase + idx * 0.15);
                    dischargeEngine.applyArcDamage(target, owner, tip, dmg, -1);
                    shockManager.applyShock(target, 24, theme);
                    soundEngine.playChainZap(target.getLocation(), idx);
                }
            }
        }
    }

    private void pulseLightningRod(Block block) {
        if (!config.pylonRedstonePulse()) {
            return;
        }
        if (!(block.getBlockData() instanceof LightningRod rod)) {
            return;
        }
        rod.setPowered(true);
        block.setBlockData(rod, true);

        final UUID worldId = block.getWorld().getUID();
        final int bx = block.getX();
        final int by = block.getY();
        final int bz = block.getZ();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            World w = Bukkit.getWorld(worldId);
            if (w == null || !w.isChunkLoaded(bx >> 4, bz >> 4)) {
                return;
            }
            Block current = w.getBlockAt(bx, by, bz);
            if (current.getBlockData() instanceof LightningRod currentRod && currentRod.isPowered()) {
                currentRod.setPowered(false);
                current.setBlockData(currentRod, true);
            }
        }, 4L);
    }

    private void addInMemory(TeslaPylon pylon) {
        BlockKey bk = pylon.blockKey();
        pylons.put(bk, pylon);
        runtimes.computeIfAbsent(bk, k -> new PylonRuntime(Math.abs(bk.hashCode()) & 15));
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
