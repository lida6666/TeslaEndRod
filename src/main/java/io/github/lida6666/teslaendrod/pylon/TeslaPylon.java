package io.github.lida6666.teslaendrod.pylon;

import io.github.lida6666.teslaendrod.item.TeslaRodFactory;
import io.github.lida6666.teslaendrod.model.ArcTheme;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Directional;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * 代表一座放置在世界中的特斯拉电弧避雷针 / 末地烛电塔。
 */
public record TeslaPylon(
        UUID worldId,
        int x,
        int y,
        int z,
        int level,
        ArcTheme theme,
        @Nullable UUID ownerId,
        Material material
) {
    public TeslaPylon {
        if (!TeslaRodFactory.isSupportedCarrier(material)) {
            material = Material.LIGHTNING_ROD;
        }
    }

    public record BlockKey(UUID worldId, int x, int y, int z) {
        public static BlockKey of(Block block) {
            return new BlockKey(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
        }

        public static BlockKey of(TeslaPylon pylon) {
            return new BlockKey(pylon.worldId(), pylon.x(), pylon.y(), pylon.z());
        }
    }

    public record ChunkKey(UUID worldId, int chunkX, int chunkZ) {
        public static ChunkKey of(UUID worldId, int blockX, int blockZ) {
            return new ChunkKey(worldId, blockX >> 4, blockZ >> 4);
        }
    }

    public BlockKey blockKey() {
        return BlockKey.of(this);
    }

    public ChunkKey chunkKey() {
        return ChunkKey.of(worldId, x, z);
    }

    /**
     * 读取已放置避雷针或末地烛的实际朝向（地面、墙面、天花板），返回准确的物理发光尖端坐标。
     */
    public Location tipLocation(World world) {
        Block block = world.getBlockAt(x, y, z);
        BlockFace facing = BlockFace.UP;
        if (block.getBlockData() instanceof Directional directional) {
            facing = directional.getFacing();
        }
        return new Location(
                world,
                x + 0.5 + facing.getModX() * 0.48,
                y + 0.5 + facing.getModY() * 0.48,
                z + 0.5 + facing.getModZ() * 0.48
        );
    }

    public String serializeLine() {
        return x + "," + y + "," + z + "," + level + "," + theme.id() + ","
                + (ownerId != null ? ownerId : "none") + "," + material.name();
    }

    public static @Nullable TeslaPylon deserializeLine(UUID worldId, String line) {
        if (line == null || line.isBlank()) {
            return null;
        }
        String[] parts = line.split(",");
        if (parts.length < 5) {
            return null;
        }
        try {
            int x = Integer.parseInt(parts[0].trim());
            int y = Integer.parseInt(parts[1].trim());
            int z = Integer.parseInt(parts[2].trim());
            int level = Math.clamp(Integer.parseInt(parts[3].trim()), 1, 10);
            ArcTheme theme = ArcTheme.fromId(parts[4].trim());
            if (theme == null) {
                theme = ArcTheme.CLASSIC_CYAN;
            }
            UUID owner = null;
            if (parts.length >= 6 && !"none".equalsIgnoreCase(parts[5].trim())) {
                owner = UUID.fromString(parts[5].trim());
            }
            Material mat = Material.LIGHTNING_ROD;
            if (parts.length >= 7) {
                Material parsed = TeslaRodFactory.parseCarrier(parts[6].trim());
                if (parsed != null) {
                    mat = parsed;
                }
            }
            return new TeslaPylon(worldId, x, y, z, level, theme, owner, mat);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
