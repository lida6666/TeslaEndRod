package io.github.lida6666.teslaendrod.math;

import io.github.lida6666.teslaendrod.math.ArcGeometry.ArcParams;
import io.github.lida6666.teslaendrod.math.ArcGeometry.ArcTree;
import io.github.lida6666.teslaendrod.math.ArcGeometry.Segment;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ArcGeometryTest {

    private static final float EPS = 1.0e-4f;

    @Test
    void generateFractalArcAnchorsEndpointsAndCreatesBranches() {
        Vector3f start = new Vector3f(1.0f, 64.0f, -2.5f);
        Vector3f end = new Vector3f(18.0f, 68.5f, 9.0f);
        ArcParams params = new ArcParams(5, 0.72f, 1.2f, 4, 0.5f, 0.4f, 0.085f);

        ArcTree tree = ArcGeometry.generateFractalArc(start, end, params, new Random(42L));

        assertFalse(tree.segments().isEmpty());
        assertEquals(33, tree.primaryPath().size());
        assertVectorClose(start, tree.primaryPath().getFirst(), EPS);
        assertVectorClose(end, tree.primaryPath().getLast(), EPS);

        long primaryCount = tree.segments().stream().filter(s -> s.generation() == 0).count();
        long branchCount = tree.segments().stream().filter(s -> s.generation() >= 1).count();
        assertEquals(32, primaryCount);
        assertTrue(branchCount > 0, "Expected Lichtenberg branch segments to be generated");

        for (Segment seg : tree.segments()) {
            assertFinite(seg.start());
            assertFinite(seg.end());
        }

        // 正向上拱参数应使中点高于起止点线性中点
        float linearMidY = (start.y + end.y) * 0.5f;
        ArcTree flatArc = ArcGeometry.generateFractalArc(
                start, end,
                new ArcParams(5, 0.0f, 2.0f, 0, 0f, 0f, 0.08f),
                new Random(7L)
        );
        float midY = flatArc.primaryPath().get(flatArc.primaryPath().size() / 2).y;
        assertEquals(linearMidY + 2.0f, midY, 1.0e-3f);
    }

    @Test
    void perturbArcPreservesAnchorsAndAppliesThermalRise() {
        Vector3f start = new Vector3f(0f, 10f, 0f);
        Vector3f end = new Vector3f(12f, 10f, 0f);
        ArcTree base = ArcGeometry.generateFractalArc(
                start, end,
                new ArcParams(4, 0.0f, 0.0f, 0, 0f, 0f, 0.08f),
                new Random(1L)
        );

        ArcTree morphed = ArcGeometry.perturbArc(base, 0.0f, 0.5f, new Random(2L));
        assertVectorClose(start, morphed.primaryPath().getFirst(), EPS);
        assertVectorClose(end, morphed.primaryPath().getLast(), EPS);

        int midIdx = morphed.primaryPath().size() / 2;
        assertEquals(10.5f, morphed.primaryPath().get(midIdx).y, 1.0e-3f);
        for (Segment seg : morphed.segments()) {
            assertFinite(seg.start());
            assertFinite(seg.end());
        }
    }

    @Test
    void generateHelixArcIsAnchoredAndFinite() {
        Vector3f start = new Vector3f(-3f, 5f, 2f);
        Vector3f end = new Vector3f(17f, 12f, -8f);
        ArcTree helix = ArcGeometry.generateHelixArc(start, end, 1, 3, 0.85f, 3.0f, 0.4f, 0.1f, new Random(99L));

        assertTrue(helix.segments().size() >= 16);
        assertVectorClose(start, helix.primaryPath().getFirst(), EPS);
        assertVectorClose(end, helix.primaryPath().getLast(), EPS);
        for (Segment seg : helix.segments()) {
            assertFinite(seg.start());
            assertFinite(seg.end());
        }
    }

    @Test
    void computeBeamMatrixAlignsDiagonalUpwardAndDownwardVectors() {
        assertBeamAlignment(new Vector3f(2f, 3f, -1f), new Vector3f(9f, 7f, 5f), 0.1f);
        assertBeamAlignment(new Vector3f(0f, 0f, 0f), new Vector3f(0f, 5f, 0f), 0.08f);
        assertBeamAlignment(new Vector3f(0f, 5f, 0f), new Vector3f(0f, 0f, 0f), 0.08f);
    }

    @Test
    void computeBeamMatrixReturnsNullForDegenerateSegment() {
        Vector3f p = new Vector3f(4f, 64f, -7f);
        assertNull(ArcGeometry.computeBeamMatrix(p, new Vector3f(p), 0.1f));
        assertNull(ArcGeometry.computeBeamMatrix(p, new Vector3f(4f, 65f, -7f), 0f));
    }

    @Test
    void downsamplePathPreservesEndpointsAndRespectsStride() {
        ArcTree tree = ArcGeometry.generateFractalArc(
                new Vector3f(0f, 0f, 0f),
                new Vector3f(10f, 0f, 0f),
                new ArcParams(4, 0.2f, 0.5f, 0, 0f, 0f, 0.08f),
                new Random(12L)
        );
        var path = tree.primaryPath();
        assertEquals(17, path.size());

        assertSame(path, ArcGeometry.downsamplePath(path, 1));

        var stride2 = ArcGeometry.downsamplePath(path, 2);
        assertEquals(9, stride2.size());
        assertVectorClose(path.getFirst(), stride2.getFirst(), EPS);
        assertVectorClose(path.getLast(), stride2.getLast(), EPS);

        var stride3 = ArcGeometry.downsamplePath(path, 3);
        assertEquals(7, stride3.size());
        assertVectorClose(path.getFirst(), stride3.getFirst(), EPS);
        assertVectorClose(path.getLast(), stride3.getLast(), EPS);
    }

    @Test
    void withSubdivisionCapClampsOnlyWhenAboveCap() {
        ArcParams params = ArcParams.overchargeCore();
        assertEquals(6, params.subdivisions());
        assertEquals(4, params.withSubdivisionCap(4).subdivisions());
        assertSame(params, params.withSubdivisionCap(6));
        assertSame(params, params.withSubdivisionCap(7));
    }

    @Test
    void scoreCrosshairTargetHandlesConeCylinderHostileAndSticky() {
        Vector3f eye = new Vector3f(0f, 64f, 0f);
        Vector3f dir = new Vector3f(0f, 0f, 1f);

        // 正对准星 vs 偏离准星
        double onCenter = ArcGeometry.scoreCrosshairTarget(eye, dir, new Vector3f(0f, 64f, 10f), 26.0, 24.0, 3.0, false, true, false);
        double offCenter = ArcGeometry.scoreCrosshairTarget(eye, dir, new Vector3f(3f, 64f, 10f), 26.0, 24.0, 3.0, false, true, false);
        assertTrue(Double.isFinite(onCenter) && Double.isFinite(offCenter));
        assertTrue(onCenter < offCenter, "On-center target should score better than off-center");

        // 35° 超出 24° 锥角且超过近距圆柱半径 -> 无穷大
        double outsideCone = ArcGeometry.scoreCrosshairTarget(eye, dir, new Vector3f(10.5f, 64f, 15f), 26.0, 24.0, 3.0, false, true, false);
        assertEquals(Double.POSITIVE_INFINITY, outsideCone);

        // 贴脸目标（虽然角度 > 24°，但在 minConeRadius=3.0 内）-> 可锁定
        double closeWide = ArcGeometry.scoreCrosshairTarget(eye, dir, new Vector3f(2.0f, 64f, 1.5f), 26.0, 24.0, 3.0, false, true, false);
        assertTrue(Double.isFinite(closeWide), "Close target within minConeRadius should be lockable");

        // 身后目标 -> 无穷大
        double behind = ArcGeometry.scoreCrosshairTarget(eye, dir, new Vector3f(0f, 64f, -5f), 26.0, 24.0, 3.0, false, true, false);
        assertEquals(Double.POSITIVE_INFINITY, behind);

        // 敌对生物优先级高于被动生物
        double passive = ArcGeometry.scoreCrosshairTarget(eye, dir, new Vector3f(1f, 64f, 12f), 26.0, 24.0, 3.0, false, true, false);
        double hostile = ArcGeometry.scoreCrosshairTarget(eye, dir, new Vector3f(1f, 64f, 12f), 26.0, 24.0, 3.0, true, true, false);
        assertTrue(hostile < passive, "Hostile target should be prioritized");

        // 黏性锁定目标优先级高于同等条件的未锁定目标
        double sticky = ArcGeometry.scoreCrosshairTarget(eye, dir, new Vector3f(1f, 64f, 12f), 26.0, 24.0, 3.0, false, true, true);
        assertTrue(sticky < passive, "Sticky target should receive hysteresis bonus");
    }

    private static void assertBeamAlignment(Vector3f start, Vector3f end, float thickness) {
        Matrix4f mat = ArcGeometry.computeBeamMatrix(start, end, thickness);
        assertNotNull(mat);
        assertTrue(mat.isFinite(), "Matrix must contain only finite entries");

        Vector3f baseCenter = mat.transformPosition(new Vector3f(0.5f, 0.0f, 0.5f));
        Vector3f tipCenter = mat.transformPosition(new Vector3f(0.5f, 1.0f, 0.5f));
        Vector3f expectedDelta = new Vector3f(end).sub(start);

        assertVectorClose(new Vector3f(0f, 0f, 0f), baseCenter, EPS);
        assertVectorClose(expectedDelta, tipCenter, EPS);
    }

    private static void assertFinite(Vector3f v) {
        assertTrue(Float.isFinite(v.x) && Float.isFinite(v.y) && Float.isFinite(v.z),
                "Expected finite vector but got: " + v);
    }

    private static void assertVectorClose(Vector3f expected, Vector3f actual, float eps) {
        assertEquals(expected.x, actual.x, eps, "X mismatch: expected " + expected + ", actual " + actual);
        assertEquals(expected.y, actual.y, eps, "Y mismatch: expected " + expected + ", actual " + actual);
        assertEquals(expected.z, actual.z, eps, "Z mismatch: expected " + expected + ", actual " + actual);
    }
}
