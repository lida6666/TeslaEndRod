package io.github.lida6666.teslaendrod.visual;

import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.math.ArcGeometry;
import io.github.lida6666.teslaendrod.math.ArcGeometry.ArcParams;
import io.github.lida6666.teslaendrod.math.ArcGeometry.ArcTree;
import io.github.lida6666.teslaendrod.math.ArcGeometry.Segment;
import io.github.lida6666.teslaendrod.model.ArcTheme;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * 多层特斯拉电弧渲染引擎：
 * <ol>
 *     <li>3D 体积 {@code BlockDisplay} 等离子核心 + 半透明外鞘（带缩细插值动画）</li>
 *     <li>致密高亮核心粒子（{@link Particle#DUST}）</li>
 *     <li>电离冷却过渡电晕（{@link Particle#DUST_COLOR_TRANSITION}）</li>
 *     <li>拐点与端点溅射火花（{@link Particle#ELECTRIC_SPARK}）</li>
 *     <li>游离等离子微光（{@link Particle#END_ROD}）</li>
 *     <li>Paper 26.x 原生高帧率流光拖尾（{@link Particle#TRAIL}）</li>
 *     <li>主题染色高压爆闪（{@link Particle#FLASH}）</li>
 * </ol>
 */
public final class TeslaArcRenderer {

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

        ActiveArc(
                World world,
                ArcTree tree,
                ArcTheme theme,
                int lifeTicks,
                double phaseOffset,
                float morphAmplitude,
                float thermalRiseY,
                boolean trailEnabled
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
        }
    }

    private final PluginConfig config;
    private final DisplayEntityManager displayManager;
    private final List<ActiveArc> activeArcs = new ArrayList<>();
    private final Random random = new Random();

    public TeslaArcRenderer(PluginConfig config, DisplayEntityManager displayManager) {
        this.config = config;
        this.displayManager = displayManager;
    }

    public int activeArcCount() {
        return activeArcs.size();
    }

    public void clearAll() {
        activeArcs.clear();
    }

    /**
     * 立即渲染一条完整的体积 + 六层粒子特斯拉电弧，并在后续 tick 中作为扭动余晖继续演化。
     */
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
        spawnVolumetricArc(world, tree, theme, baseThickness, lifeTicks, withBlockDisplays, withImpactBurst, phaseOffset, 0.14f, 0.06f);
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
        if (tree.segments().isEmpty()) {
            return;
        }

        // 1. 3D 体积 BlockDisplay 层
        if (config.enableBlockDisplayBeams() && withBlockDisplays) {
            BlockData coreData = theme.coreBlock().createBlockData();
            int coreTtl = Math.max(2, lifeTicks - 1);
            int sheathTtl = Math.max(2, lifeTicks);
            int forkTtl = Math.max(2, lifeTicks - 2);

            for (Segment seg : tree.segments()) {
                double p = phaseOffset + seg.progressT() * 0.75;
                if (seg.generation() == 0) {
                    Color glow = theme.sampleGlowColor(p);
                    float thickness = baseThickness * seg.thicknessScale();
                    displayManager.spawnBeamSegment(
                            world, seg.start(), seg.end(),
                            thickness, coreData, true, glow, coreTtl, true
                    );
                    BlockData sheathData = theme.sampleSheathBlock(p).createBlockData();
                    displayManager.spawnBeamSegment(
                            world, seg.start(), seg.end(),
                            thickness * 2.45f, sheathData, false, null, sheathTtl, true
                    );
                } else if (seg.generation() == 1) {
                    Color glow = theme.sampleGlowColor(p);
                    displayManager.spawnBeamSegment(
                            world, seg.start(), seg.end(),
                            baseThickness * 0.52f, coreData, true, glow, forkTtl, true
                    );
                }
            }
        }

        // 2. 首帧满强度六层粒子栈
        renderParticleLayers(world, tree, theme, 1.0f, phaseOffset, true);

        // 3. 高压爆闪（Paper 26.x 的 Particle.FLASH 必须传入非 null 的 Color 数据）
        if (config.enableColoredFlashes()) {
            Color originFlash = theme.sampleFlashColor(phaseOffset);
            Color targetFlash = theme.sampleFlashColor(phaseOffset + 0.35);
            Vector3f o = tree.origin();
            Vector3f t = tree.target();
            spawnParticle(world, Particle.FLASH, o.x, o.y, o.z, 1, 0, 0, 0, 0, originFlash);
            if (withImpactBurst) {
                spawnParticle(world, Particle.FLASH, t.x, t.y, t.z, 1, 0, 0, 0, 0, targetFlash);
            }
        }

        // 4. 端点等离子冲击波环与迸裂火花
        if (withImpactBurst) {
            renderImpactBurst(world, tree.target(), theme, 1.35f, 26, phaseOffset);
        }

        // 5. 注册多 tick 扭动上升余晖
        if (lifeTicks > 1) {
            activeArcs.add(new ActiveArc(
                    world, tree, theme, lifeTicks - 1, phaseOffset + 0.08,
                    morphAmplitude, thermalRiseY, config.enableTrailStreamers()
            ));
        }
    }

    /**
     * 每 tick 演化并重绘活跃余晖电弧（雅各布天梯微颤 + 热上升 + 颜色冷却）。
     */
    public void tick(long currentTick) {
        double timeShift = (currentTick % 40) / 40.0;
        Iterator<ActiveArc> it = activeArcs.iterator();
        while (it.hasNext()) {
            ActiveArc arc = it.next();
            if (arc.remainingTicks <= 0) {
                it.remove();
                continue;
            }
            arc.tree = ArcGeometry.perturbArc(arc.tree, arc.morphAmplitude, arc.thermalRiseY, random);
            float intensity = (float) arc.remainingTicks / arc.totalLifeTicks;
            renderParticleLayers(arc.world, arc.tree, arc.theme, intensity, arc.phaseOffset + timeShift, arc.trailEnabled);
            arc.remainingTicks--;
        }
    }

    /**
     * 渲染六层粒子堆栈。
     */
    private void renderParticleLayers(
            World world,
            ArcTree tree,
            ArcTheme theme,
            float intensity,
            double phaseOffset,
            boolean includeTrails
    ) {
        double baseStep = config.particleStep();
        // 余晖衰减阶段适当拉大步长，保留极高视觉辨识度与流畅度
        double step = intensity >= 0.99f ? baseStep : baseStep * (1.0 + (1.0 - intensity) * 1.15);

        for (Segment seg : tree.segments()) {
            Vector3f a = seg.start();
            Vector3f b = seg.end();
            float len = a.distance(b);
            if (len < 1e-4f) {
                continue;
            }
            int gen = seg.generation();
            double localStep = gen == 0 ? step : (gen == 1 ? step * 1.35 : step * 1.85);
            int samples = Math.max(1, (int) Math.ceil(len / localStep));

            double p = phaseOffset + seg.progressT() * 0.75;
            Color mid = theme.sampleMidColor(p);
            Color outer = theme.sampleOuterColor(p);

            float coreSize = switch (gen) {
                case 0 -> 0.75f * (0.55f + 0.45f * intensity);
                case 1 -> 0.50f * (0.55f + 0.45f * intensity);
                default -> 0.35f * (0.55f + 0.45f * intensity);
            };
            float coronaSize = switch (gen) {
                case 0 -> 1.25f * (0.5f + 0.5f * intensity);
                case 1 -> 0.85f * (0.5f + 0.5f * intensity);
                default -> 0.55f * (0.5f + 0.5f * intensity);
            };

            Particle.DustOptions coreOpt = new Particle.DustOptions(theme.coreColor(), Math.clamp(coreSize, 0.1f, 4.0f));
            Particle.DustTransition coronaOpt = new Particle.DustTransition(mid, outer, Math.clamp(coronaSize, 0.1f, 4.0f));

            float dx = (b.x - a.x) / samples;
            float dy = (b.y - a.y) / samples;
            float dz = (b.z - a.z) / samples;

            for (int i = 0; i <= samples; i++) {
                double x = a.x + dx * i;
                double y = a.y + dy * i;
                double z = a.z + dz * i;

                // 第 1 层：致密炽白核心
                spawnParticle(world, Particle.DUST, x, y, z, 1, 0, 0, 0, 0, coreOpt);

                // 第 2 层：电离冷却外电晕
                if (gen <= 1 || i % 2 == 0) {
                    double j = gen == 0 ? 0.06 : 0.04;
                    spawnParticle(world, Particle.DUST_COLOR_TRANSITION, x, y, z, 1, j, j, j, 0, coronaOpt);
                }
            }

            // 第 3 & 4 层：拐点火花与游离等离子微光
            if (intensity >= 0.45f) {
                int sparkCount = gen == 0 ? (intensity >= 0.99f ? 3 : 1) : 1;
                spawnParticle(world, Particle.ELECTRIC_SPARK, b.x, b.y, b.z, sparkCount, 0.08, 0.08, 0.08, 0.14, null);
                if (gen == 0 && (intensity >= 0.99f || random.nextFloat() < 0.45f)) {
                    spawnParticle(world, Particle.END_ROD, b.x, b.y, b.z, 1, 0.06, 0.06, 0.06, 0.03, null);
                }
            }
        }

        // 端点额外高密度火花爆发
        if (intensity >= 0.99f) {
            Vector3f o = tree.origin();
            Vector3f t = tree.target();
            spawnParticle(world, Particle.ELECTRIC_SPARK, o.x, o.y, o.z, 10, 0.12, 0.12, 0.12, 0.25, null);
            spawnParticle(world, Particle.ELECTRIC_SPARK, t.x, t.y, t.z, 14, 0.16, 0.16, 0.16, 0.35, null);
        }

        // 第 5 层：Paper 26.x 原生 Particle.TRAIL 高帧率流光拖尾
        if (includeTrails && config.enableTrailStreamers() && tree.primaryPath().size() >= 4) {
            List<Vector3f> path = tree.primaryPath();
            for (int i = 0; i < path.size() - 3; i += 2) {
                Vector3f curr = path.get(i);
                Vector3f next = path.get(Math.min(path.size() - 1, i + 3));
                double p = phaseOffset + ((double) i / path.size()) * 0.75;
                Location targetLoc = new Location(world, next.x, next.y, next.z);
                Particle.Trail trail = new Particle.Trail(targetLoc, theme.sampleMidColor(p), 5);
                spawnParticle(world, Particle.TRAIL, curr.x, curr.y, curr.z, 1, 0.03, 0.03, 0.03, 0, trail);
            }
        }
    }

    /**
     * 渲染落点等离子冲击波环、灵魂蓝焰与迸射火花。
     */
    public void renderImpactBurst(World world, Vector3f center, ArcTheme theme, float radius, int points, double phase) {
        double angleStep = (Math.PI * 2.0) / Math.max(8, points);
        for (int i = 0; i < points; i++) {
            double angle = i * angleStep;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double px = center.x + cos * radius;
            double pz = center.z + sin * radius;
            double p = phase + (double) i / points;
            Particle.DustTransition opt = new Particle.DustTransition(
                    theme.sampleMidColor(p), theme.sampleOuterColor(p), 1.35f
            );
            spawnParticle(world, Particle.DUST_COLOR_TRANSITION, px, center.y + 0.08, pz, 1, 0.04, 0.08, 0.04, 0, opt);
            // 沿径向高速喷射火花
            spawnParticle(world, Particle.ELECTRIC_SPARK, center.x + cos * 0.25, center.y + 0.1, center.z + sin * 0.25, 0, cos, 0.18, sin, 0.45, null);
        }
        spawnParticle(world, Particle.SOUL_FIRE_FLAME, center.x, center.y + 0.1, center.z, 10, 0.28, 0.22, 0.28, 0.12, null);
        spawnParticle(world, Particle.ENCHANTED_HIT, center.x, center.y + 0.1, center.z, 12, 0.35, 0.35, 0.35, 0.28, null);
        spawnParticle(world, Particle.END_ROD, center.x, center.y + 0.15, center.z, 8, 0.25, 0.25, 0.25, 0.16, null);
    }

    /**
     * 渲染垂直于主光束轴线的等离子激波环（用于超导过载主束）。
     */
    public void renderSonicPulseRing(
            World world,
            Vector3f center,
            Vector3f axisUnit,
            float radius,
            ArcTheme theme,
            double phase,
            boolean withSonicBoom
    ) {
        Vector3f u = new Vector3f();
        Vector3f v = new Vector3f();
        ArcGeometry.buildOrthonormalBasis(axisUnit, u, v);

        int count = 24;
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2.0 * i) / count;
            float cos = (float) Math.cos(angle) * radius;
            float sin = (float) Math.sin(angle) * radius;
            float px = center.x + u.x * cos + v.x * sin;
            float py = center.y + u.y * cos + v.y * sin;
            float pz = center.z + u.z * cos + v.z * sin;

            double p = phase + (double) i / count;
            Particle.DustTransition opt = new Particle.DustTransition(
                    theme.sampleMidColor(p), theme.sampleOuterColor(p), 1.4f
            );
            spawnParticle(world, Particle.DUST_COLOR_TRANSITION, px, py, pz, 1, 0.02, 0.02, 0.02, 0, opt);
            if (i % 3 == 0) {
                spawnParticle(world, Particle.ELECTRIC_SPARK, px, py, pz, 1, 0.05, 0.05, 0.05, 0.12, null);
            }
        }
        if (withSonicBoom) {
            spawnParticle(world, Particle.SONIC_BOOM, center.x, center.y, center.z, 1, 0, 0, 0, 0, null);
        }
    }

    /**
     * 渲染手持末地烛杖尖跃动的电晕微弧与静电光环。
     */
    public void renderHandCorona(World world, Vector3f tip, ArcTheme theme, int level, long tick) {
        double phase = (tick % 40) / 40.0;
        spawnParticle(world, Particle.ELECTRIC_SPARK, tip.x, tip.y, tip.z, 2, 0.10, 0.10, 0.10, 0.04, null);
        Particle.DustTransition halo = new Particle.DustTransition(
                theme.sampleMidColor(phase), theme.sampleOuterColor(phase), 0.72f
        );
        spawnParticle(world, Particle.DUST_COLOR_TRANSITION, tip.x, tip.y, tip.z, 2, 0.11, 0.11, 0.11, 0, halo);

        // 每 2 tick 从杖尖跃出微型电晕电弧
        if (tick % 2 == 0) {
            int arcs = level >= 5 ? 2 : 1;
            ArcParams coronaParams = ArcParams.corona();
            for (int i = 0; i < arcs; i++) {
                float r = 0.45f + random.nextFloat() * 0.50f;
                Vector3f dir = randomUnitVector();
                Vector3f end = new Vector3f(tip).fma(r, dir);
                ArcTree mini = ArcGeometry.generateFractalArc(tip, end, coronaParams, random);
                renderParticleLayers(world, mini, theme, 0.75f, phase + i * 0.25, false);
            }
        }
    }

    /**
     * 渲染特斯拉新星 0.4s 内爆蓄力：汇聚符文 + 逆传送门 + 双层反向旋转 3D 电磁约束环。
     */
    public void renderNovaCharge(World world, Vector3f center, ArcTheme theme, double progress, long tick) {
        double clamped = Math.clamp(progress, 0.0, 1.0);
        float radius = (float) (2.6 * (1.0 - clamped * 0.72));
        double phase = (tick % 30) / 30.0;

        // 汇聚粒子
        for (int i = 0; i < 10; i++) {
            Vector3f dir = randomUnitVector().mul(radius + 0.9f);
            spawnParticle(world, Particle.ENCHANT, center.x, center.y, center.z, 0, dir.x, dir.y, dir.z, 0.85, null);
            spawnParticle(world, Particle.REVERSE_PORTAL, center.x, center.y, center.z, 0, dir.x * 0.8, dir.y * 0.8, dir.z * 0.8, 0.45, null);
        }
        spawnParticle(world, Particle.ELECTRIC_SPARK, center.x, center.y, center.z, 8, 0.25, 0.25, 0.25, 0.15, null);

        // 双层反向旋转倾斜电磁环（3D BlockDisplay）
        if (config.enableBlockDisplayBeams()) {
            BlockData ringData = theme.sampleSheathBlock(phase).createBlockData();
            Color glow = theme.sampleGlowColor(phase);
            double rotA = tick * 0.45;
            double rotB = -tick * 0.55;
            spawnTiltRing(world, center, radius, 10, 0.55f, rotA, ringData, glow);
            spawnTiltRing(world, center, radius * 0.78f, 10, -0.68f, rotB, ringData, glow);
        }
    }

    /**
     * 渲染受击生物体表窜动的圣艾尔摩之火（St. Elmo's Fire）电弧。
     */
    public void renderShockCrawl(LivingEntity entity, ArcTheme theme, double phase) {
        World world = entity.getWorld();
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
        renderParticleLayers(world, crawl, theme, 0.68f, phase, false);
        spawnParticle(world, Particle.ELECTRIC_SPARK, b.x, b.y, b.z, 2, 0.12, 0.12, 0.12, 0.1, null);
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
                // 绕 X 倾斜
                float ty = -lz * sinTilt;
                float tz = lz * cosTilt;
                // 绕 Y 旋转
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

    public static <T> void spawnParticle(
            World world,
            Particle particle,
            double x,
            double y,
            double z,
            int count,
            double dx,
            double dy,
            double dz,
            double extra,
            T data
    ) {
        world.spawnParticle(particle, x, y, z, count, dx, dy, dz, extra, data, true);
    }
}
