package io.github.lida6666.teslaendrod.combat;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.jetbrains.annotations.Nullable;

/**
 * 零分配 O(1) 导电方块查找表与安全邻域搜索（不创建 CraftBlock、不触发未加载区块同步加载）。
 */
public final class ConductiveBlockFinder {

    private static final boolean[] CONDUCTIVE_LUT;
    private static final boolean[] PRIORITY_LUT;

    static {
        Material[] values = Material.values();
        CONDUCTIVE_LUT = new boolean[values.length];
        PRIORITY_LUT = new boolean[values.length];
        for (Material mat : values) {
            if (mat.isAir()) {
                continue;
            }
            boolean priority = mat == Material.END_ROD || mat.name().endsWith("LIGHTNING_ROD");
            boolean conductive = priority || switch (mat) {
                case IRON_BLOCK,
                     RAW_IRON_BLOCK,
                     IRON_BARS,
                     IRON_DOOR,
                     IRON_TRAPDOOR,
                     HEAVY_WEIGHTED_PRESSURE_PLATE,
                     GOLD_BLOCK,
                     RAW_GOLD_BLOCK,
                     LIGHT_WEIGHTED_PRESSURE_PLATE,
                     ANVIL,
                     CHIPPED_ANVIL,
                     DAMAGED_ANVIL,
                     HOPPER,
                     CAULDRON,
                     WATER_CAULDRON,
                     WATER,
                     REDSTONE_BLOCK,
                     BEACON,
                     CONDUIT -> true;
                default -> {
                    String name = mat.name();
                    yield name.contains("COPPER")
                            || name.equals("CHAIN")
                            || name.endsWith("_CHAIN");
                }
            };
            if (conductive) {
                CONDUCTIVE_LUT[mat.ordinal()] = true;
            }
            if (priority) {
                PRIORITY_LUT[mat.ordinal()] = true;
            }
        }
    }

    private ConductiveBlockFinder() {
    }

    /**
     * O(1) 数组查表判断方块材质是否导电。
     */
    public static boolean isConductive(@Nullable Material mat) {
        return mat != null && CONDUCTIVE_LUT[mat.ordinal()];
    }

    /**
     * 在已加载区块的球形邻域内搜索最佳导电吸附方块，使用 Paper {@link World#getType(int, int, int)} 避免 CraftBlock 分配。
     */
    public static @Nullable Location findNearestConductiveBlock(
            Location center,
            double radius,
            @Nullable Location excludeBlock
    ) {
        World world = center.getWorld();
        if (world == null || radius <= 0.0) {
            return null;
        }

        double clampedRadius = Math.min(radius, 8.0);
        int r = (int) Math.ceil(clampedRadius);
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();
        int minY = world.getMinHeight();
        int maxY = world.getMaxHeight() - 1;
        int ex = excludeBlock != null ? excludeBlock.getBlockX() : Integer.MIN_VALUE;
        int ey = excludeBlock != null ? excludeBlock.getBlockY() : Integer.MIN_VALUE;
        int ez = excludeBlock != null ? excludeBlock.getBlockZ() : Integer.MIN_VALUE;

        double maxDistSq = clampedRadius * clampedRadius;
        double bestScore = Double.MAX_VALUE;
        int bestX = 0;
        int bestY = 0;
        int bestZ = 0;
        boolean found = false;

        for (int dx = -r; dx <= r; dx++) {
            int bx = cx + dx;
            int chunkX = bx >> 4;
            int dxSq = dx * dx;
            for (int dz = -r; dz <= r; dz++) {
                int dxzSq = dxSq + dz * dz;
                if (dxzSq > maxDistSq) {
                    continue;
                }
                int bz = cz + dz;
                if (!world.isChunkLoaded(chunkX, bz >> 4)) {
                    continue;
                }
                for (int dy = -r; dy <= r; dy++) {
                    int by = cy + dy;
                    if (by < minY || by > maxY) {
                        continue;
                    }
                    if (bx == ex && by == ey && bz == ez) {
                        continue;
                    }
                    double distSq = dxzSq + dy * dy;
                    if (distSq > maxDistSq || distSq < 0.5) {
                        continue;
                    }
                    Material mat = world.getType(bx, by, bz);
                    int ord = mat.ordinal();
                    if (!CONDUCTIVE_LUT[ord]) {
                        continue;
                    }
                    boolean priority = PRIORITY_LUT[ord];
                    if (priority && distSq <= 6.25) {
                        return new Location(world, bx + 0.5, by + 0.5, bz + 0.5);
                    }
                    double weight = priority ? 0.42 : 1.0;
                    double score = Math.sqrt(distSq) * weight;
                    if (score < bestScore) {
                        bestScore = score;
                        bestX = bx;
                        bestY = by;
                        bestZ = bz;
                        found = true;
                    }
                }
            }
        }
        return found ? new Location(world, bestX + 0.5, bestY + 0.5, bestZ + 0.5) : null;
    }
}
