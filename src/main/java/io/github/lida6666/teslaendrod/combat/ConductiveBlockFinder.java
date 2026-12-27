package io.github.lida6666.teslaendrod.combat;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.jetbrains.annotations.Nullable;

/**
 * 识别导电方块并搜索附近的避雷针 / 金属 / 水源作为电弧真实吸附接地点。
 */
public final class ConductiveBlockFinder {

    private ConductiveBlockFinder() {
    }

    /**
     * 判断方块材质是否导电。对铜系、铁链系采用名称匹配以兼容 1.21.9+ / 26.x 的 {@code IRON_CHAIN} 与铜链重命名。
     */
    public static boolean isConductive(Material mat) {
        if (mat.isAir()) {
            return false;
        }
        return switch (mat) {
            case LIGHTNING_ROD,
                 END_ROD,
                 IRON_BLOCK,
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
    }

    /**
     * 在球形邻域内搜索最佳导电吸附方块，优先吸附避雷针（LIGHTNING_ROD）与末地烛（END_ROD）。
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

        int r = (int) Math.ceil(radius);
        int cx = center.getBlockX();
        int cy = center.getBlockY();
        int cz = center.getBlockZ();
        int ex = excludeBlock != null ? excludeBlock.getBlockX() : Integer.MIN_VALUE;
        int ey = excludeBlock != null ? excludeBlock.getBlockY() : Integer.MIN_VALUE;
        int ez = excludeBlock != null ? excludeBlock.getBlockZ() : Integer.MIN_VALUE;

        double maxDistSq = radius * radius;
        double bestScore = Double.MAX_VALUE;
        Location bestLoc = null;

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    int bx = cx + dx;
                    int by = cy + dy;
                    int bz = cz + dz;
                    if (bx == ex && by == ey && bz == ez) {
                        continue;
                    }
                    double distSq = dx * dx + dy * dy + dz * dz;
                    if (distSq > maxDistSq || distSq < 0.5) {
                        continue;
                    }
                    Block block = world.getBlockAt(bx, by, bz);
                    Material mat = block.getType();
                    if (!isConductive(mat)) {
                        continue;
                    }
                    // 避雷针与末地烛具备强尖端放电吸附优先级
                    double weight = (mat == Material.LIGHTNING_ROD || mat == Material.END_ROD) ? 0.42 : 1.0;
                    double score = Math.sqrt(distSq) * weight;
                    if (score < bestScore) {
                        bestScore = score;
                        bestLoc = new Location(world, bx + 0.5, by + 0.5, bz + 0.5);
                    }
                }
            }
        }
        return bestLoc;
    }
}
