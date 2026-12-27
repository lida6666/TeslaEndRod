package io.github.lida6666.teslaendrod.visual;

import io.github.lida6666.teslaendrod.config.PerformanceGuard;
import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.keys.TeslaKeys;
import io.github.lida6666.teslaendrod.math.ArcGeometry;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 统一管理插件生成的所有临时 3D {@link BlockDisplay} 等离子段实体。
 * <p>
 * 针对 2h2g / -Xmx1G 服务端优化：
 * <ul>
 *     <li>全局实体硬上限（{@link PluginConfig#maxActiveDisplays()}）与 TPS 自动降级熔断</li>
 *     <li>{@link BlockData} 全局材质缓存，避免高频 {@code createBlockData()} 分配</li>
 *     <li>O(1) swap-and-pop 回收，缩短主循环耗时与 GC 压力</li>
 *     <li>下调 {@code viewRange = 1.0f}（64 格），大幅降低实体追踪发包带宽</li>
 * </ul>
 */
public final class DisplayEntityManager {

    private static final class TrackedDisplay {
        final BlockDisplay entity;
        final long spawnTick;
        final long expiresAtTick;
        final @Nullable Matrix4f shrinkTargetMatrix;
        boolean shrinkApplied;

        TrackedDisplay(
                BlockDisplay entity,
                long spawnTick,
                long expiresAtTick,
                @Nullable Matrix4f shrinkTargetMatrix
        ) {
            this.entity = entity;
            this.spawnTick = spawnTick;
            this.expiresAtTick = expiresAtTick;
            this.shrinkTargetMatrix = shrinkTargetMatrix;
        }
    }

    private final PluginConfig config;
    private final PerformanceGuard guard;
    private final List<TrackedDisplay> tracked = new ArrayList<>();
    private final Map<Material, BlockData> blockDataCache = new EnumMap<>(Material.class);
    private long currentTick;
    private long throttledDisplays;

    public DisplayEntityManager(PluginConfig config, PerformanceGuard guard) {
        this.config = config;
        this.guard = guard;
    }

    public void setCurrentTick(long currentTick) {
        this.currentTick = currentTick;
    }

    public int activeCount() {
        return tracked.size();
    }

    public long throttledDisplays() {
        return throttledDisplays;
    }

    public BlockData getBlockData(Material material) {
        return blockDataCache.computeIfAbsent(material, Material::createBlockData);
    }

    public @Nullable BlockDisplay spawnBeamSegment(
            World world,
            Vector3f start,
            Vector3f end,
            float thickness,
            BlockData blockData,
            boolean glowing,
            @Nullable Color glowColor,
            int ttlTicks,
            boolean shrinkFade
    ) {
        if (!guard.allowDisplaySpawn() || tracked.size() >= config.maxActiveDisplays()) {
            throttledDisplays++;
            return null;
        }

        Matrix4f initialMat = ArcGeometry.computeBeamMatrix(start, end, thickness);
        if (initialMat == null) {
            return null;
        }
        int safeTtl = Math.max(1, ttlTicks);
        Matrix4f shrinkMat = (shrinkFade && safeTtl > 2)
                ? ArcGeometry.computeBeamMatrix(start, end, Math.max(0.004f, thickness * 0.12f))
                : null;

        Location loc = new Location(world, start.x, start.y, start.z, 0f, 0f);
        BlockDisplay display = world.spawn(loc, BlockDisplay.class, entity -> {
            entity.setBlock(blockData);
            entity.setTransformationMatrix(initialMat);
            entity.setBrightness(new Display.Brightness(15, 15));
            entity.setShadowRadius(0f);
            entity.setShadowStrength(0f);
            entity.setViewRange(1.0f);
            entity.setPersistent(false);
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setGlowing(glowing);
            if (glowing && glowColor != null) {
                entity.setGlowColorOverride(glowColor);
            }
            entity.getPersistentDataContainer().set(TeslaKeys.TEMP_DISPLAY_TAG, PersistentDataType.BYTE, (byte) 1);
        });

        tracked.add(new TrackedDisplay(display, currentTick, currentTick + safeTtl, shrinkMat));
        return display;
    }

    public void tick(long tick) {
        this.currentTick = tick;
        for (int i = tracked.size() - 1; i >= 0; i--) {
            TrackedDisplay item = tracked.get(i);
            if (!item.entity.isValid() || tick >= item.expiresAtTick) {
                if (item.entity.isValid()) {
                    item.entity.remove();
                }
                int last = tracked.size() - 1;
                if (i != last) {
                    tracked.set(i, tracked.get(last));
                }
                tracked.remove(last);
                continue;
            }
            if (!item.shrinkApplied && item.shrinkTargetMatrix != null && tick >= item.spawnTick + 1) {
                int remaining = (int) Math.max(1, item.expiresAtTick - tick);
                item.entity.setInterpolationDelay(0);
                item.entity.setInterpolationDuration(remaining);
                item.entity.setTransformationMatrix(item.shrinkTargetMatrix);
                item.shrinkApplied = true;
            }
        }
    }

    /**
     * 清理全部已跟踪实体，并扫描所有已加载世界移除带插件临时标记的孤儿 Display 实体。
     */
    public int cleanupAll() {
        int removed = 0;
        for (TrackedDisplay item : tracked) {
            if (item.entity.isValid()) {
                item.entity.remove();
                removed++;
            }
        }
        tracked.clear();

        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntitiesByClass(BlockDisplay.class)) {
                if (entity.getPersistentDataContainer().has(TeslaKeys.TEMP_DISPLAY_TAG, PersistentDataType.BYTE)) {
                    entity.remove();
                    removed++;
                }
            }
        }
        return removed;
    }
}
