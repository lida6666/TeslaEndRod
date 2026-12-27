package io.github.lida6666.teslaendrod.listener;

import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.item.TeslaRodFactory;
import io.github.lida6666.teslaendrod.model.ArcMode;
import io.github.lida6666.teslaendrod.model.TeslaRodAttributes;
import io.github.lida6666.teslaendrod.pylon.TeslaPylon;
import io.github.lida6666.teslaendrod.pylon.TeslaPylonManager;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * 监听特斯拉末地烛电塔的放置、破坏、爆炸、活塞保护与区块加载/卸载事件。
 */
public final class TeslaPylonListener implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final PluginConfig config;
    private final TeslaRodFactory factory;
    private final TeslaPylonManager pylonManager;

    public TeslaPylonListener(PluginConfig config, TeslaRodFactory factory, TeslaPylonManager pylonManager) {
        this.config = config;
        this.factory = factory;
        this.pylonManager = pylonManager;
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        pylonManager.loadChunk(event.getChunk());
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        pylonManager.unloadChunk(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        ItemStack handItem = event.getItemInHand();
        if (!factory.isTeslaRod(handItem)) {
            return;
        }
        TeslaRodAttributes attrs = factory.readAttributes(handItem);
        pylonManager.registerPylon(event.getBlockPlaced(), attrs.level(), attrs.theme(), event.getPlayer().getUniqueId());
        String rangeStr = String.format(Locale.US, "%.0f", attrs.effectiveRange(config));
        String secStr = String.format(Locale.US, "%.1f", config.pylonAttackIntervalTicks() / 20.0);
        event.getPlayer().sendActionBar(MM.deserialize(
                "<aqua>⚡ 已部署特斯拉电塔 </aqua><white>[Lv." + attrs.level()
                        + "]</white> <dark_gray>|</dark_gray> <gray>" + rangeStr + "格内每" + secStr + "秒自动攻击敌人</gray>"
        ));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        TeslaPylon removed = pylonManager.removePylon(block);
        if (removed == null) {
            return;
        }
        event.setDropItems(false);
        if (event.getPlayer().getGameMode() != GameMode.CREATIVE) {
            dropRestoredRod(block, removed);
        }
        event.getPlayer().sendActionBar(MM.deserialize("<gray>⚡ 特斯拉电塔已回收</gray>"));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        handleExplosionBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        handleExplosionBlocks(event.blockList());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            if (pylonManager.getPylon(block) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            if (pylonManager.getPylon(block) != null) {
                event.setCancelled(true);
                return;
            }
        }
    }

    private void handleExplosionBlocks(List<Block> blocks) {
        Iterator<Block> it = blocks.iterator();
        while (it.hasNext()) {
            Block block = it.next();
            TeslaPylon removed = pylonManager.removePylon(block);
            if (removed != null) {
                it.remove();
                block.setType(Material.AIR);
                dropRestoredRod(block, removed);
            }
        }
    }

    private void dropRestoredRod(Block block, TeslaPylon pylon) {
        ItemStack restored = factory.createRod(pylon.level(), ArcMode.CONTINUOUS, pylon.theme());
        Location dropLoc = block.getLocation().add(0.5, 0.5, 0.5);
        block.getWorld().dropItemNaturally(dropLoc, restored);
    }
}
