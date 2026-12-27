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
import org.bukkit.util.BoundingBox;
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
 * 负责计算发射尖端、索敌与导电吸附、连锁传导及全部 5 种放电模式（含 AABB 查询与档位节流优化）。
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

    public void tickContinuousStream(Player player, EquipmentSlot hand, TeslaRodAttributes attrs, long tick) {
        int interval = config.streamIntervalTicks();
        if (interval > 1 && tick % interval != 0) {
            return;
        }

        World world = player.getWorld();
        Vector3f origin = computeHandTip(player, hand);
        double maxRange = attrs.effectiveRange(config);
        boolean allowMetalSnap = (tick % 4 == 0);
        AimResult aim = findAimTarget(player, maxRange, allowMetalSnap);
        Vector3f target = aim.endPos();
        ArcTheme theme = attrs.theme();
        double phase = (tick % 36) / 36.0;
        int subCap = config.subdivisionCap();

        StreamState state = streamStates.computeIfAbsent(player.getUniqueId(), k -> new StreamState());
        boolean regen = state.lastTree == null
                || (tick - state.lastRegenTick) >= Math.max(2, interval)
                || state.lastTree.target().distanceSquared(target) > 1.0f;

        if (regen) {
            ArcParams mainParams = ArcParams.stream()
                    .withBranchDensity(config.branchDensity())
                    .withSubdivisionCap(subCap);
            ArcTree mainTree = ArcGeometry.generateFractalArc(origin, target, mainParams, random);
            state.lastTree = mainTree;
            state.lastRegenTick = tick;

            renderer.spawnVolumetricArc(world, mainTree, theme, mainParams.baseThickness(), 3, true, true, phase, 0.16f, 0.08f);

            int filamentCount = config.displaySheathEnabled() ? 2 : 1;
            ArcParams filamentParams = new ArcParams(3, 0.92f, 0.52f, 1, 0.25f, 0.0f, 0.042f);
            for (int f = 0; f < filamentCount; f++) {
                ArcTree filament = ArcGeometry.generateFractalArc(origin, target, filamentParams, random);
                renderer.spawnVolumetricArc(world, filament, theme, filamentParams.baseThickness(), 2, false, false, phase + (f + 1) * 0.22);
            }
        } else {
            state.lastTree = ArcGeometry.perturbArc(state.lastTree, 0.16f, 0.06f, random);
            renderer.spawnVolumetricArc(world, state.lastTree, theme, 0.065f, 2, false, false, phase);
        }

        if (tick % 4 == 0) {
            Location impactLoc = toLoc(world, target);
            shockManager.addScorchPoint(impactLoc, 20, theme);

            if (aim.target() != null) {
                double dmg = config.continuousDamagePerHit() * attrs.damageMultiplier(config);
                applyArcDamage(aim.target(), player, toLoc(world, origin), dmg, 2);
                shockManager.applyShock(aim.target(), 22, theme);

                int maxChains = Math.max(2, attrs.effectiveMaxChains(config) / 2);
                List<LivingEntity> chain = resolveChainTargets(aim.target(), player, maxChains, config.chainJumpRange());
                Vector3f prev = centerOf(aim.target());
                ArcParams chainParams = ArcParams.chain()
                        .withBranchDensity(config.branchDensity() * 0.7)
                        .withSubdivisionCap(subCap);
                for (int i = 0; i < chain.size(); i++) {
                    LivingEntity next = chain.get(i);
                    Vector3f nextPos = centerOf(next);
                    ArcTree chainTree = ArcGeometry.generateFractalArc(prev, nextPos, chainParams, random);
                    renderer.spawnVolumetricArc(world, chainTree, theme, 0.052f, 3, i == 0, true, phase + i * 0.18);
                    applyArcDamage(next, player, toLoc(world, prev), dmg * 0.75, 2);
                    shockManager.applyShock(next, 18, theme);
                    prev = nextPos;
                }
            }
        }

        soundEngine.playContinuousHum(toLoc(world, origin), toLoc(world, target), tick);
    }

    public void fireQuickSnap(Player player, EquipmentSlot hand, TeslaRodAttributes attrs) {
        World world = player.getWorld();
        Vector3f origin = computeHandTip(player, hand);
        AimResult aim = findAimTarget(player, attrs.effectiveRange(config), true);
        ArcTheme theme = attrs.theme();
        double phase = random.nextDouble();
        int subCap = config.subdivisionCap();

        ArcParams params = ArcParams.snap()
                .withBranchDensity(config.branchDensity() * 1.1)
                .withSubdivisionCap(subCap);
        ArcTree main = ArcGeometry.generateFractalArc(origin, aim.endPos(), params, random);
        renderer.spawnVolumetricArc(world, main, theme, params.baseThickness(), 4, true, true, phase);

        ArcParams auxParams = new ArcParams(3, 1.05f, 0.45f, 1, 0.30f, 0.20f, 0.048f);
        ArcTree aux = ArcGeometry.generateFractalArc(origin, aim.endPos(), auxParams, random);
        renderer.spawnVolumetricArc(world, aux, theme, 0.048f, 3, false, false, phase + 0.18);

        Location impactLoc = toLoc(world, aim.endPos());
        shockManager.addScorchPoint(impactLoc, 28, theme);
        soundEngine.playSnapCrack(impactLoc);

        if (aim.target() != null) {
            double dmg = config.snapDamage() * attrs.damageMultiplier(config);
            applyArcDamage(aim.target(), player, toLoc(world, origin), dmg, -1);
            shockManager.applyShock(aim.target(), 30, theme);

            int hops = 1 + attrs.level() / 2;
            List<LivingEntity> chain = resolveChainTargets(aim.target(), player, hops, config.chainJumpRange());
            Vector3f prev = centerOf(aim.target());
            ArcParams chainParams = ArcParams.chain()
                    .withBranchDensity(config.branchDensity())
                    .withSubdivisionCap(subCap);
            for (int i = 0; i < chain.size(); i++) {
                LivingEntity next = chain.get(i);
                Vector3f np = centerOf(next);
                ArcTree jump = ArcGeometry.generateFractalArc(prev, np, chainParams, random);
                renderer.spawnVolumetricArc(world, jump, theme, 0.06f, 4, true, true, phase + 0.15 * (i + 1));
                applyArcDamage(next, player, toLoc(world, prev), dmg * 0.72, -1);
                shockManager.applyShock(next, 24, theme);
                soundEngine.playChainZap(toLoc(world, np), i);
                prev = np;
            }
        }
    }

    public void fireChainStorm(Player player, EquipmentSlot hand, TeslaRodAttributes attrs) {
        World world = player.getWorld();
        Vector3f origin = computeHandTip(player, hand);
        AimResult aim = findAimTarget(player, attrs.effectiveRange(config), true);
        ArcTheme theme = attrs.theme();
        double basePhase = random.nextDouble();
        int subCap = config.subdivisionCap();

        int braidedCount = config.displaySheathEnabled() ? 3 : 2;
        ArcParams braided = ArcParams.snap()
                .withBranchDensity(config.branchDensity() * 1.15)
                .withSubdivisionCap(subCap);
        for (int i = 0; i < braidedCount; i++) {
            float jitter = 0.65f + i * 0.25f;
            ArcParams p = new ArcParams(
                    braided.subdivisions(), jitter, 0.25f + i * 0.35f,
                    braided.primaryBranchCount(), braided.branchChance(), braided.subBranchChance(),
                    i == 0 ? 0.11f : 0.068f
            );
            ArcTree bolt = ArcGeometry.generateFractalArc(origin, aim.endPos(), p, random);
            renderer.spawnVolumetricArc(world, bolt, theme, p.baseThickness(), 5, i == 0 || config.displayOnForks(), i == 0, basePhase + i * 0.16);
        }

        Location impactLoc = toLoc(world, aim.endPos());
        shockManager.addScorchPoint(impactLoc, 36, theme);
        soundEngine.playSnapCrack(toLoc(world, origin));
        soundEngine.playChainZap(impactLoc, 0);

        double baseDmg = config.chainStormDamage() * attrs.damageMultiplier(config);
        int maxChains = attrs.effectiveMaxChains(config);

        List<LivingEntity> targets = new ArrayList<>();
        if (aim.target() != null) {
            applyArcDamage(aim.target(), player, toLoc(world, origin), baseDmg, -1);
            shockManager.applyShock(aim.target(), 40, theme);
            targets.addAll(resolveChainTargets(aim.target(), player, maxChains, config.chainJumpRange() * 1.25));
        } else {
            LivingEntity nearby = findClosestValidEntity(impactLoc, player, config.chainJumpRange());
            if (nearby != null) {
                targets.add(nearby);
                targets.addAll(resolveChainTargets(nearby, player, Math.max(0, maxChains - 1), config.chainJumpRange() * 1.25));
            }
        }

        Vector3f firstAnchor = aim.target() != null ? centerOf(aim.target()) : aim.endPos();
        final UUID casterId = player.getUniqueId();
        final List<Vector3f> anchors = new ArrayList<>();
        anchors.add(firstAnchor);

        ArcParams jumpParams = ArcParams.chain()
                .withBranchDensity(config.branchDensity())
                .withSubdivisionCap(subCap);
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
                ArcTree jump = ArcGeometry.generateFractalArc(prevAnchor, currPos, jumpParams, random);
                renderer.spawnVolumetricArc(w, jump, theme, 0.08f, 5, true, true, p);

                if (config.conductiveBlockSnapRadius() > 0.0) {
                    Location metal = ConductiveBlockFinder.findNearestConductiveBlock(target.getLocation(), Math.min(4.5, config.conductiveBlockSnapRadius()), null);
                    if (metal != null) {
                        ArcTree groundArc = ArcGeometry.generateFractalArc(currPos, toVec3f(metal), ArcParams.corona(), random);
                        renderer.spawnVolumetricArc(w, groundArc, theme, 0.05f, 3, false, false, p + 0.1);
                    }
                }

                double hopDmg = baseDmg * Math.max(0.45, Math.pow(0.88, hopIndex));
                applyArcDamage(target, caster, toLoc(w, prevAnchor), hopDmg, -1);
                shockManager.applyShock(target, 36, theme);
                soundEngine.playChainZap(target.getLocation(), hopIndex + 1);
            }, hopIndex + 1L);
        }

        if (targets.size() < 4) {
            int extras = Math.min(4, 6 - targets.size());
            ArcParams spokeParams = ArcParams.nova()
                    .withBranchDensity(config.branchDensity())
                    .withSubdivisionCap(Math.min(subCap, 3));
            for (int i = 0; i < extras; i++) {
                Vector3f spokeEnd = new Vector3f(firstAnchor).fma(4.5f + random.nextFloat() * 5.0f, renderer.randomUnitVector());
                ArcTree spoke = ArcGeometry.generateFractalArc(firstAnchor, spokeEnd, spokeParams, random);
                renderer.spawnVolumetricArc(world, spoke, theme, 0.06f, 4, false, false, basePhase + i * 0.11);
            }
        }
    }

    public void fireTeslaNova(Player player, EquipmentSlot hand, TeslaRodAttributes attrs) {
        final UUID casterId = player.getUniqueId();
        final ArcTheme theme = attrs.theme();
        final int level = attrs.level();
        final double radius = 14.0 + level * 2.0;
        final double dmg = config.novaDamage() * attrs.damageMultiplier(config);
        final int subCap = config.subdivisionCap();

        soundEngine.playNovaCharge(player.getLocation());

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

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            Player p = Bukkit.getPlayer(casterId);
            if (p == null || !p.isOnline()) {
                return;
            }
            World world = p.getWorld();
            Vector3f center = toVec3f(p.getLocation().add(0, 1.3, 0));
            Location centerLoc = toLoc(world, center);
            double phase = random.nextDouble();
            List<Player> receivers = renderer.collectReceivers(world, center.x, center.y, center.z);

            soundEngine.playNovaDetonate(centerLoc);
            if (config.enableColoredFlashes()) {
                renderer.spawnParticle(world, receivers, Particle.FLASH, center.x, center.y, center.z, 1, 0, 0, 0, 0, theme.sampleFlashColor(phase), true);
            }
            renderer.renderImpactBurst(world, receivers, center, theme, 3.2f, 24, phase);
            renderer.renderImpactBurst(world, receivers, center, theme, 6.2f, 28, phase + 0.3);
            renderer.spawnParticle(world, receivers, Particle.SONIC_BOOM, center.x, center.y, center.z, 1, 0, 0, 0, 0, null, true);

            Collection<Entity> nearby = world.getNearbyEntities(centerLoc, radius, radius * 0.85, radius);
            int hitCount = 0;
            ArcParams hitParams = ArcParams.nova()
                    .withBranchDensity(config.branchDensity() * 1.1)
                    .withSubdivisionCap(subCap);
            for (Entity entity : nearby) {
                if (entity instanceof LivingEntity living && isValidTarget(living, p)) {
                    hitCount++;
                    Vector3f targetPos = centerOf(living);
                    ArcTree bolt = ArcGeometry.generateFractalArc(center, targetPos, hitParams, random);
                    renderer.spawnVolumetricArc(world, bolt, theme, 0.095f, 6, true, true, phase + hitCount * 0.07);
                    applyArcDamage(living, p, centerLoc, dmg, -1);
                    shockManager.applyShock(living, 48, theme);
                }
            }

            int ambientBolts = config.novaAmbientBolts() + Math.min(6, level);
            ArcParams novaParams = ArcParams.nova()
                    .withBranchDensity(config.branchDensity())
                    .withSubdivisionCap(Math.min(subCap, 4));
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
                if (i % 2 == 0 && config.conductiveBlockSnapRadius() > 0.0) {
                    Location metal = ConductiveBlockFinder.findNearestConductiveBlock(endLoc, 3.0, null);
                    if (metal != null) {
                        end = toVec3f(metal);
                    }
                }
                ArcTree bolt = ArcGeometry.generateFractalArc(center, end, novaParams, random);
                renderer.spawnVolumetricArc(world, bolt, theme, 0.08f, 5, config.displayOnForks(), i % 2 == 0, phase + (double) i / ambientBolts);
                if (i % 3 == 0) {
                    shockManager.addScorchPoint(toLoc(world, end), 24, theme);
                }
            }
        }, 8L);
    }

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
        int subCap = config.subdivisionCap();

        Location originLoc = toLoc(world, origin);
        Location targetLoc = toLoc(world, target);
        soundEngine.playOverchargeBeam(originLoc, targetLoc);

        // 1. 中央超导主束（保留 3D BlockDisplay 主光柱）
        ArcParams coreParams = ArcParams.overchargeCore()
                .withBranchDensity(config.branchDensity())
                .withSubdivisionCap(subCap);
        ArcTree central = ArcGeometry.generateFractalArc(origin, target, coreParams, random);
        renderer.spawnVolumetricArc(world, central, theme, coreParams.baseThickness(), 7, true, true, phase, 0.10f, 0.02f);

        // 2. 三股螺旋等离子束（低/中档位纯粒子，高档位带 Display）
        float turns = Math.max(2.0f, beamLen / 6.5f);
        for (int s = 0; s < 3; s++) {
            ArcTree helix = ArcGeometry.generateHelixArc(
                    origin, target, s, 3,
                    0.82f, turns, (float) (phase * Math.PI * 2.0),
                    0.12f, random
            );
            renderer.spawnVolumetricArc(world, helix, theme, 0.072f, 6, config.displayOnForks(), false, phase + s * 0.33, 0.09f, 0.01f);
        }

        // 3. 沿轴线垂直等离子激波环
        float ringSpacing = config.displaySheathEnabled() ? 2.8f : 4.2f;
        int ringCount = Math.max(2, (int) (beamLen / ringSpacing));
        for (int i = 1; i <= ringCount; i++) {
            float d = (beamLen * i) / (ringCount + 0.5f);
            Vector3f ringCenter = new Vector3f(origin).fma(d, axis);
            float radius = 1.15f + (i % 2) * 0.55f;
            boolean sonic = config.enableSonicBoomOnOvercharge() && (i % 3 == 0);
            renderer.renderSonicPulseRing(world, ringCenter, axis, radius, theme, phase + i * 0.08, sonic);
        }

        // 4. 径向撕裂分叉（粒子渲染，不再逐条扫描方块）
        int radialCount = config.overchargeRadialBolts() + Math.min(8, attrs.level());
        ArcParams sideParams = new ArcParams(Math.min(3, subCap), 0.95f, 0.2f, 1, 0.35f, 0.25f, 0.058f);
        for (int i = 0; i < radialCount; i++) {
            float t = 0.08f + random.nextFloat() * 0.88f;
            Vector3f anchor = new Vector3f(origin).fma(t * beamLen, axis);
            Vector3f dir = renderer.randomUnitVector();
            float len = 3.0f + random.nextFloat() * 4.8f;
            Vector3f end = new Vector3f(anchor).fma(len, dir);
            ArcTree sideArc = ArcGeometry.generateFractalArc(anchor, end, sideParams, random);
            renderer.spawnVolumetricArc(world, sideArc, theme, sideParams.baseThickness(), 5, false, false, phase + (double) i / radialCount);
        }

        // 5. 终点等离子喷泉
        List<Player> targetReceivers = renderer.collectReceivers(world, target.x, target.y, target.z);
        renderer.renderImpactBurst(world, targetReceivers, target, theme, 2.2f, 22, phase);
        renderer.renderImpactBurst(world, targetReceivers, target, theme, 4.4f, 26, phase + 0.25);
        renderer.spawnParticle(world, targetReceivers, Particle.END_ROD, target.x, target.y + 0.3, target.z, 14, 0.65, 1.15, 0.65, 0.32, null, false);
        renderer.spawnParticle(world, targetReceivers, Particle.SOUL_FIRE_FLAME, target.x, target.y + 0.2, target.z, 14, 0.8, 0.8, 0.8, 0.22, null, false);
        shockManager.addScorchPoint(targetLoc, 48, theme);

        // 6. 使用紧凑 AABB 替代全图 getLivingEntities() 遍历！
        double dmg = config.overchargeDamage() * attrs.damageMultiplier(config);
        Set<UUID> damaged = new HashSet<>();
        double cylinderRadiusSq = 2.6 * 2.6;
        BoundingBox beamBox = BoundingBox.of(
                new Vector(origin.x, origin.y, origin.z),
                new Vector(target.x, target.y, target.z)
        ).expand(6.5);

        for (Entity entity : world.getNearbyEntities(beamBox, e -> e instanceof LivingEntity)) {
            LivingEntity living = (LivingEntity) entity;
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
                shockManager.applyShock(living, 54, theme);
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
