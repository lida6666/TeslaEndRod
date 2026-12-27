package io.github.lida6666.teslaendrod.math;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 纯 JOML 3D 分形闪电几何引擎（零 Bukkit 依赖，可直接进行 JUnit 5 单元测试）。
 * <p>
 * 支持：
 * <ul>
 *     <li>三维递归中点位移（Midpoint Displacement）+ 雅各布天梯热浮力上拱</li>
 *     <li>两级利希滕贝格（Lichtenberg）侧支分叉与毛细末梢分枝</li>
 *     <li>跨 tick 平滑扭动与热上升演化（{@link #perturbArc}）</li>
 *     <li>三螺旋超导等离子束（{@link #generateHelixArc}）</li>
 *     <li>面向 {@code BlockDisplay} 的精确 3D 变换矩阵计算（含反平行安全旋转）</li>
 * </ul>
 */
public final class ArcGeometry {

    public record Segment(
            Vector3f start,
            Vector3f end,
            int generation,
            float thicknessScale,
            float progressT
    ) {
    }

    public record ArcTree(
            List<Segment> segments,
            Vector3f origin,
            Vector3f target,
            List<Vector3f> primaryPath
    ) {
    }

    public record ArcParams(
            int subdivisions,
            float jitterStrength,
            float upwardArch,
            int primaryBranchCount,
            float branchChance,
            float subBranchChance,
            float baseThickness
    ) {
        public static ArcParams snap() {
            return new ArcParams(5, 0.72f, 0.35f, 4, 0.42f, 0.38f, 0.085f);
        }

        public static ArcParams stream() {
            return new ArcParams(5, 0.56f, 0.12f, 3, 0.34f, 0.25f, 0.048f);
        }

        public static ArcParams chain() {
            return new ArcParams(4, 0.80f, 0.55f, 3, 0.45f, 0.35f, 0.075f);
        }

        public static ArcParams nova() {
            return new ArcParams(4, 0.90f, 0.30f, 3, 0.48f, 0.35f, 0.082f);
        }

        public static ArcParams bridge() {
            return new ArcParams(5, 0.58f, 1.35f, 2, 0.28f, 0.25f, 0.072f);
        }

        public static ArcParams corona() {
            return new ArcParams(3, 0.95f, 0.12f, 1, 0.25f, 0.0f, 0.032f);
        }

        public static ArcParams overchargeCore() {
            return new ArcParams(6, 0.42f, 0.12f, 6, 0.55f, 0.45f, 0.165f);
        }

        public ArcParams withBranchDensity(double density) {
            float d = (float) Math.clamp(density, 0.2, 3.0);
            return new ArcParams(
                    subdivisions,
                    jitterStrength,
                    upwardArch,
                    Math.max(0, Math.round(primaryBranchCount * d)),
                    Math.clamp(branchChance * d, 0f, 0.95f),
                    Math.clamp(subBranchChance * d, 0f, 0.90f),
                    baseThickness
            );
        }

        public ArcParams withSubdivisionCap(int maxSubdivisions) {
            int cap = Math.clamp(maxSubdivisions, 1, 7);
            if (subdivisions <= cap) {
                return this;
            }
            return new ArcParams(
                    cap,
                    jitterStrength,
                    upwardArch,
                    primaryBranchCount,
                    branchChance,
                    subBranchChance,
                    baseThickness
            );
        }
    }

    private static final float EPS = 1.0e-4f;

    private ArcGeometry() {
    }

    /**
     * 按准星锥形角度 + 近距圆柱半径对候选目标打分（分数越低优先级越高；返回 {@link Double#POSITIVE_INFINITY} 表示不在范围内）。
     */
    public static double scoreCrosshairTarget(
            Vector3f eye,
            Vector3f unitDir,
            Vector3f targetPos,
            double maxRange,
            double maxConeAngleDeg,
            double minConeRadius,
            boolean isHostile,
            boolean prioritizeHostiles,
            boolean isStickyTarget
    ) {
        Vector3f toTarget = new Vector3f(targetPos).sub(eye);
        double dist = toTarget.length();
        if (!Double.isFinite(dist) || dist < 0.8 || dist > maxRange) {
            return Double.POSITIVE_INFINITY;
        }
        double along = toTarget.dot(unitDir);
        if (along <= 0.5) {
            return Double.POSITIVE_INFINITY;
        }
        double cosAngle = Math.clamp(along / dist, -1.0, 1.0);
        double angleDeg = Math.toDegrees(Math.acos(cosAngle));
        double perpDistSq = Math.max(0.0, dist * dist - along * along);
        double perpDist = Math.sqrt(perpDistSq);
        if (angleDeg > maxConeAngleDeg && perpDist > minConeRadius) {
            return Double.POSITIVE_INFINITY;
        }
        double score = angleDeg * 2.2 + dist * 0.35;
        if (prioritizeHostiles && isHostile) {
            score *= 0.65;
        }
        if (isStickyTarget) {
            score *= 0.65;
        }
        return score;
    }

    /**
     * 对主路径按步长抽稀用于低开销 3D {@code BlockDisplay} 折线，严格保留起止端点。
     */
    public static List<Vector3f> downsamplePath(List<Vector3f> path, int stride) {
        if (stride <= 1 || path.size() <= 2) {
            return path;
        }
        int lastIdx = path.size() - 1;
        List<Vector3f> result = new ArrayList<>((path.size() + stride - 1) / stride + 1);
        for (int i = 0; i < lastIdx; i += stride) {
            result.add(path.get(i));
        }
        result.add(path.get(lastIdx));
        return result;
    }

    /**
     * 构造与给定单位向量正交的右手法则基向量 (outU, outV)。
     */
    public static void buildOrthonormalBasis(Vector3f unitDir, Vector3f outU, Vector3f outV) {
        Vector3f ref = Math.abs(unitDir.y) > 0.9f
                ? new Vector3f(1f, 0f, 0f)
                : new Vector3f(0f, 1f, 0f);
        unitDir.cross(ref, outU);
        if (outU.lengthSquared() < 1e-8f) {
            outU.set(1f, 0f, 0f);
        } else {
            outU.normalize();
        }
        unitDir.cross(outU, outV).normalize();
    }

    /**
     * 生成包含主干与两级利希滕贝格分叉的完整 3D 分形电弧树。
     */
    public static ArcTree generateFractalArc(Vector3f start, Vector3f end, ArcParams params, Random random) {
        Vector3f s = new Vector3f(start);
        Vector3f e = new Vector3f(end);
        float totalLen = s.distance(e);

        List<Vector3f> primaryPath = new ArrayList<>();
        List<Segment> segments = new ArrayList<>();

        if (totalLen < EPS) {
            primaryPath.add(s);
            primaryPath.add(e);
            return new ArcTree(segments, s, e, primaryPath);
        }

        int depth = Math.clamp(params.subdivisions(), 1, 7);
        primaryPath.addAll(subdividePath(s, e, depth, params.jitterStrength(), params.upwardArch(), random));

        int n = primaryPath.size() - 1;
        for (int i = 0; i < n; i++) {
            float t = (i + 0.5f) / Math.max(1, n);
            segments.add(new Segment(new Vector3f(primaryPath.get(i)), new Vector3f(primaryPath.get(i + 1)), 0, 1.0f, t));
        }

        // 生成 1 级利希滕贝格侧支与 2 级毛细末梢
        Vector3f mainDir = new Vector3f(e).sub(s).normalize();
        int spawnedBranches = 0;
        for (int i = 1; i < n; i++) {
            float t = (float) i / n;
            if (t < 0.12f || t > 0.88f) {
                continue;
            }
            if (spawnedBranches >= params.primaryBranchCount() && random.nextFloat() > params.branchChance()) {
                continue;
            }
            if (spawnedBranches < params.primaryBranchCount() || random.nextFloat() < params.branchChance()) {
                spawnedBranches++;
                Vector3f anchor = primaryPath.get(i);
                Vector3f localTangent = new Vector3f(primaryPath.get(i + 1)).sub(primaryPath.get(i - 1));
                if (localTangent.lengthSquared() < 1e-6f) {
                    localTangent.set(mainDir);
                } else {
                    localTangent.normalize();
                }

                float remaining = totalLen * (1.0f - t);
                float branchLen = Math.max(0.35f, remaining * (0.22f + random.nextFloat() * 0.30f));
                Vector3f branchDir = rotateRandomlyFromAxis(localTangent, 18f, 42f, random);
                Vector3f branchEnd = new Vector3f(anchor).fma(branchLen, branchDir);

                List<Vector3f> branchPath = subdividePath(anchor, branchEnd, Math.min(3, Math.max(2, depth - 2)), params.jitterStrength() * 1.15f, params.upwardArch() * 0.2f, random);
                int bn = branchPath.size() - 1;
                for (int j = 0; j < bn; j++) {
                    float bt = t + (1.0f - t) * ((j + 0.5f) / Math.max(1, bn)) * 0.5f;
                    segments.add(new Segment(new Vector3f(branchPath.get(j)), new Vector3f(branchPath.get(j + 1)), 1, 0.52f, Math.min(1f, bt)));
                }

                // 2 级毛细电离枝杈
                if (params.subBranchChance() > 0f) {
                    for (int j = 1; j < bn; j++) {
                        if (random.nextFloat() < params.subBranchChance()) {
                            Vector3f subAnchor = branchPath.get(j);
                            float subLen = Math.max(0.22f, branchLen * (0.26f + random.nextFloat() * 0.28f));
                            Vector3f subDir = rotateRandomlyFromAxis(branchDir, 22f, 52f, random);
                            Vector3f subEnd = new Vector3f(subAnchor).fma(subLen, subDir);
                            List<Vector3f> subPath = subdividePath(subAnchor, subEnd, 2, params.jitterStrength() * 1.25f, 0.05f, random);
                            int sn = subPath.size() - 1;
                            for (int k = 0; k < sn; k++) {
                                segments.add(new Segment(new Vector3f(subPath.get(k)), new Vector3f(subPath.get(k + 1)), 2, 0.28f, t));
                            }
                        }
                    }
                }
            }
        }

        return new ArcTree(segments, s, e, primaryPath);
    }

    /**
     * 对已有电弧进行平滑扰动与雅各布天梯热上升，保持起点和终点严格锚定。
     */
    public static ArcTree perturbArc(ArcTree previous, float morphAmplitude, float thermalRiseY, Random random) {
        List<Vector3f> oldPath = previous.primaryPath();
        int count = oldPath.size();
        List<Vector3f> newPath = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Vector3f p = new Vector3f(oldPath.get(i));
            if (i > 0 && i < count - 1) {
                float t = (float) i / (count - 1);
                float env = (float) Math.sin(Math.PI * t);
                p.add(
                        (random.nextFloat() * 2f - 1f) * morphAmplitude * env,
                        ((random.nextFloat() * 2f - 1f) * morphAmplitude + thermalRiseY) * env,
                        (random.nextFloat() * 2f - 1f) * morphAmplitude * env
                );
            }
            newPath.add(p);
        }

        List<Segment> newSegments = new ArrayList<>(previous.segments().size());
        for (int i = 0; i < count - 1; i++) {
            float t = (i + 0.5f) / Math.max(1, count - 1);
            newSegments.add(new Segment(new Vector3f(newPath.get(i)), new Vector3f(newPath.get(i + 1)), 0, 1.0f, t));
        }

        // 让分叉随主体轻微飘动并衰减上浮
        for (Segment seg : previous.segments()) {
            if (seg.generation() == 0) {
                continue;
            }
            float drift = morphAmplitude * 0.65f;
            float rise = thermalRiseY * 0.55f;
            Vector3f ns = new Vector3f(seg.start()).add(
                    (random.nextFloat() * 2f - 1f) * drift,
                    (random.nextFloat() * 2f - 1f) * drift + rise,
                    (random.nextFloat() * 2f - 1f) * drift
            );
            Vector3f ne = new Vector3f(seg.end()).add(
                    (random.nextFloat() * 2f - 1f) * drift,
                    (random.nextFloat() * 2f - 1f) * drift + rise,
                    (random.nextFloat() * 2f - 1f) * drift
            );
            newSegments.add(new Segment(ns, ne, seg.generation(), seg.thicknessScale(), seg.progressT()));
        }

        return new ArcTree(newSegments, new Vector3f(previous.origin()), new Vector3f(previous.target()), newPath);
    }

    /**
     * 生成绕主轴旋转的螺旋等离子束（用于超导过载三螺旋主束）。
     */
    public static ArcTree generateHelixArc(
            Vector3f start,
            Vector3f end,
            int strandIndex,
            int totalStrands,
            float radius,
            float turns,
            float phaseOffset,
            float jitter,
            Random random
    ) {
        Vector3f s = new Vector3f(start);
        Vector3f e = new Vector3f(end);
        Vector3f delta = new Vector3f(e).sub(s);
        float len = delta.length();
        List<Vector3f> path = new ArrayList<>();
        List<Segment> segments = new ArrayList<>();

        if (len < EPS) {
            path.add(s);
            path.add(e);
            return new ArcTree(segments, s, e, path);
        }

        Vector3f axis = new Vector3f(delta).div(len);
        Vector3f u = new Vector3f();
        Vector3f v = new Vector3f();
        buildOrthonormalBasis(axis, u, v);

        int steps = Math.clamp(Math.round(len * 1.8f), 16, 72);
        double strandPhase = (Math.PI * 2.0 * strandIndex) / Math.max(1, totalStrands) + phaseOffset;

        for (int i = 0; i <= steps; i++) {
            float t = (float) i / steps;
            Vector3f p = new Vector3f(s).fma(t, delta);
            if (i > 0 && i < steps) {
                float env = (float) Math.sin(Math.PI * t);
                double angle = strandPhase + t * turns * Math.PI * 2.0;
                float r = radius * env;
                p.fma((float) Math.cos(angle) * r, u);
                p.fma((float) Math.sin(angle) * r, v);
                if (jitter > 0f) {
                    p.fma((random.nextFloat() * 2f - 1f) * jitter * env, u);
                    p.fma((random.nextFloat() * 2f - 1f) * jitter * env, v);
                }
            }
            path.add(p);
        }

        for (int i = 0; i < path.size() - 1; i++) {
            float t = (i + 0.5f) / Math.max(1, path.size() - 1);
            segments.add(new Segment(new Vector3f(path.get(i)), new Vector3f(path.get(i + 1)), 0, 0.72f, t));
        }

        return new ArcTree(segments, s, e, path);
    }

    /**
     * 计算将单位方块 {@code [0,1]^3} 从 {@code start} 精确拉伸至 {@code end}、截面为 {@code thickness×thickness} 的 JOML 矩阵。
     * <p>
     * 数学性质：对局部底面中心 {@code (0.5, 0, 0.5)} 变换结果为 {@code (0, 0, 0)}，
     * 对局部顶面中心 {@code (0.5, 1, 0.5)} 变换结果为 {@code end - start}。
     * 若线段长度小于 {@code 1e-4}，返回 {@code null}。
     */
    public static @Nullable Matrix4f computeBeamMatrix(Vector3f start, Vector3f end, float thickness) {
        Vector3f dir = new Vector3f(end).sub(start);
        float len = dir.length();
        if (!Float.isFinite(len) || len < EPS || !Float.isFinite(thickness) || thickness <= 0f) {
            return null;
        }
        Vector3f dirNorm = dir.div(len);
        Quaternionf q;
        if (dirNorm.y > 0.9999f) {
            q = new Quaternionf();
        } else if (dirNorm.y < -0.9999f) {
            q = new Quaternionf().rotateX((float) Math.PI);
        } else {
            q = new Quaternionf().rotationTo(new Vector3f(0f, 1f, 0f), dirNorm);
        }
        return new Matrix4f()
                .rotate(q)
                .scale(thickness, len, thickness)
                .translate(-0.5f, 0f, -0.5f);
    }

    private static List<Vector3f> subdividePath(
            Vector3f start,
            Vector3f end,
            int depth,
            float jitterStrength,
            float upwardArch,
            Random random
    ) {
        List<Vector3f> points = new ArrayList<>();
        points.add(new Vector3f(start));
        points.add(new Vector3f(end));

        Vector3f overallDir = new Vector3f(end).sub(start);
        if (overallDir.lengthSquared() < 1e-8f) {
            return points;
        }
        overallDir.normalize();
        Vector3f u = new Vector3f();
        Vector3f v = new Vector3f();
        buildOrthonormalBasis(overallDir, u, v);

        for (int d = 0; d < depth; d++) {
            List<Vector3f> next = new ArrayList<>(points.size() * 2 - 1);
            int segCount = points.size() - 1;
            for (int i = 0; i < segCount; i++) {
                Vector3f a = points.get(i);
                Vector3f b = points.get(i + 1);
                next.add(a);

                float segLen = a.distance(b);
                float tMid = (i + 0.5f) / segCount;
                float envelope = (float) Math.sin(Math.PI * tMid);
                float amp = jitterStrength * segLen * 0.42f * envelope;

                Vector3f mid = new Vector3f(a).add(b).mul(0.5f);
                mid.fma((random.nextFloat() * 2f - 1f) * amp, u);
                mid.fma((random.nextFloat() * 2f - 1f) * amp, v);
                next.add(mid);
            }
            next.add(points.getLast());
            points = next;
        }

        // 施加平滑雅各布天梯热浮力上拱（起点与终点 sin(π*t) = 0，严格保持锚定）
        if (Math.abs(upwardArch) > 1e-5f) {
            int last = points.size() - 1;
            for (int i = 1; i < last; i++) {
                float t = (float) i / last;
                float lift = upwardArch * (float) Math.sin(Math.PI * t);
                points.get(i).y += lift;
            }
        }

        return points;
    }

    private static Vector3f rotateRandomlyFromAxis(Vector3f axis, float minDeg, float maxDeg, Random random) {
        Vector3f unit = new Vector3f(axis).normalize();
        Vector3f u = new Vector3f();
        Vector3f v = new Vector3f();
        buildOrthonormalBasis(unit, u, v);

        float coneAngle = (float) Math.toRadians(minDeg + random.nextFloat() * (maxDeg - minDeg));
        float rollAngle = (float) (random.nextDouble() * Math.PI * 2.0);
        Vector3f ortho = new Vector3f(u).mul((float) Math.cos(rollAngle)).fma((float) Math.sin(rollAngle), v);
        return new Vector3f(unit)
                .mul((float) Math.cos(coneAngle))
                .fma((float) Math.sin(coneAngle), ortho)
                .normalize();
    }
}
