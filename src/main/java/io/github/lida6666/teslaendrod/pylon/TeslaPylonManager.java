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
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.LightningRod;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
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
 * 管理已放置的特斯拉防御避雷针 / 末地烛电塔（v1.3.0 每秒自动攻击范围内敌人版）：
 * <ul>
 *     <li>通过 {@code nextAttackTick} 时间戳精确调度（默认 20 tick = 每 1.0 秒），不因轮询限流漏攻</li>
 *     <li>识别完整敌人集合：{@link Enemy}、正在追击玩家的 {@link Mob}、以及 PvP 开启时的其他非拥有者玩家</li>
 *     <li>球形攻击半径 + 可选反向射线视线校验（避免隔着实心方块误劈地下洞穴生物或撞到避雷针自身）</li>
 *     <li>默认关闭闲置乱射与双塔电弧桥；单次脉冲前 6 条启用 3D {@code BlockDisplay}，且全程禁用 {@code Particle.FLASH}</li>
 * </ul>
 */
public final class TeslaPylonManager {

    private static final int MAX_DISPLAY_BOLTS_PER_PULSE = 6;
    private static final int MAX_TARGET_SOUNDS_PER_PULSE = 3;
    private static final int CORONA_INTERVAL_TICKS = 10;

    private static final class PylonRuntime {
        final int staggerOffset;
        long nextAttackTick;
        long nextCoronaTick;
        @Nullable Vector3f cachedMetalTarget;
        long nextMetalScanTick;

        PylonRuntime(int staggerOffset, long nextAttackTick) {
            this.staggerOffset = staggerOffset;
            this.nextAttackTick = nextAttackTick;
        }
    }

    private record StrikeCandidate(LivingEntity entity, Vector3f center, float distSq) {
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
        // 新放置的电塔 nextAttackTick = 0L，下一 tick 若范围内有敌人立刻触发首次电击
        BlockKey bk = pylon.blockKey();
        runtimes.put(bk, new PylonRuntime(Math.abs(bk.hashCode()) % 20, 0L));
        saveChunk(block.getChunk());

        World world = block.getWorld();
        Location tip = pylon.tipLocation(world);
        Vector3f tipVec = TeslaDischargeEngine.toVec3f(tip);
        soundEngine.playPylonActivate(tip);
        renderer.renderImpactBurst(world, renderer.collectReceivers(world, tip.getX(), tip.getY(), tip.getZ()), tipVec, theme, 1.15f, 14, random.nextDouble(), true);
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
        double defensePlayerRange = Math.max(viewDist, 72.0);
        boolean allowAmbient = guard.state() != PerformanceGuard.ThrottleState.EMERGENCY;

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

        // 1. 双电塔共振电弧桥（默认 bridge-range = 0.0 关闭，可在 config.yml 手动开启）
        if (allowAmbient && config.pylonBridgeRange() > 0.0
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
                    renderer.spawnPylonArc(world, bridge, a.theme(), bridgeParams.baseThickness(), 5, false, false, phase + i * 0.17);
                    if (currentTick % 12 == 0) {
                        soundEngine.playPylonHum(tipA);
                    }
                }
            }
        }

        // 2. 单塔错峰轮询处理
        int budget = Math.min(totalValid, config.maxPylonsTickedPerTick());
        int startIdx = roundRobinCursor % totalValid;
        roundRobinCursor = (startIdx + budget) % totalValid;

        ArcParams ambientParams = ArcParams.snap()
                .withBranchDensity(Math.max(0.75, config.branchDensity()))
                .withSubdivisionCap(Math.min(config.subdivisionCap(), 4));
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

            PylonRuntime runtime = runtimes.computeIfAbsent(
                    pylon.blockKey(),
                    k -> new PylonRuntime(Math.abs(k.hashCode()) % 20, -1L)
            );
            long staggered = currentTick + runtime.staggerOffset;
            Block pylonBlock = world.getBlockAt(pylon.x(), pylon.y(), pylon.z());
            BlockFace facing = readFacing(pylonBlock);
            Location tip = pylon.tipLocation(world);
            Vector3f tipVec = TeslaDischargeEngine.toVec3f(tip);
            ArcTheme theme = pylon.theme();

            // 尖端轻微通电待机微光（每 10 tick 一次，清爽不遮挡）
            if (hasViewer && allowAmbient && currentTick >= runtime.nextCoronaTick) {
                runtime.nextCoronaTick = currentTick + CORONA_INTERVAL_TICKS;
                List<Player> receivers = renderer.collectReceivers(world, tip.getX(), tip.getY(), tip.getZ());
                renderer.spawnParticle(world, receivers, Particle.ELECTRIC_SPARK, tip.getX(), tip.getY(), tip.getZ(), 1, 0.08, 0.08, 0.08, 0.03, null, false, true);
                renderer.spawnParticle(world, receivers, Particle.DUST, tip.getX(), tip.getY(), tip.getZ(), 1, 0.06, 0.06, 0.06, 0, new Particle.DustOptions(theme.sampleMidColor(phase), 0.65f), false, true);
            }

            // 可选：闲置时随机朝开放半球放电（默认 ambient-arc-interval-ticks = 0 关闭）
            int ambientInterval = config.pylonAmbientArcIntervalTicks();
            if (hasViewer && allowAmbient && ambientInterval > 0 && staggered % ambientInterval == 0) {
                if (currentTick >= runtime.nextMetalScanTick) {
                    runtime.nextMetalScanTick = currentTick + 100L;
                    double scanRadius = Math.min(5.0, config.conductiveBlockSnapRadius() + 1.0);
                    Location blockLoc = new Location(world, pylon.x(), pylon.y(), pylon.z());
                    Location metal = ConductiveBlockFinder.findNearestConductiveBlock(tip, scanRadius, blockLoc);
                    runtime.cachedMetalTarget = metal != null ? TeslaDischargeEngine.toVec3f(metal) : null;
                }
                Vector3f end;
                boolean hitMetal = false;
                if (runtime.cachedMetalTarget != null && random.nextFloat() < 0.65f) {
                    end = runtime.cachedMetalTarget;
                    hitMetal = true;
                } else {
                    float len = 2.8f + random.nextFloat() * 3.4f;
                    end = new Vector3f(tipVec).fma(len, randomHemisphereDirection(facing));
                }
                ArcTree arc = ArcGeometry.generateFractalArc(tipVec, end, ambientParams, random);
                renderer.spawnPylonArc(world, arc, theme, 0.062f, 5, hitMetal, false, phase + random.nextDouble() * 0.2);
            }

            // 每秒自动防御攻击范围内敌人（时间戳调度，防止轮询延迟漏攻）
            if (runtime.nextAttackTick < 0L) {
                runtime.nextAttackTick = currentTick + runtime.staggerOffset;
            }
            if (PylonTargetingMath.shouldTriggerPulse(currentTick, runtime.nextAttackTick)) {
                runtime.nextAttackTick = PylonTargetingMath.scheduleNextAttackTick(currentTick, config.pylonAttackIntervalTicks());
                if (config.pylonAttackHostiles()) {
                    executeDefenseStrike(world, pylon, pylonBlock, facing, tip, tipVec, theme, phase, hasViewer, attackParams);
                }
            }
        }
    }

    private void executeDefenseStrike(
            World world,
            TeslaPylon pylon,
            Block pylonBlock,
            BlockFace facing,
            Location tip,
            Vector3f tipVec,
            ArcTheme theme,
            double phase,
            boolean hasViewer,
            ArcParams attackParams
    ) {
        double range = PylonTargetingMath.effectiveRange(config.pylonAttackRange(), config.pylonRangePerLevel(), pylon.level());
        int targetCap = PylonTargetingMath.effectiveTargetCap(config.pylonMaxTargetsPerPulse());
        boolean requireLos = config.pylonRequireLineOfSight();

        // 沿避雷针朝向外移 0.12 格作为视线检测锚点，避免射线误撞自身方块
        Location losOrigin = tip.clone().add(
                facing.getModX() * 0.12,
                facing.getModY() * 0.12,
                facing.getModZ() * 0.12
        );

        List<StrikeCandidate> candidates = new ArrayList<>();
        for (Entity entity : world.getNearbyEntities(tip, range, range, range, LivingEntity.class::isInstance)) {
            LivingEntity living = (LivingEntity) entity;
            if (!isPylonEnemy(living, pylon.ownerId())) {
                continue;
            }
            Vector3f center = TeslaDischargeEngine.centerOf(living);
            if (!PylonTargetingMath.isWithinSphericalRange(tipVec, center, range)) {
                continue;
            }
            if (requireLos && !hasLineOfSight(world, losOrigin, living, center)) {
                continue;
            }
            candidates.add(new StrikeCandidate(living, center, tipVec.distanceSquared(center)));
        }

        if (candidates.isEmpty()) {
            return;
        }

        candidates.sort(Comparator.comparingDouble(StrikeCandidate::distSq));
        int hitCount = Math.min(candidates.size(), targetCap);

        pulseLightningRod(pylonBlock);
        soundEngine.playPylonStrike(tip);

        if (hasViewer) {
            List<Player> tipReceivers = renderer.collectReceivers(world, tip.getX(), tip.getY(), tip.getZ());
            renderer.spawnParticle(world, tipReceivers, Particle.ELECTRIC_SPARK, tip.getX(), tip.getY(), tip.getZ(), 5, 0.14, 0.14, 0.14, 0.18, null, false, true);
        }

        Player owner = pylon.ownerId() != null ? Bukkit.getPlayer(pylon.ownerId()) : null;
        double dmg = config.pylonAttackDamage() * (1.0 + (pylon.level() - 1) * config.damageLevelMultiplier());

        for (int idx = 0; idx < hitCount; idx++) {
            StrikeCandidate hit = candidates.get(idx);
            LivingEntity target = hit.entity();
            Vector3f targetPos = hit.center();
            boolean useDisplay = idx < MAX_DISPLAY_BOLTS_PER_PULSE;

            ArcTree bolt = ArcGeometry.generateFractalArc(tipVec, targetPos, attackParams, random);
            renderer.spawnPylonArc(world, bolt, theme, 0.072f, 6, useDisplay, true, false, phase + idx * 0.13);
            dischargeEngine.applyArcDamage(target, owner, tip, dmg, -1);
            shockManager.applyShock(target, 18, theme);
            if (idx < MAX_TARGET_SOUNDS_PER_PULSE) {
                soundEngine.playChainZap(target.getLocation(), idx);
            }
        }
    }

    private boolean isPylonEnemy(LivingEntity entity, @Nullable UUID ownerId) {
        if (!entity.isValid() || entity.isDead()) {
            return false;
        }
        if (entity instanceof ArmorStand || entity instanceof Display) {
            return false;
        }
        if (!config.damageHurtTamedPets() && entity instanceof Tameable tameable && tameable.isTamed()) {
            return false;
        }
        if (entity instanceof Player targetPlayer) {
            if (!config.damagePvp()) {
                return false;
            }
            if (ownerId != null && ownerId.equals(targetPlayer.getUniqueId())) {
                return false;
            }
            return targetPlayer.getGameMode() != GameMode.CREATIVE
                    && targetPlayer.getGameMode() != GameMode.SPECTATOR;
        }
        if (entity instanceof Enemy) {
            return true;
        }
        return entity instanceof Mob mob && mob.getTarget() instanceof Player;
    }

    /**
     * 反向射线视线校验：从目标中心或目标眼睛射向避雷针尖端外侧 {@code losOrigin}，
     * 距离收缩 {@code 0.65} 格并忽略可穿透方块，避免误撞避雷针自身方块。
     */
    private static boolean hasLineOfSight(World world, Location losOrigin, LivingEntity target, Vector3f targetCenter) {
        if (isPointVisibleToOrigin(world, losOrigin, targetCenter.x, targetCenter.y, targetCenter.z)) {
            return true;
        }
        Location eye = target.getEyeLocation();
        return isPointVisibleToOrigin(world, losOrigin, eye.getX(), eye.getY(), eye.getZ());
    }

    private static boolean isPointVisibleToOrigin(World world, Location losOrigin, double x, double y, double z) {
        double dx = losOrigin.getX() - x;
        double dy = losOrigin.getY() - y;
        double dz = losOrigin.getZ() - z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double traceDist = dist - 0.65;
        if (traceDist <= 0.05) {
            return true;
        }
        Location from = new Location(world, x, y, z);
        Vector dir = new Vector(dx / dist, dy / dist, dz / dist);
        RayTraceResult hit = world.rayTraceBlocks(from, dir, traceDist, FluidCollisionMode.NEVER, true);
        return hit == null;
    }

    private Vector3f randomHemisphereDirection(BlockFace facing) {
        Vector3f axis = new Vector3f(facing.getModX(), facing.getModY(), facing.getModZ());
        if (axis.lengthSquared() < 0.5f) {
            axis.set(0f, 1f, 0f);
        } else {
            axis.normalize();
        }
        Vector3f candidate = renderer.randomUnitVector();
        float dot = candidate.dot(axis);
        if (dot < 0.12f) {
            // 反射回开放半球并稍微偏向朝向法线
            candidate.fma(0.35f - dot, axis).normalize();
        }
        return candidate;
    }

    private static BlockFace readFacing(Block block) {
        if (block.getBlockData() instanceof Directional directional) {
            return directional.getFacing();
        }
        return BlockFace.UP;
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
        runtimes.computeIfAbsent(bk, k -> new PylonRuntime(Math.abs(bk.hashCode()) % 20, -1L));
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
