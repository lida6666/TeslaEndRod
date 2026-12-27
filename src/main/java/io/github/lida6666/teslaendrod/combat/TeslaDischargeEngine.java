package io.github.lida6666.teslaendrod.combat;

import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.math.ArcGeometry;
import io.github.lida6666.teslaendrod.math.ArcGeometry.ArcParams;
import io.github.lida6666.teslaendrod.math.ArcGeometry.ArcTree;
import io.github.lida6666.teslaendrod.model.ArcTheme;
import io.github.lida6666.teslaendrod.model.TeslaRodAttributes;
import io.github.lida6666.teslaendrod.visual.TeslaArcRenderer;
import io.github.lida6666.teslaendrod.visual.TeslaSoundEngine;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.MainHand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * 负责计算末地烛杖尖发射点、索敌与导电吸附、连锁传导及全部 5 种放电模式。
 */
public final class TeslaDischargeEngine {

    private record AimResult(Vector3f endPos, @Nullable LivingEntity target, boolean conductiveSnap) {
    }

    private static final class StreamState {
        ArcTree lastTree;
        long lastRegenTick;
    }

    private final JavaPlugin plugin;
    private final PluginConfig config;
    private final TeslaArcRenderer renderer;
    private final TeslaSoundEngine soundEngine;
    private final ShockStatusManager shockManager;
    private final Map<UUID, StreamState> streamStates = new HashMap<>();
    private final Random random = new Random();

    public TeslaDischargeEngine(
            JavaPlugin plugin,
            PluginConfig config,
            TeslaArcRenderer renderer,
            TeslaSoundEngine soundEngine,
            ShockStatusManager shockManager
    ) {
        this.plugin = plugin;
        this.config = config;
        this.renderer = renderer;
        this.soundEngine = soundEngine;
        this.shockManager = shockManager;
    }

    public void clearStreamState(UUID playerId) {
        streamStates.remove(playerId);
    }

    public void clearAll() {
        streamStates.clear();
    }

    /**
     * 计算手持末地烛的物理发光尖端世界坐标。
     */
    public Vector3f computeHandTip(Player player, EquipmentSlot hand) {
        Location eye = player.getEyeLocation();
        Vector forward = eye.getDirection().normalize();
        Vector worldUp = new Vector(0, 1, 0);
        Vector right = forward.clone().crossProduct(worldUp);
        if (right.lengthSquared() < 1e-6) {
            right = new Vector(1, 0, 0);
        } else {
            right.normalize();
        }
        boolean isRightSide = (hand == EquipmentSlot.HAND) == (player.getMainHand() == MainHand.RIGHT);
        double sideSign = isRightSide ? 1.0 : -1.0;

        Location tip = eye.clone()
                .add(forward.multiply(0.95))
                .add(right.multiply(0.40 * sideSign))
                .add(0, -0.22, 0);
        return toVec3f(tip);
    }

    /**
     * 持续电弧模式：每 tick 调用（20 TPS），融合雅各布天梯连续扭动与定期重绘分形主束 + 副丝 + 连锁导电。
     */
    public void tickContinuousStream(Player player, EquipmentSlot hand, TeslaRodAttributes attrs, long tick) {
        World world = player.getWorld();
        Vector3f origin = computeHandTip(player, hand);
        double maxRange = attrs.effectiveRange(config);
        AimResult aim = findAimTarget(player, maxRange, true);
        Vector3f target = aim.endPos();
        ArcTheme theme = attrs.theme();
        double phase = (tick % 36) / 36.0;

        StreamState state = streamStates.computeIfAbsent(player.getUniqueId(), k -> new StreamState());
        boolean regen = state.lastTree == null
                || (tick - state.lastRegenTick) >= 2
                || state.lastTree.target().distanceSquared(target) > 1.0f;

        if (regen) {
            ArcParams mainParams = ArcParams.stream().withBranchDensity(config.branchDensity());
            ArcTree mainTree = ArcGeometry.generateFractalArc(origin, target, mainParams, random);
            state.lastTree = mainTree;
            state.lastRegenTick = tick;

            renderer.spawnVolumetricArc(world, mainTree, theme, mainParams.baseThickness(), 3, true, true, phase, 0.16f, 0.08f);

            // 额外叠加 2 股高能伴随等离子细丝，强化特斯拉电弧视觉张力
            ArcParams filamentParams = new ArcParams(4, 0.92f, 0.52f, 1, 0.28f, 0.0f, 0.042f);
            for (int f = 0; f < 2; f++) {
                ArcTree filament = ArcGeometry.generateFractalArc(origin, target, filamentParams, random);
                renderer.spawnVolumetricArc(world, filament, theme, filamentParams.baseThickness(), 2, false, false, phase + (f + 1) * 0.22);
            }
        } else {
            state.lastTree = ArcGeometry.perturbArc(state.lastTree, 0.16f, 0.06f, random);
            renderer.spawnVolumetricArc(world, state.lastTree, theme, 0.065f, 2, false, false, phase);
        }

        // 每 4 tick 施加一次持续电击伤害与连锁跳跃
        if (tick % 4 == 0) {
            Location impactLoc = toLoc(world, target);
            shockManager.addScorchPoint(impactLoc, 22, theme);

            if (aim.target() != null) {
                double dmg = config.continuousDamagePerHit() * attrs.damageMultiplier(config);
                applyArcDamage(aim.target(), player, toLoc(world, origin), dmg, 2);
                shockManager.applyShock(aim.target(), 24, theme);

                int maxChains = Math.max(2, attrs.effectiveMaxChains(config) / 2);
                List<LivingEntity> chain = resolveChainTargets(aim.target(), player, maxChains, config.chainJumpRange());
                Vector3f prev = centerOf(aim.target());
                for (int i = 0; i < chain.size(); i++) {
                    LivingEntity next = chain.get(i);
                    Vector3f nextPos = centerOf(next);
                    ArcTree chainTree = ArcGeometry.generateFractalArc(prev, nextPos, ArcParams.chain().withBranchDensity(config.branchDensity() * 0.7), random);
                    renderer.spawnVolumetricArc(world, chainTree, theme, 0.052f, 3, true, true, phase + i * 0.18);
                    applyArcDamage(next, player, toLoc(world, prev), dmg * 0.75, 2);
                    shockManager.applyShock(next, 20, theme);
                    prev = nextPos;
                }
            }
        }

        soundEngine.playContinuousHum(toLoc(world, origin), toLoc(world, target), tick);
    }

    /**
     * 左键瞬发高压鞭击电弧：强分叉 + 5 tick 余晖扭动 + 局部连锁跳跃。
     */
    public void fireQuickSnap(Player player, EquipmentSlot hand, TeslaRodAttributes attrs) {
        World world = player.getWorld();
        Vector3f origin = computeHandTip(player, hand);
        AimResult aim = findAimTarget(player, attrs.effectiveRange(config), true);
        ArcTheme theme = attrs.theme();
        double phase = random.nextDouble();

        ArcParams params = ArcParams.snap().withBranchDensity(config.branchDensity() * 1.15);
        ArcTree main = ArcGeometry.generateFractalArc(origin, aim.endPos(), params, random);
        renderer.spawnVolumetricArc(world, main, theme, params.baseThickness(), 5, true, true, phase);

        // 伴随双细丝
        ArcTree aux = ArcGeometry.generateFractalArc(origin, aim.endPos(), new ArcParams(4, 1.05f, 0.45f, 2, 0.35f, 0.25f, 0.048f), random);
        renderer.spawnVolumetricArc(world, aux, theme, 0.048f, 4, true, false, phase + 0.18);

        Location impactLoc = toLoc(world, aim.endPos());
        shockManager.addScorchPoint(impactLoc, 34, theme);
        soundEngine.playSnapCrack(impactLoc);

        if (aim.target() != null) {
            double dmg = config.snapDamage() * attrs.damageMultiplier(config);
            applyArcDamage(aim.target(), player, toLoc(world, origin), dmg, -1);
            shockManager.applyShock(aim.target(), 35, theme);

            int hops = 1 + attrs.level() / 2;
            List<LivingEntity> chain = resolveChainTargets(aim.target(), player, hops, config.chainJumpRange());
            Vector3f prev = centerOf(aim.target());
            for (int i = 0; i < chain.size(); i++) {
                LivingEntity next = chain.get(i);
                Vector3f np = centerOf(next);
                ArcTree jump = ArcGeometry.generateFractalArc(prev, np, ArcParams.chain().withBranchDensity(config.branchDensity()), random);
                renderer.spawnVolumetricArc(world, jump, theme, 0.06f, 4, true, true, phase + 0.15 * (i + 1));
                applyArcDamage(next, player, toLoc(world, prev), dmg * 0.72, -1);
                shockManager.applyShock(next, 28, theme);
                soundEngine.playChainZap(toLoc(world, np), i);
                prev = np;
            }
        }
    }

    /**
     * 连锁风暴模式：发射三股编织高压主电弧，随后逐 tick 级联引爆大范围闪电蛛网。
     */
    public void fireChainStorm(Player player, EquipmentSlot hand, TeslaRodAttributes attrs) {
        World world = player.getWorld();
        Vector3f origin = computeHandTip(player, hand);
        AimResult aim = findAimTarget(player, attrs.effectiveRange(config), true);
        ArcTheme theme = attrs.theme();
        double basePhase = random.nextDouble();

        // 三股编织等离子齐射
        ArcParams braided = ArcParams.snap().withBranchDensity(config.branchDensity() * 1.25);
        for (int i = 0; i < 3; i++) {
            float jitter = 0.65f + i * 0.25f;
            ArcParams p = new ArcParams(
                    braided.subdivisions(), jitter, 0.25f + i * 0.35f,
                    braided.primaryBranchCount(), braided.branchChance(), braided.subBranchChance(),
                    i == 0 ? 0.11f : 0.068f
            );
            ArcTree bolt = ArcGeometry.generateFractalArc(origin, aim.endPos(), p, random);
            renderer.spawnVolumetricArc(world, bolt, theme, p.baseThickness(), 6, true, i == 0, basePhase + i * 0.16);
        }

        Location impactLoc = toLoc(world, aim.endPos());
        shockManager.addScorchPoint(impactLoc, 45, theme);
        soundEngine.playSnapCrack(toLoc(world, origin));
        soundEngine.playChainZap(impactLoc, 0);

        double baseDmg = config.chainStormDamage() * attrs.damageMultiplier(config);
        int maxChains = attrs.effectiveMaxChains(config);

        List<LivingEntity> targets = new ArrayList<>();
        if (aim.target() != null) {
            applyArcDamage(aim.target(), player, toLoc(world, origin), baseDmg, -1);
            shockManager.applyShock(aim.target(), 50, theme);
            targets.addAll(resolveChainTargets(aim.target(), player, maxChains, config.chainJumpRange() * 1.25));
        } else {
            // 若命中空气/方块，也从落点搜索周边目标与导电体向外引爆闪电蛛网
            LivingEntity nearby = findClosestValidEntity(impactLoc, player, config.chainJumpRange());
            if (nearby != null) {
                targets.add(nearby);
                targets.addAll(resolveChainTargets(nearby, player, Math.max(0, maxChains - 1), config.chainJumpRange() * 1.25));
            }
        }

        // 逐 tick 级联爆发，形成震撼的闪电连锁推进感
        Vector3f firstAnchor = aim.target() != null ? centerOf(aim.target()) : aim.endPos();
        final UUID casterId = player.getUniqueId();
        final List<Vector3f> anchors = new ArrayList<>();
        anchors.add(firstAnchor);

        for (int i = 0; i < targets.size(); i++) {
            final int hopIndex = i;
            final LivingEntity target = targets.get(i);
            final Vector3f prevAnchor = anchors.getLast();
            final Vector3f nextAnchor = centerOf(target);
            anchors.add(nextAnchor);

            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!target.isValid() || target.isDead()) {
                    return;
                }
                Player caster = Bukkit.getPlayer(casterId);
                World w = target.getWorld();
                Vector3f currPos = centerOf(target);
                double p = basePhase + (hopIndex + 1) * 0.12;
                ArcTree jump = ArcGeometry.generateFractalArc(prevAnchor, currPos, ArcParams.chain().withBranchDensity(config.branchDensity() * 1.2), random);
                renderer.spawnVolumetricArc(w, jump, theme, 0.08f, 6, true, true, p);

                // 同时随机向周围导电方块拉出额外分叉
                Location metal = ConductiveBlockFinder.findNearestConductiveBlock(target.getLocation(), config.conductiveBlockSnapRadius(), null);
                if (metal != null) {
                    ArcTree groundArc = ArcGeometry.generateFractalArc(currPos, toVec3f(metal), ArcParams.corona(), random);
                    renderer.spawnVolumetricArc(w, groundArc, theme, 0.05f, 4, true, false, p + 0.1);
                }

                double hopDmg = baseDmg * Math.max(0.45, Math.pow(0.88, hopIndex));
                applyArcDamage(target, caster, toLoc(w, prevAnchor), hopDmg, -1);
                shockManager.applyShock(target, 45, theme);
                soundEngine.playChainZap(target.getLocation(), hopIndex + 1);
            }, hopIndex + 1L);
        }

        // 若没有足够实体，额外向周围导电方块/随机空间辐射出蜘蛛网状余弧
        if (targets.size() < 4) {
            int extras = 6 - targets.size();
            for (int i = 0; i < extras; i++) {
                Vector3f spokeEnd = new Vector3f(firstAnchor).fma(4.5f + random.nextFloat() * 5.5f, renderer.randomUnitVector());
                ArcTree spoke = ArcGeometry.generateFractalArc(firstAnchor, spokeEnd, ArcParams.nova().withBranchDensity(config.branchDensity()), random);
                renderer.spawnVolumetricArc(world, spoke, theme, 0.06f, 5, true, false, basePhase + i * 0.11);
            }
        }
    }

    /**
     * 特斯拉新星模式：8 tick 电磁约束环内爆蓄力后引爆 360° 球形特斯拉电牢。
     */
    public void fireTeslaNova(Player player, EquipmentSlot hand, TeslaRodAttributes attrs) {
        final UUID casterId = player.getUniqueId();
        final ArcTheme theme = attrs.theme();
        final int level = attrs.level();
        final double radius = 14.0 + level * 2.0;
        final double dmg = config.novaDamage() * attrs.damageMultiplier(config);

        soundEngine.playNovaCharge(player.getLocation());

        // 8 tick 蓄力
        for (int t = 0; t < 8; t++) {
            final int step = t;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                Player p = Bukkit.getPlayer(casterId);
                if (p == null || !p.isOnline()) {
                    return;
                }
                Vector3f center = computeHandTip(p, hand);
                renderer.renderNovaCharge(p.getWorld(), center, theme, step / 7.0, step);
            }, t);
        }

        // 第 8 tick 引爆 360° 球形特斯拉电牢
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player p = Bukkit.getPlayer(casterId);
            if (p == null || !p.isOnline()) {
                return;
            }
            World world = p.getWorld();
            Vector3f center = toVec3f(p.getLocation().add(0, 1.3, 0));
            Location centerLoc = toLoc(world, center);
            double phase = random.nextDouble();

            soundEngine.playNovaDetonate(centerLoc);
            if (config.enableColoredFlashes()) {
                TeslaArcRenderer.spawnParticle(world, Particle.FLASH, center.x, center.y, center.z, 1, 0, 0, 0, 0, theme.sampleFlashColor(phase));
            }
            renderer.renderImpactBurst(world, center, theme, 3.2f, 36, phase);
            renderer.renderImpactBurst(world, center, theme, 6.2f, 44, phase + 0.3);
            TeslaArcRenderer.spawnParticle(world, Particle.SONIC_BOOM, center.x, center.y, center.z, 1, 0, 0, 0, 0, null);

            // 打击范围内全部有效生物
            Collection<Entity> nearby = world.getNearbyEntities(centerLoc, radius, radius * 0.85, radius);
            int hitCount = 0;
            for (Entity entity : nearby) {
                if (entity instanceof LivingEntity living && isValidTarget(living, p)) {
                    hitCount++;
                    Vector3f targetPos = centerOf(living);
                    ArcTree bolt = ArcGeometry.generateFractalArc(center, targetPos, ArcParams.nova().withBranchDensity(config.branchDensity() * 1.25), random);
                    renderer.spawnVolumetricArc(world, bolt, theme, 0.095f, 7, true, true, phase + hitCount * 0.07);
                    applyArcDamage(living, p, centerLoc, dmg, -1);
                    shockManager.applyShock(living, 60, theme);
                }
            }

            // 无论有无生物，向 360° 球面辐射 18~28 条全尺寸狂暴放电（优先吸附导电方块）
            int ambientBolts = Math.clamp(18 + level * 2, 18, 28);
            ArcParams novaParams = ArcParams.nova().withBranchDensity(config.branchDensity());
            for (int i = 0; i < ambientBolts; i++) {
                Vector3f dir = renderer.randomUnitVector();
                float dist = (float) (radius * (0.55 + random.nextDouble() * 0.45));
                Vector3f end = new Vector3f(center).fma(dist, dir);
                Location endLoc = toLoc(world, end);
                RayTraceResult blockHit = world.rayTraceBlocks(centerLoc, new Vector(dir.x, dir.y, dir.z), dist, FluidCollisionMode.NEVER, true);
                if (blockHit != null) {
                    end = toVec3f(blockHit.getHitPosition().toLocation(world));
                    endLoc = toLoc(world, end);
                }
                Location metal = ConductiveBlockFinder.findNearestConductiveBlock(endLoc, 4.5, null);
                if (metal != null) {
                    end = toVec3f(metal);
                }
                ArcTree bolt = ArcGeometry.generateFractalArc(center, end, novaParams, random);
                renderer.spawnVolumetricArc(world, bolt, theme, 0.08f, 6, true, true, phase + (double) i / ambientBolts);
                shockManager.addScorchPoint(toLoc(world, end), 30, theme);
            }
        }, 8L);
    }

    /**
     * 超导过载模式：三螺旋编织超导主束 + 粗壮 3D 核心 + 20~35 条径向撕裂分叉 + 垂直激波环 + 终点等离子喷泉！
     */
    public void fireOverchargeBeam(Player player, EquipmentSlot hand, TeslaRodAttributes attrs) {
        World world = player.getWorld();
        Vector3f origin = computeHandTip(player, hand);
        double maxRange = attrs.effectiveRange(config) * 1.25;
        AimResult aim = findAimTarget(player, maxRange, false);
        Vector3f target = aim.endPos();
        Vector3f delta = new Vector3f(target).sub(origin);
        float beamLen = Math.max(1.0f, delta.length());
        Vector3f axis = new Vector3f(delta).div(beamLen);
        ArcTheme theme = attrs.theme();
        double phase = random.nextDouble();

        Location originLoc = toLoc(world, origin);
        Location targetLoc = toLoc(world, target);
        soundEngine.playOverchargeBeam(originLoc, targetLoc);

        // 1. 粗壮的中央超导主束
        ArcParams coreParams = ArcParams.overchargeCore().withBranchDensity(config.branchDensity() * 1.2);
        ArcTree central = ArcGeometry.generateFractalArc(origin, target, coreParams, random);
        renderer.spawnVolumetricArc(world, central, theme, coreParams.baseThickness(), 8, true, true, phase, 0.10f, 0.02f);

        // 2. 三股相互缠绕的螺旋等离子束
        float turns = Math.max(2.0f, beamLen / 6.5f);
        for (int s = 0; s < 3; s++) {
            ArcTree helix = ArcGeometry.generateHelixArc(
                    origin, target, s, 3,
                    0.82f, turns, (float) (phase * Math.PI * 2.0),
                    0.12f, random
            );
            renderer.spawnVolumetricArc(world, helix, theme, 0.072f, 7, true, false, phase + s * 0.33, 0.09f, 0.01f);
        }

        // 3. 沿轴线每 2.5 格生成垂直等离子激波环（可选 Sonic Boom）
        int ringCount = Math.max(2, (int) (beamLen / 2.5f));
        for (int i = 1; i <= ringCount; i++) {
            float d = (beamLen * i) / (ringCount + 0.5f);
            Vector3f ringCenter = new Vector3f(origin).fma(d, axis);
            float radius = 1.15f + (i % 2) * 0.55f;
            boolean sonic = config.enableSonicBoomOnOvercharge() && (i % 3 == 0);
            renderer.renderSonicPulseRing(world, ringCenter, axis, radius, theme, phase + i * 0.08, sonic);
        }

        // 4. 从光束躯干向四周撕裂出 20+ 条径向分叉电弧
        int radialCount = Math.clamp(20 + attrs.level() * 3, 20, 45);
        ArcParams sideParams = new ArcParams(3, 0.95f, 0.2f, 2, 0.40f, 0.30f, 0.058f);
        for (int i = 0; i < radialCount; i++) {
            float t = 0.08f + random.nextFloat() * 0.88f;
            Vector3f anchor = new Vector3f(origin).fma(t * beamLen, axis);
            Vector3f dir = renderer.randomUnitVector();
            float len = 3.0f + random.nextFloat() * 5.2f;
            Vector3f end = new Vector3f(anchor).fma(len, dir);
            Location metal = ConductiveBlockFinder.findNearestConductiveBlock(toLoc(world, anchor), 6.5, null);
            if (metal != null && random.nextFloat() < 0.45f) {
                end = toVec3f(metal);
            }
            ArcTree sideArc = ArcGeometry.generateFractalArc(anchor, end, sideParams, random);
            renderer.spawnVolumetricArc(world, sideArc, theme, sideParams.baseThickness(), 6, i % 2 == 0, false, phase + (double) i / radialCount);
        }

        // 5. 终点等离子喷泉与三重爆环
        renderer.renderImpactBurst(world, target, theme, 2.2f, 32, phase);
        renderer.renderImpactBurst(world, target, theme, 4.4f, 40, phase + 0.25);
        TeslaArcRenderer.spawnParticle(world, Particle.END_ROD, target.x, target.y + 0.3, target.z, 26, 0.65, 1.15, 0.65, 0.32, null);
        TeslaArcRenderer.spawnParticle(world, Particle.SOUL_FIRE_FLAME, target.x, target.y + 0.2, target.z, 28, 0.8, 0.8, 0.8, 0.22, null);
        shockManager.addScorchPoint(targetLoc, 65, theme);

        // 6. 沿光束圆柱区域 + 终点爆炸球体造成高额雷击伤害
        double dmg = config.overchargeDamage() * attrs.damageMultiplier(config);
        Set<UUID> damaged = new HashSet<>();
        double cylinderRadiusSq = 2.6 * 2.6;

        for (LivingEntity living : world.getLivingEntities()) {
            if (!isValidTarget(living, player)) {
                continue;
            }
            Vector3f pos = centerOf(living);
            Vector3f ap = new Vector3f(pos).sub(origin);
            float proj = ap.dot(axis);
            boolean hitBeam = false;
            if (proj >= -0.5f && proj <= beamLen + 0.8f) {
                Vector3f closest = new Vector3f(origin).fma(Math.clamp(proj, 0f, beamLen), axis);
                if (closest.distanceSquared(pos) <= cylinderRadiusSq) {
                    hitBeam = true;
                }
            }
            boolean hitSplash = pos.distanceSquared(target) <= 6.2 * 6.2;
            if ((hitBeam || hitSplash) && damaged.add(living.getUniqueId())) {
                applyArcDamage(living, player, originLoc, hitBeam ? dmg : dmg * 0.72, -1);
                shockManager.applyShock(living, 70, theme);
            }
        }
    }

    public boolean isValidTarget(LivingEntity entity, @Nullable Player caster) {
        if (!entity.isValid() || entity.isDead()) {
            return false;
        }
        if (entity instanceof ArmorStand || entity instanceof Display) {
            return false;
        }
        if (caster != null && entity.getUniqueId().equals(caster.getUniqueId())) {
            return false;
        }
        if (entity instanceof Player targetPlayer) {
            if (targetPlayer.getGameMode() == GameMode.CREATIVE || targetPlayer.getGameMode() == GameMode.SPECTATOR) {
                return false;
            }
            if (caster != null && !config.damagePvp()) {
                return false;
            }
        }
        if (!config.damageHurtTamedPets() && entity instanceof Tameable tameable && tameable.isTamed()) {
            return false;
        }
        return true;
    }

    public void applyArcDamage(
            LivingEntity target,
            @Nullable Player caster,
            Location damageOrigin,
            double amount,
            int customNoDamageTicks
    ) {
        if (!config.damageEnabled() || amount <= 0.0) {
            return;
        }
        if (!isValidTarget(target, caster)) {
            return;
        }
        DamageSource.Builder builder = DamageSource.builder(DamageType.LIGHTNING_BOLT)
                .withDamageLocation(damageOrigin);
        if (caster != null) {
            builder.withCausingEntity(caster).withDirectEntity(caster);
        }
        target.damage(amount, builder.build());
        if (customNoDamageTicks >= 0 && target.isValid()) {
            target.setNoDamageTicks(customNoDamageTicks);
        }
    }

    private AimResult findAimTarget(Player player, double maxRange, boolean allowConductiveSnap) {
        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();

        RayTraceResult blockHit = world.rayTraceBlocks(eye, dir, maxRange, FluidCollisionMode.SOURCE_ONLY, true);
        double limitDist = blockHit != null ? blockHit.getHitPosition().distance(eye.toVector()) : maxRange;
        Location fallbackEnd = blockHit != null
                ? blockHit.getHitPosition().toLocation(world)
                : eye.clone().add(dir.clone().multiply(maxRange));

        // 宽松瞄准锥索敌，确保电弧命中手感极其跟手
        LivingEntity bestTarget = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity entity : world.getNearbyEntities(eye.clone().add(dir.clone().multiply(limitDist * 0.5)), limitDist * 0.6 + 2.0, limitDist * 0.6 + 2.0, limitDist * 0.6 + 2.0)) {
            if (!(entity instanceof LivingEntity living) || !isValidTarget(living, player)) {
                continue;
            }
            Vector toEnt = living.getBoundingBox().getCenter().subtract(eye.toVector());
            double along = toEnt.dot(dir);
            if (along < 0.8 || along > limitDist + 0.6) {
                continue;
            }
            Vector perp = toEnt.clone().subtract(dir.clone().multiply(along));
            double distToRay = perp.length();
            double allowedRadius = Math.max(1.25, 0.85 + along * 0.085);
            if (distToRay <= allowedRadius) {
                double score = distToRay * 3.0 + along * 0.25;
                if (score < bestScore) {
                    bestScore = score;
                    bestTarget = living;
                }
            }
        }

        if (bestTarget != null) {
            return new AimResult(centerOf(bestTarget), bestTarget, false);
        }

        if (allowConductiveSnap && config.conductiveBlockSnapRadius() > 0.0) {
            Location metal = ConductiveBlockFinder.findNearestConductiveBlock(fallbackEnd, config.conductiveBlockSnapRadius(), null);
            if (metal != null) {
                return new AimResult(toVec3f(metal), null, true);
            }
        }

        return new AimResult(toVec3f(fallbackEnd), null, false);
    }

    private List<LivingEntity> resolveChainTargets(LivingEntity primary, @Nullable Player caster, int maxChains, double jumpRange) {
        List<LivingEntity> result = new ArrayList<>();
        if (maxChains <= 0) {
            return result;
        }
        Set<UUID> visited = new HashSet<>();
        visited.add(primary.getUniqueId());
        if (caster != null) {
            visited.add(caster.getUniqueId());
        }

        LivingEntity current = primary;
        for (int i = 0; i < maxChains; i++) {
            Location currLoc = current.getLocation();
            LivingEntity next = currLoc.getWorld().getNearbyEntities(currLoc, jumpRange, jumpRange, jumpRange).stream()
                    .filter(LivingEntity.class::isInstance)
                    .map(LivingEntity.class::cast)
                    .filter(e -> !visited.contains(e.getUniqueId()))
                    .filter(e -> isValidTarget(e, caster))
                    .min(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(currLoc)))
                    .orElse(null);
            if (next == null) {
                break;
            }
            visited.add(next.getUniqueId());
            result.add(next);
            current = next;
        }
        return result;
    }

    private @Nullable LivingEntity findClosestValidEntity(Location center, @Nullable Player caster, double range) {
        World world = center.getWorld();
        if (world == null) {
            return null;
        }
        return world.getNearbyEntities(center, range, range, range).stream()
                .filter(LivingEntity.class::isInstance)
                .map(LivingEntity.class::cast)
                .filter(e -> isValidTarget(e, caster))
                .min(Comparator.comparingDouble(e -> e.getLocation().distanceSquared(center)))
                .orElse(null);
    }

    public static Vector3f centerOf(LivingEntity entity) {
        Vector c = entity.getBoundingBox().getCenter();
        return new Vector3f((float) c.getX(), (float) c.getY(), (float) c.getZ());
    }

    public static Vector3f toVec3f(Location loc) {
        return new Vector3f((float) loc.getX(), (float) loc.getY(), (float) loc.getZ());
    }

    public static Location toLoc(World world, Vector3f vec) {
        return new Location(world, vec.x, vec.y, vec.z);
    }
}
