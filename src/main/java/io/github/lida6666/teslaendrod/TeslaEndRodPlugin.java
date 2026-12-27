package io.github.lida6666.teslaendrod;

import io.github.lida6666.teslaendrod.combat.ShockStatusManager;
import io.github.lida6666.teslaendrod.combat.TeslaDischargeEngine;
import io.github.lida6666.teslaendrod.command.TeslaCommand;
import io.github.lida6666.teslaendrod.config.PerformanceGuard;
import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.item.TeslaRodFactory;
import io.github.lida6666.teslaendrod.listener.TeslaPylonListener;
import io.github.lida6666.teslaendrod.listener.TeslaRodListener;
import io.github.lida6666.teslaendrod.model.TeslaRodAttributes;
import io.github.lida6666.teslaendrod.pylon.TeslaPylonManager;
import io.github.lida6666.teslaendrod.visual.DisplayEntityManager;
import io.github.lida6666.teslaendrod.visual.TeslaArcRenderer;
import io.github.lida6666.teslaendrod.visual.TeslaSoundEngine;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * TeslaEndRod 主插件类：协调 20-TPS 全局特效/战斗循环、TPS 自动保护、指令注册与关服零残留清理。
 */
public final class TeslaEndRodPlugin extends JavaPlugin {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private PluginConfig pluginConfig;
    private PerformanceGuard performanceGuard;
    private TeslaRodFactory rodFactory;
    private DisplayEntityManager displayManager;
    private TeslaSoundEngine soundEngine;
    private TeslaArcRenderer arcRenderer;
    private ShockStatusManager shockStatusManager;
    private TeslaDischargeEngine dischargeEngine;
    private TeslaPylonManager pylonManager;
    private TeslaRodListener rodListener;
    private BukkitTask mainLoopTask;
    private long tickCounter;

    @Override
    public void onEnable() {
        this.pluginConfig = new PluginConfig(this);
        this.performanceGuard = new PerformanceGuard(pluginConfig);
        this.rodFactory = new TeslaRodFactory(pluginConfig);
        this.displayManager = new DisplayEntityManager(pluginConfig, performanceGuard);
        this.soundEngine = new TeslaSoundEngine(pluginConfig);
        this.arcRenderer = new TeslaArcRenderer(pluginConfig, performanceGuard, displayManager);
        this.shockStatusManager = new ShockStatusManager(pluginConfig, performanceGuard, arcRenderer, soundEngine);
        this.dischargeEngine = new TeslaDischargeEngine(this, pluginConfig, arcRenderer, soundEngine, shockStatusManager);
        this.pylonManager = new TeslaPylonManager(pluginConfig, performanceGuard, arcRenderer, soundEngine, dischargeEngine, shockStatusManager);
        this.rodListener = new TeslaRodListener(pluginConfig, rodFactory, dischargeEngine, arcRenderer, soundEngine);

        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(rodListener, this);
        pm.registerEvents(new TeslaPylonListener(pluginConfig, rodFactory, pylonManager), this);

        TeslaCommand command = new TeslaCommand(
                pluginConfig,
                performanceGuard,
                rodFactory,
                arcRenderer,
                displayManager,
                pylonManager,
                soundEngine,
                this::clearRuntimeEffects
        );
        this.getLifecycleManager().registerEventHandler(
                LifecycleEvents.COMMANDS,
                event -> command.register(event.registrar())
        );

        pylonManager.loadAllCurrentlyLoadedChunks();

        this.mainLoopTask = Bukkit.getScheduler().runTaskTimer(this, this::tick, 1L, 1L);

        boolean enchantOk = rodFactory.getTeslaEnchantment() != null;
        getLogger().info("TeslaEndRod v" + getPluginMeta().getVersion() + " 已启用！性能档位: "
                + pluginConfig.profile().id() + " | 自定义附魔状态: " + (enchantOk ? "已注册" : "PDC降级模式"));
    }

    @Override
    public void onDisable() {
        if (mainLoopTask != null) {
            mainLoopTask.cancel();
            mainLoopTask = null;
        }
        int removed = clearRuntimeEffects();
        getLogger().info("TeslaEndRod 已卸载，已清理临时 3D Display 实体数量: " + removed);
    }

    private void tick() {
        tickCounter++;
        performanceGuard.tick(tickCounter);
        arcRenderer.beginTick();
        rodListener.setCurrentTick(tickCounter);
        displayManager.setCurrentTick(tickCounter);

        // 1. 持续电弧流放电
        Iterator<Map.Entry<UUID, EquipmentSlot>> streamIt = rodListener.streamingPlayers().entrySet().iterator();
        while (streamIt.hasNext()) {
            Map.Entry<UUID, EquipmentSlot> entry = streamIt.next();
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || !player.isOnline() || player.isDead()) {
                dischargeEngine.clearStreamState(entry.getKey());
                streamIt.remove();
                continue;
            }
            EquipmentSlot hand = entry.getValue();
            ItemStack item = hand == EquipmentSlot.HAND
                    ? player.getInventory().getItemInMainHand()
                    : player.getInventory().getItemInOffHand();
            if (!rodFactory.isTeslaRod(item)) {
                dischargeEngine.clearStreamState(entry.getKey());
                streamIt.remove();
                continue;
            }
            TeslaRodAttributes attrs = rodFactory.readAttributes(item);
            dischargeEngine.tickContinuousStream(player, hand, attrs, tickCounter);
            if (tickCounter % 8 == 0) {
                var locked = dischargeEngine.getLockedTarget(player);
                if (locked != null) {
                    int hp = (int) Math.ceil(locked.getHealth());
                    int maxHp = (int) Math.ceil(locked.getMaxHealth());
                    player.sendActionBar(MM.deserialize(
                            "<aqua>⚡ 持续电弧</aqua> <yellow>[锁定: " + locked.getName()
                                    + " ❤ " + hp + "/" + maxHp + "]</yellow> <dark_gray>·</dark_gray> <gray>右键断开</gray>"
                    ));
                } else {
                    String aimHint = pluginConfig.autoAimEnabled() ? "自动索敌就绪" : "直瞄模式";
                    player.sendActionBar(MM.deserialize(
                            "<aqua>⚡ 持续电弧</aqua> <gray>[" + aimHint + "]</gray> <dark_gray>·</dark_gray> <gray>右键断开</gray>"
                    ));
                }
            }
        }

        // 2. 手持杖尖常驻电晕火花（降频至每 4 tick，且不遮挡施法者本人视线）
        if (pluginConfig.enableHandCorona() && tickCounter % 4 == 0 && performanceGuard.allowDecorativeEffects()) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (rodListener.streamingPlayers().containsKey(player.getUniqueId())) {
                    continue;
                }
                EquipmentSlot hand = null;
                ItemStack main = player.getInventory().getItemInMainHand();
                ItemStack off = player.getInventory().getItemInOffHand();
                if (rodFactory.isTeslaRod(main)) {
                    hand = EquipmentSlot.HAND;
                } else if (rodFactory.isTeslaRod(off)) {
                    hand = EquipmentSlot.OFF_HAND;
                }
                if (hand != null) {
                    ItemStack rod = hand == EquipmentSlot.HAND ? main : off;
                    TeslaRodAttributes attrs = rodFactory.readAttributes(rod);
                    arcRenderer.renderHandCorona(
                            player.getWorld(),
                            player,
                            dischargeEngine.computeHandTip(player, hand),
                            attrs.theme(),
                            attrs.level(),
                            tickCounter
                    );
                }
            }
        }

        // 3. 多 tick 余晖演化
        arcRenderer.tick(tickCounter);

        // 4. 触电窜动电弧与地面电离余烬
        shockStatusManager.tick(tickCounter);

        // 5. 特斯拉末地烛电塔
        pylonManager.tick(tickCounter);

        // 6. 3D Display 缩细插值与到期回收
        displayManager.tick(tickCounter);
    }

    private int clearRuntimeEffects() {
        rodListener.clearAll();
        dischargeEngine.clearAll();
        arcRenderer.clearAll();
        shockStatusManager.clearAll();
        return displayManager.cleanupAll();
    }
}
