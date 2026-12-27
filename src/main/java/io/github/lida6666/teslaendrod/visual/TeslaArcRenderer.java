package io.github.lida6666.teslaendrod.visual;

import io.github.lida6666.teslaendrod.config.PerformanceGuard;
import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.math.ArcGeometry;
import io.github.lida6666.teslaendrod.math.ArcGeometry.ArcParams;
import io.github.lida6666.teslaendrod.math.ArcGeometry.ArcTree;
import io.github.lida6666.teslaendrod.math.ArcGeometry.Segment;
import io.github.lida6666.teslaendrod.model.ArcTheme;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * 多层特斯拉电弧渲染引擎（v1.2.0 防闪光 / 第一人称防遮挡 / 电塔保留预算版）：
 * <ul>
 *     <li>彻底移除施法者手部近距 {@code Particle.FLASH}，落点爆闪严格按玩家眼睛距离过滤</li>
 *     <li>第一人称保护区：施法者眼前 {@code firstPersonClearRadius} 内仅渲染极细淡光芯，旁观者仍可见完整特效</li>
 *     <li>电塔保留粒子余量，防止手持持续电弧耗尽预算导致地面避雷针电弧消失</li>
 * </ul>
 */
public final class TeslaArcRenderer {

    private static final float[] DUST_SIZE_BUCKETS = {0.42f, 0.65f, 0.92f, 1.28f};
    private static final int PYLON_RESERVED_BUDGET = 260;

    private static final class ActiveArc {
        final World world;
        ArcTree tree;
        final ArcTheme theme;
        final int totalLifeTicks;
        int remainingTicks;
        final double phaseOffset;
        final float morphAmplitude;
        final float thermalRiseY;
        final boolean trailEnabled;
        final @Nullable UUID casterId;
        final boolean reservePriority;

        ActiveArc(
                World world,
                ArcTree tree,
                ArcTheme theme,
                int lifeTicks,
                double phaseOffset,
                float morphAmplitude,
                float thermalRiseY,
                boolean trailEnabled,
                @Nullable UUID casterId,
                boolean reservePriority
        ) {
            this.world = world;
            this.tree = tree;
            this.theme = theme;
            this.totalLifeTicks = Math.max(1, lifeTicks);
            this.remainingTicks = Math.max(1, lifeTicks);
            this.phaseOffset = phaseOffset;
            this.morphAmplitude = morphAmplitude;
            this.thermalRiseY = thermalRiseY;
            this.trailEnabled = trailEnabled;
            this.casterId = casterId;
            this.reservePriority = reservePriority;
        }
    }

    private final PluginConfig config;
    private final PerformanceGuard guard;
    private final DisplayEntityManager displayManager;
    private final List<ActiveArc> activeArcs = new ArrayList<>();
    private final Map<ArcTheme, Particle.DustOptions[]> coreDustCache = new EnumMap<>(ArcTheme.class);
    private final Map<ArcTheme, Particle.DustTransition[]> coronaDustCache = new EnumMap<>(ArcTheme.class);
    private final Random random = new Random();

    private int particlesThisTick;
    private int lastTickParticleCount;
    private int currentTickBudget;

    public TeslaArcRenderer(PluginConfig config, PerformanceGuard guard, DisplayEntityManager displayManager) {
        this.config = config;
        this.guard = guard;
        this.displayManager = displayManager;
        initDustCaches();
    }

    private void initDustCaches() {
        for (ArcTheme theme : ArcTheme.values()) {
            if (theme.isRainbow()) {
                continue;
            }
            Particle.DustOptions[] core = new Particle.DustOptions[DUST_SIZE_BUCKETS.length];
            Particle.DustTransition[] corona = new Particle.DustTransition[DUST_SIZE_BUCKETS.length];
            for (int i = 0; i < DUST_SIZE_BUCKETS.length; i++) {
                core[i] = new Particle.DustOptions(theme.coreColor(), DUST_SIZE_BUCKETS[i]);
                corona[i] = new Particle.DustTransition(theme.midColor(), theme.outerColor(), DUST_SIZE_BUCKETS[i]);
            }
            coreDustCache.put(theme, core);
            coronaDustCache.put(theme, corona);
        }
    }

    public void beginTick() {
        this.lastTickParticleCount = this.particlesThisTick;
        this.particlesThisTick = 0;
        this.currentTickBudget = guard.effectiveParticleBudget(config.maxParticlesPerTick());
    }

    public int activeArcCount() {
        return activeArcs.size();
    }

    public int lastTickParticleCount() {
        return lastTickParticleCount;
    }

    public int currentTickBudget() {
        return currentTickBudget;
    }

    public void clearAll() {
        activeArcs.clear();
        particlesThisTick = 0;
    }

    /**
     * 过滤掉距离指定点眼睛不足 {@code minEyeDist} 格的玩家，防止近距离 {@code Particle.FLASH} 致盲闪屏。
     */
    public static List<Player> filterSafeFlashReceivers(
            List<Player> receivers,
            double x,
            double y,
            double z,
            double minEyeDist
    ) {
        if (receivers.isEmpty()) {
            return Collections.emptyList();
        }
        double minDistSq = minEyeDist * minEyeDist;
        List<Player> safe = null;
        for (int i = 0; i < receivers.size(); i++) {
            Player p = receivers.get(i);
            double dx = p.getX() - x;
            double dy = (p.getY() + p.getEyeHeight()) - y;
            double dz = p.getZ() - z;
            if (dx * dx + dy * dy + dz * dz >= minDistSq) {
                if (safe == null) {
                    safe = new ArrayList<>(receivers.size());
                }
                safe.add(p);
            }
        }
        return safe != null ? safe : Collections.emptyList();
    }

    /**
     * 快速判定世界某坐标附近是否存在玩家（零 Location 分配）。
     */
    public boolean hasNearbyPlayer(World world, double x, double y, double z, double maxDist) {
        double maxDistSq = maxDist * maxDist;
        List<Player> players = world.getPlayers();
        for (int i = 0; i < players.size(); i++) {
            Player p = players.get(i);
            double dx = p.getX() - x;
            double dy = p.getY() - y;
            double dz = p.getZ() - z;
            if (dx * dx + dy * dy + dz * dz <= maxDistSq) {
                return true;
            }
        }
        return false;
    }

    /**
     * 收集处于 {@link PluginConfig#viewDistance()} 内的接收玩家列表（零 Location 分配）。
     */
    public List<Player> collectReceivers(World world, double x, double y, double z) {
        List<Player> players = world.getPlayers();
        if (players.isEmpty()) {
            return Collections.emptyList();
        }
        double viewDistSq = config.viewDistance() * config.viewDistance();
        List<Player> receivers = null;
        for (int i = 0; i < players.size(); i++) {
            Player p = players.get(i);
            double dx = p.getX() - x;
            double dy = p.getY() - y;
            double dz = p.getZ() - z;
            if (dx * dx + dy * dy + dz * dz <= viewDistSq) {
                if (receivers == null) {
                    receivers = new ArrayList<>(Math.min(8, players.size()));
                }
                receivers.add(p);
            }
        }
        return receivers != null ? receivers : Collections.emptyList();
    }

    public List<Player> excludePlayer(List<Player> receivers, @Nullable Player excluded) {
        if (excluded == null || receivers.isEmpty()) {
            return receivers;
        }
        UUID exId = excluded.getUniqueId();
        List<Player> result = null;
        for (int i = 0; i < receivers.size(); i++) {
            Player p = receivers.get(i);
            if (!p.getUniqueId().equals(exId)) {
                if (result == null) {
                    result = new ArrayList<>(receivers.size());
                }
                result.add(p);
            }
        }
        return result != null ? result : Collections.emptyList();
    }

    public void spawnVolumetricArc(
            World world,
            ArcTree tree,
            ArcTheme theme,
            float baseThickness,
            int lifeTicks,
            boolean withBlockDisplays,
            boolean withImpactBurst,
            double phaseOffset
    ) {
        spawnVolumetricArc(world, tree, theme, baseThickness, lifeTicks, withBlockDisplays, withImpactBurst, phaseOffset, 0.14f, 0.06f, null, withImpactBurst, false);
    }

    public void spawnVolumetricArc(
            World world,
            ArcTree tree,
            ArcTheme theme,
            float baseThickness,
            int lifeTicks,
            boolean withBlockDisplays,
            boolean withImpactBurst,
            double phaseOffset,
            float morphAmplitude,
            float thermalRiseY
    ) {
        spawnVolumetricArc(world, tree, theme, baseThickness, lifeTicks, withBlockDisplays, withImpactBurst, phaseOffset, morphAmplitude, thermalRiseY, null, withImpactBurst, false);
    }

    public void spawnVolumetricArc(
            World world,
            ArcTree tree,
            ArcTheme theme,
            float baseThickness,
            int lifeTicks,
            boolean withBlockDisplays,
            boolean withImpactBurst,
            double phaseOffset,
            float morphAmplitude,
            float thermalRiseY,
            @Nullable Player caster,
            boolean allowTargetFlash
    ) {
        spawnVolumetricArc(world, tree, theme, baseThickness, lifeTicks, withBlockDisplays, withImpactBurst, phaseOffset, morphAmplitude, thermalRiseY, caster, allowTargetFlash, false);
    }

    public void spawnPylonArc(
            World world,
            ArcTree tree,
            ArcTheme theme,
            float baseThickness,
            int lifeTicks,
            boolean withImpactBurst,
            boolean allowTargetFlash,
            double phaseOffset
    ) {
        spawnPylonArc(world, tree, theme, baseThickness, lifeTicks, true, withImpactBurst, allowTargetFlash, phaseOffset);
    }

    public void spawnPylonArc(
            World world,
            ArcTree tree,
            ArcTheme theme,
            float baseThickness,
            int lifeTicks,
            boolean withBlockDisplays,
            boolean withImpactBurst,
            boolean allowTargetFlash,
            double phaseOffset
    ) {
        spawnVolumetricArc(world, tree, theme, baseThickness, lifeTicks, withBlockDisplays, withImpactBurst, phaseOffset, 0.14f, 0.08f, null, allowTargetFlash, true);
    }

    public void spawnVolumetricArc(
            World world,
            ArcTree tree,
            ArcTheme theme,
            float baseThickness,
            int lifeTicks,
            boolean withBlockDisplays,
            boolean withImpactBurst,
            double phaseOffset,
            float morphAmplitude,
            float thermalRiseY,
            @Nullable Player caster,
            boolean allowTargetFlash,
            boolean reservePriority
    ) {
        if (tree.segments().isEmpty()) {
            return;
        }

        Vector3f o = tree.origin();
        Vector3f t = tree.target();
        float midX = (o.x + t.x) * 0.5f;
        float midY = (o.y + t.y) * 0.5f;
        float midZ = (o.z + t.z) * 0.5f;
        List<Player> receivers = collectReceivers(world, midX, midY, midZ);
        if (receivers.isEmpty()) {
            return;
        }

        // 1. 3D 体积 BlockDisplay 层
        if (config.enableBlockDisplayBeams() && withBlockDisplays && guard.allowDisplaySpawn()) {
            BlockData coreData = displayManager.getBlockData(theme.coreBlock());
            int coreTtl = Math.max(2, lifeTicks - 1);
            int sheathTtl = Math.max(2, lifeTicks);
            int forkTtl = Math.max(2, lifeTicks - 2);

            List<Vector3f> beamPoints = ArcGeometry.downsamplePath(tree.primaryPath(), config.displayStride());
            int bn = beamPoints.size() - 1;
            for (int i = 0; i < bn; i++) {
                Vector3f a = beamPoints.get(i);
                Vector3f b = beamPoints.get(i + 1);
                double p = phaseOffset + ((i + 0.5) / Math.max(1, bn)) * 0.75;
                Color glow = theme.sampleGlowColor(p);
                displayManager.spawnBeamSegment(world, a, b, baseThickness, coreData, true, glow, coreTtl, true);
                if (config.displaySheathEnabled()) {
                    BlockData sheathData = displayManager.getBlockData(theme.sampleSheathBlock(p));
                    displayManager.spawnBeamSegment(world, a, b, baseThickness * 2.45f, sheathData, false, null, sheathTtl, true);
                }
            }

            if (config.displayOnForks()) {
                for (Segment seg : tree.segments()) {
                    if (seg.generation() == 1) {
                        double p = phaseOffset + seg.progressT() * 0.75;
                        displayManager.spawnBeamSegment(
                                world, seg.start(), seg.end(),
                                baseThickness * 0.52f, coreData, true, theme.sampleGlowColor(p), forkTtl, true
                        );
                    }
                }
            }
        }

        // 2. 首帧粒子栈（施法者第一人称近距自动淡化）
        renderParticleLayers(world, receivers, caster, tree, theme, 1.0f, phaseOffset, true, reservePriority);

        // 3. 爆闪仅在目标落点且远离玩家眼睛（>= flashMinEyeDistance）时发送，彻底杜绝手部/近距闪屏！
        if (config.enableColoredFlashes() && withImpactBurst && allowTargetFlash) {
            List<Player> safeFlashReceivers = filterSafeFlashReceivers(receivers, t.x, t.y, t.z, config.flashMinEyeDistance());
            if (!safeFlashReceivers.isEmpty()) {
                spawnParticle(world, safeFlashReceivers, Particle.FLASH, t.x, t.y, t.z, 1, 0, 0, 0, 0, theme.sampleFlashColor(phaseOffset + 0.35), true, reservePriority);
            }
        }

        // 4. 端点等离子冲击波环与迸裂火花
        if (withImpactBurst) {
            int burstPoints = config.displaySheathEnabled() ? 22 : 12;
            renderImpactBurst(world, receivers, t, theme, 1.35f, burstPoints, phaseOffset, reservePriority);
        }

        // 5. 注册多 tick 扭动上升余晖
        if (lifeTicks > 1 && (guard.allowDecorativeEffects() || reservePriority)) {
            int maxArcs = config.maxActiveArcs();
            if (activeArcs.size() >= maxArcs) {
                activeArcs.removeFirst();
            }
            activeArcs.add(new ActiveArc(
                    world, tree, theme, lifeTicks - 1, phaseOffset + 0.08,
                    morphAmplitude, thermalRiseY,
                    config.enableTrailStreamers() && guard.state() == PerformanceGuard.ThrottleState.NORMAL,
                    caster != null ? caster.getUniqueId() : null,
                    reservePriority
            ));
        }
    }

    /**
     * 每 tick 演化并重绘活跃余晖电弧（O(1) swap-and-pop）。
     */
    public void tick(long currentTick) {
        if (activeArcs.isEmpty()) {
            return;
        }
        double timeShift = (currentTick % 40) / 40.0;
        for (int i = activeArcs.size() - 1; i >= 0; i--) {
            ActiveArc arc = activeArcs.get(i);
            if (arc.remainingTicks <= 0 || (!arc.reservePriority && !guard.allowDecorativeEffects())) {
                int last = activeArcs.size() - 1;
                if (i != last) {
                    activeArcs.set(i, activeArcs.get(last));
                }
                activeArcs.remove(last);
                continue;
            }
            Vector3f o = arc.tree.origin();
            Vector3f t = arc.tree.target();
            List<Player> receivers = collectReceivers(arc.world, (o.x + t.x) * 0.5, (o.y + t.y) * 0.5, (o.z + t.z) * 0.5);
            if (!receivers.isEmpty()) {
                arc.tree = ArcGeometry.perturbArc(arc.tree, arc.morphAmplitude, arc.thermalRiseY, random);
                float intensity = (float) arc.remainingTicks / arc.totalLifeTicks;
                Player caster = arc.casterId != null ? Bukkit.getPlayer(arc.casterId) : null;
                renderParticleLayers(arc.world, receivers, caster, arc.tree, arc.theme, intensity, arc.phaseOffset + timeShift, arc.trailEnabled, arc.reservePriority);
            }
            arc.remainingTicks--;
        }
    }

    private void renderParticleLayers(
            World world,
            List<Player> receivers,
            @Nullable Player caster,
            ArcTree tree,
            ArcTheme theme,
            float intensity,
            double phaseOffset,
            boolean includeTrails,
            boolean reservePriority
    ) {
        int extraAllowance = reservePriority ? PYLON_RESERVED_BUDGET : 0;
        if (particlesThisTick >= currentTickBudget + 64 + extraAllowance) {
            return;
        }
        double baseStep = config.particleStep();
        double step = intensity >= 0.99f ? baseStep : baseStep * (1.0 + (1.0 - intensity) * 1.15);
        if (guard.state() == PerformanceGuard.ThrottleState.THROTTLED) {
            step *= 1.45;
        } else if (guard.state() == PerformanceGuard.ThrottleState.EMERGENCY) {
            step *= 2.2;
        }
        boolean wideSpacing = baseStep >= 0.18;

        // 计算施法者第一人称防遮挡保护区
        double clearRadius = caster != null ? config.firstPersonClearRadius() : 0.0;
        double clearRadiusSq = clearRadius * clearRadius;
        double eyeX = 0.0, eyeY = 0.0, eyeZ = 0.0;
        boolean hasCasterClearZone = false;
        List<Player> otherReceivers = receivers;
        List<Player> casterOnly = Collections.emptyList();

        if (caster != null && clearRadius > 0.0) {
            for (int i = 0; i < receivers.size(); i++) {
                if (receivers.get(i).getUniqueId().equals(caster.getUniqueId())) {
                    hasCasterClearZone = true;
                    eyeX = caster.getX();
                    eyeY = caster.getY() + caster.getEyeHeight();
                    eyeZ = caster.getZ();
                    otherReceivers = excludePlayer(receivers, caster);
                    casterOnly = Collections.singletonList(caster);
                    break;
                }
            }
        }

        Particle.DustOptions thinCore = getCoreDust(theme, 0.42f);

        for (Segment seg : tree.segments()) {
            if (particlesThisTick >= currentTickBudget + extraAllowance) {
                break;
            }
            Vector3f a = seg.start();
            Vector3f b = seg.end();
            float len = a.distance(b);
            if (len < 1e-4f) {
                continue;
            }
            int gen = seg.generation();
            if (gen == 2 && guard.state() != PerformanceGuard.ThrottleState.NORMAL) {
                continue;
            }
            double localStep = gen == 0 ? step : (gen == 1 ? step * 1.4 : step * 2.0);
            int samples = Math.max(1, (int) Math.ceil(len / localStep));

            double p = phaseOffset + seg.progressT() * 0.75;
            float coreSize = switch (gen) {
                case 0 -> (wideSpacing ? 0.92f : 0.75f) * (0.55f + 0.45f * intensity);
                case 1 -> (wideSpacing ? 0.62f : 0.50f) * (0.55f + 0.45f * intensity);
                default -> 0.40f * (0.55f + 0.45f * intensity);
            };
            float coronaSize = switch (gen) {
                case 0 -> 1.15f * (0.5f + 0.5f * intensity);
                case 1 -> 0.85f * (0.5f + 0.5f * intensity);
                default -> 0.55f * (0.5f + 0.5f * intensity);
            };

            Particle.DustOptions coreOpt = getCoreDust(theme, coreSize);
            Particle.DustTransition coronaOpt = getCoronaDust(theme, coronaSize, p);

            float dx = (b.x - a.x) / samples;
            float dy = (b.y - a.y) / samples;
            float dz = (b.z - a.z) / samples;

            for (int i = 0; i <= samples; i++) {
                double x = a.x + dx * i;
                double y = a.y + dy * i;
                double z = a.z + dz * i;

                boolean insideClearZone = false;
                if (hasCasterClearZone) {
                    double ex = x - eyeX;
                    double ey = y - eyeY;
                    double ez = z - eyeZ;
                    insideClearZone = (ex * ex + ey * ey + ez * ez) < clearRadiusSq;
                }

                if (insideClearZone) {
                    // 施法者眼前：仅保留极细光芯，零烟雾零眩光
                    if (gen == 0 && i % 2 == 0) {
                        spawnParticle(world, casterOnly, Particle.DUST, x, y, z, 1, 0, 0, 0, 0, thinCore, false, reservePriority);
                    }
                    // 旁观者仍可看到完整粒子
                    if (!otherReceivers.isEmpty()) {
                        if (!spawnParticle(world, otherReceivers, Particle.DUST, x, y, z, 1, 0, 0, 0, 0, coreOpt, false, reservePriority)) {
                            break;
                        }
                        if (gen == 0 || (gen == 1 && i % 2 == 0)) {
                            double j = gen == 0 ? 0.05 : 0.03;
                            spawnParticle(world, otherReceivers, Particle.DUST_COLOR_TRANSITION, x, y, z, 1, j, j, j, 0, coronaOpt, false, reservePriority);
                        }
                    }
                } else {
                    if (!spawnParticle(world, receivers, Particle.DUST, x, y, z, 1, 0, 0, 0, 0, coreOpt, false, reservePriority)) {
                        break;
                    }
                    if (gen == 0 || (gen == 1 && i % 2 == 0)) {
                        double j = gen == 0 ? 0.05 : 0.03;
                        spawnParticle(world, receivers, Particle.DUST_COLOR_TRANSITION, x, y, z, 1, j, j, j, 0, coronaOpt, false, reservePriority);
                    }
                }
            }

            if (intensity >= 0.45f && particlesThisTick < currentTickBudget + extraAllowance) {
                boolean bInsideClear = hasCasterClearZone && distSq(b.x, b.y, b.z, eyeX, eyeY, eyeZ) < clearRadiusSq;
                List<Player> sparkTargets = bInsideClear ? otherReceivers : receivers;
                if (!sparkTargets.isEmpty()) {
                    int sparkCount = gen == 0 ? (intensity >= 0.99f ? 2 : 1) : 1;
                    spawnParticle(world, sparkTargets, Particle.ELECTRIC_SPARK, b.x, b.y, b.z, sparkCount, 0.08, 0.08, 0.08, 0.14, null, false, reservePriority);
                    if (gen == 0 && intensity >= 0.99f && random.nextFloat() < 0.65f) {
                        spawnParticle(world, sparkTargets, Particle.END_ROD, b.x, b.y, b.z, 1, 0.06, 0.06, 0.06, 0.03, null, false, reservePriority);
                    }
                }
            }
        }

        // 起点火花仅发给旁观者，绝不溅射在施法者脸上
        if (intensity >= 0.99f) {
            Vector3f o = tree.origin();
            Vector3f t = tree.target();
            if (!otherReceivers.isEmpty()) {
                spawnParticle(world, otherReceivers, Particle.ELECTRIC_SPARK, o.x, o.y, o.z, 6, 0.12, 0.12, 0.12, 0.25, null, true, reservePriority);
            }
            spawnParticle(world, receivers, Particle.ELECTRIC_SPARK, t.x, t.y, t.z, 8, 0.16, 0.16, 0.16, 0.35, null, true, reservePriority);
        }

        if (includeTrails && config.enableTrailStreamers()
                && guard.state() == PerformanceGuard.ThrottleState.NORMAL
                && tree.primaryPath().size() >= 5) {
            List<Vector3f> path = tree.primaryPath();
            for (int i = 0; i < path.size() - 4; i += 4) {
                if (particlesThisTick >= currentTickBudget + extraAllowance) {
                    break;
                }
                Vector3f curr = path.get(i);
                Vector3f next = path.get(Math.min(path.size() - 1, i + 4));
                boolean nearCaster = hasCasterClearZone && distSq(curr.x, curr.y, curr.z, eyeX, eyeY, eyeZ) < clearRadiusSq;
                List<Player> trailTargets = nearCaster ? otherReceivers : receivers;
                if (trailTargets.isEmpty()) {
                    continue;
                }
                double p = phaseOffset + ((double) i / path.size()) * 0.75;
                Location targetLoc = new Location(world, next.x, next.y, next.z);
                Particle.Trail trail = new Particle.Trail(targetLoc, theme.sampleMidColor(p), 5);
                spawnParticle(world, trailTargets, Particle.TRAIL, curr.x, curr.y, curr.z, 1, 0.03, 0.03, 0.03, 0, trail, false, reservePriority);
            }
        }
    }

    public void renderImpactBurst(World world, Vector3f center, ArcTheme theme, float radius, int points, double phase) {
        List<Player> receivers = collectReceivers(world, center.x, center.y, center.z);
        if (!receivers.isEmpty()) {
            renderImpactBurst(world, receivers, center, theme, radius, points, phase, false);
        }
    }

    public void renderImpactBurst(World world, List<Player> receivers, Vector3f center, ArcTheme theme, float radius, int points, double phase) {
        renderImpactBurst(world, receivers, center, theme, radius, points, phase, false);
    }

    public void renderImpactBurst(
            World world,
            List<Player> receivers,
            Vector3f center,
            ArcTheme theme,
            float radius,
            int points,
            double phase,
            boolean reservePriority
    ) {
        if (receivers.isEmpty()) {
            return;
        }
        int safePoints = Math.max(8, guard.state() == PerformanceGuard.ThrottleState.NORMAL ? points : points / 2);
        double angleStep = (Math.PI * 2.0) / safePoints;
        for (int i = 0; i < safePoints; i++) {
            double angle = i * angleStep;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double px = center.x + cos * radius;
            double pz = center.z + sin * radius;
            double p = phase + (double) i / safePoints;
            Particle.DustTransition opt = getCoronaDust(theme, 1.28f, p);
            if (!spawnParticle(world, receivers, Particle.DUST_COLOR_TRANSITION, px, center.y + 0.08, pz, 1, 0.04, 0.08, 0.04, 0, opt, false, reservePriority)) {
                break;
            }
            if (i % 2 == 0) {
                spawnParticle(world, receivers, Particle.ELECTRIC_SPARK, center.x + cos * 0.25, center.y + 0.1, center.z + sin * 0.25, 0, cos, 0.18, sin, 0.45, null, false, reservePriority);
            }
        }
        spawnParticle(world, receivers, Particle.SOUL_FIRE_FLAME, center.x, center.y + 0.1, center.z, 6, 0.28, 0.22, 0.28, 0.12, null, false, reservePriority);
        spawnParticle(world, receivers, Particle.ENCHANTED_HIT, center.x, center.y + 0.1, center.z, 8, 0.35, 0.35, 0.35, 0.28, null, false, reservePriority);
        spawnParticle(world, receivers, Particle.END_ROD, center.x, center.y + 0.15, center.z, 5, 0.25, 0.25, 0.25, 0.16, null, false, reservePriority);
    }

    public void renderSonicPulseRing(
            World world,
            Vector3f center,
            Vector3f axisUnit,
            float radius,
            ArcTheme theme,
            double phase,
            boolean withSonicBoom
    ) {
        List<Player> receivers = collectReceivers(world, center.x, center.y, center.z);
        if (receivers.isEmpty()) {
            return;
        }
        Vector3f u = new Vector3f();
        Vector3f v = new Vector3f();
        ArcGeometry.buildOrthonormalBasis(axisUnit, u, v);

        int count = config.displaySheathEnabled() ? 20 : 12;
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2.0 * i) / count;
            float cos = (float) Math.cos(angle) * radius;
            float sin = (float) Math.sin(angle) * radius;
            float px = center.x + u.x * cos + v.x * sin;
            float py = center.y + u.y * cos + v.y * sin;
            float pz = center.z + u.z * cos + v.z * sin;

            double p = phase + (double) i / count;
            Particle.DustTransition opt = getCoronaDust(theme, 1.28f, p);
            if (!spawnParticle(world, receivers, Particle.DUST_COLOR_TRANSITION, px, py, pz, 1, 0.02, 0.02, 0.02, 0, opt, false, false)) {
                break;
            }
            if (i % 4 == 0) {
                spawnParticle(world, receivers, Particle.ELECTRIC_SPARK, px, py, pz, 1, 0.05, 0.05, 0.05, 0.12, null, false, false);
            }
        }
        if (withSonicBoom) {
            spawnParticle(world, receivers, Particle.SONIC_BOOM, center.x, center.y, center.z, 1, 0, 0, 0, 0, null, true, false);
        }
    }

    /**
     * 非遮挡式手持杖尖电晕：本人仅在右下角尖端看到极微弱静电星点，旁观者可见小电弧。
     */
    public void renderHandCorona(World world, Player holder, Vector3f tip, ArcTheme theme, int level, long tick) {
        if (!guard.allowDecorativeEffects()) {
            return;
        }
        List<Player> receivers = collectReceivers(world, tip.x, tip.y, tip.z);
        if (receivers.isEmpty()) {
            return;
        }
        double phase = (tick % 40) / 40.0;
        // 自己视角仅保留一颗细微的尖端星点
        spawnParticle(world, Collections.singletonList(holder), Particle.ELECTRIC_SPARK, tip.x, tip.y, tip.z, 1, 0.03, 0.03, 0.03, 0.01, null, false, false);
        spawnParticle(world, Collections.singletonList(holder), Particle.DUST, tip.x, tip.y, tip.z, 1, 0.02, 0.02, 0.02, 0, getCoreDust(theme, 0.42f), false, false);

        // 旁观者视角保留微弧电晕
        List<Player> others = excludePlayer(receivers, holder);
        if (!others.isEmpty() && level >= 3 && particlesThisTick < currentTickBudget) {
            spawnParticle(world, others, Particle.ELECTRIC_SPARK, tip.x, tip.y, tip.z, 2, 0.10, 0.10, 0.10, 0.04, null, false, false);
            float r = 0.40f + random.nextFloat() * 0.40f;
            Vector3f end = new Vector3f(tip).fma(r, randomUnitVector());
            ArcTree mini = ArcGeometry.generateFractalArc(tip, end, new ArcParams(2, 0.95f, 0.10f, 0, 0f, 0f, 0.03f), random);
            renderParticleLayers(world, others, null, mini, theme, 0.72f, phase, false, false);
        }
    }

    public void renderNovaCharge(World world, Vector3f center, ArcTheme theme, double progress, long tick) {
        List<Player> receivers = collectReceivers(world, center.x, center.y, center.z);
        if (receivers.isEmpty()) {
            return;
        }
        double clamped = Math.clamp(progress, 0.0, 1.0);
        float radius = (float) (2.6 * (1.0 - clamped * 0.72));
        double phase = (tick % 30) / 30.0;

        for (int i = 0; i < 6; i++) {
            Vector3f dir = randomUnitVector().mul(Math.max(2.2f, radius + 1.4f));
            spawnParticle(world, receivers, Particle.ENCHANT, center.x, center.y, center.z, 0, dir.x, dir.y, dir.z, 0.85, null, false, false);
            spawnParticle(world, receivers, Particle.PORTAL, center.x, center.y, center.z, 0, dir.x * 0.8, dir.y * 0.8, dir.z * 0.8, 0.85, null, false, false);
        }
        spawnParticle(world, receivers, Particle.ELECTRIC_SPARK, center.x, center.y, center.z, 4, 0.25, 0.25, 0.25, 0.15, null, true, false);

        if (config.enableBlockDisplayBeams() && guard.allowDisplaySpawn()) {
            BlockData ringData = displayManager.getBlockData(theme.sampleSheathBlock(phase));
            Color glow = theme.sampleGlowColor(phase);
            int segs = config.displayStride() >= 2 ? 6 : 10;
            spawnTiltRing(world, center, radius, segs, 0.55f, tick * 0.45, ringData, glow);
            spawnTiltRing(world, center, radius * 0.78f, segs, -0.68f, -tick * 0.55, ringData, glow);
        } else {
            renderImpactBurst(world, receivers, center, theme, radius, 12, phase, false);
        }
    }

    public void renderShockCrawl(LivingEntity entity, ArcTheme theme, double phase) {
        if (!guard.allowDecorativeEffects()) {
            return;
        }
        World world = entity.getWorld();
        List<Player> receivers = collectReceivers(world, entity.getX(), entity.getY() + 1.0, entity.getZ());
        if (receivers.isEmpty()) {
            return;
        }
        BoundingBox box = entity.getBoundingBox();
        double minX = box.getMinX();
        double minY = box.getMinY();
        double minZ = box.getMinZ();
        double sx = Math.max(0.4, box.getWidthX());
        double sy = Math.max(0.6, box.getHeight());
        double sz = Math.max(0.4, box.getWidthZ());

        Vector3f a = new Vector3f(
                (float) (minX + random.nextDouble() * sx),
                (float) (minY + random.nextDouble() * sy),
                (float) (minZ + random.nextDouble() * sz)
        );
        Vector3f b = new Vector3f(
                (float) (minX + random.nextDouble() * sx),
                (float) (minY + random.nextDouble() * sy),
                (float) (minZ + random.nextDouble() * sz)
        );
        ArcTree crawl = ArcGeometry.generateFractalArc(a, b, new ArcParams(2, 0.9f, 0.08f, 0, 0f, 0f, 0.03f), random);
        renderParticleLayers(world, receivers, null, crawl, theme, 0.65f, phase, false, false);
        spawnParticle(world, receivers, Particle.ELECTRIC_SPARK, b.x, b.y, b.z, 1, 0.12, 0.12, 0.12, 0.1, null, false, false);
    }

    private void spawnTiltRing(
            World world,
            Vector3f center,
            float radius,
            int segments,
            float tiltX,
            double yaw,
            BlockData data,
            Color glow
    ) {
        float cosTilt = (float) Math.cos(tiltX);
        float sinTilt = (float) Math.sin(tiltX);
        float cosYaw = (float) Math.cos(yaw);
        float sinYaw = (float) Math.sin(yaw);

        Vector3f prev = null;
        Vector3f first = null;
        for (int i = 0; i <= segments; i++) {
            Vector3f pt;
            if (i == segments) {
                pt = first;
            } else {
                double a = (Math.PI * 2.0 * i) / segments;
                float lx = (float) Math.cos(a) * radius;
                float lz = (float) Math.sin(a) * radius;
                float ty = -lz * sinTilt;
                float tz = lz * cosTilt;
                float rx = lx * cosYaw + tz * sinYaw;
                float rz = -lx * sinYaw + tz * cosYaw;
                pt = new Vector3f(center.x + rx, center.y + ty, center.z + rz);
                if (i == 0) {
                    first = pt;
                }
            }
            if (prev != null && pt != null) {
                displayManager.spawnBeamSegment(world, prev, pt, 0.06f, data, true, glow, 2, false);
            }
            prev = pt;
        }
    }

    public Vector3f randomUnitVector() {
        double theta = random.nextDouble() * Math.PI * 2.0;
        double z = random.nextDouble() * 2.0 - 1.0;
        double r = Math.sqrt(Math.max(0.0, 1.0 - z * z));
        return new Vector3f((float) (r * Math.cos(theta)), (float) z, (float) (r * Math.sin(theta)));
    }

    public <T> boolean spawnParticle(
            World world,
            List<Player> receivers,
            Particle particle,
            double x,
            double y,
            double z,
            int count,
            double dx,
            double dy,
            double dz,
            double extra,
            T data,
            boolean highPriority
    ) {
        return spawnParticle(world, receivers, particle, x, y, z, count, dx, dy, dz, extra, data, highPriority, false);
    }

    public <T> boolean spawnParticle(
            World world,
            List<Player> receivers,
            Particle particle,
            double x,
            double y,
            double z,
            int count,
            double dx,
            double dy,
            double dz,
            double extra,
            T data,
            boolean highPriority,
            boolean reservePriority
    ) {
        if (receivers.isEmpty()) {
            return false;
        }
        int cost = Math.max(1, count);
        int extraAllowance = reservePriority ? PYLON_RESERVED_BUDGET : 0;
        int limit = (highPriority ? currentTickBudget + 64 : currentTickBudget) + extraAllowance;
        if (particlesThisTick + cost > limit) {
            return false;
        }
        particlesThisTick += cost;
        world.spawnParticle(particle, receivers, null, x, y, z, count, dx, dy, dz, extra, data, true);
        return true;
    }

    private Particle.DustOptions getCoreDust(ArcTheme theme, float size) {
        Particle.DustOptions[] buckets = coreDustCache.get(theme);
        if (buckets != null) {
            return buckets[bucketIndex(size)];
        }
        return new Particle.DustOptions(theme.coreColor(), Math.clamp(size, 0.1f, 4.0f));
    }

    private Particle.DustTransition getCoronaDust(ArcTheme theme, float size, double phase) {
        Particle.DustTransition[] buckets = coronaDustCache.get(theme);
        if (buckets != null) {
            return buckets[bucketIndex(size)];
        }
        return new Particle.DustTransition(theme.sampleMidColor(phase), theme.sampleOuterColor(phase), Math.clamp(size, 0.1f, 4.0f));
    }

    private static int bucketIndex(float size) {
        if (size < 0.52f) {
            return 0;
        }
        if (size < 0.78f) {
            return 1;
        }
        if (size < 1.1f) {
            return 2;
        }
        return 3;
    }

    private static double distSq(double x1, double y1, double z1, double x2, double y2, double z2) {
        double dx = x1 - x2;
        double dy = y1 - y2;
        double dz = z1 - z2;
        return dx * dx + dy * dy + dz * dz;
    }
}
