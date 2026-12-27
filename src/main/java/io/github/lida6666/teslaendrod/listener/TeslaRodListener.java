package io.github.lida6666.teslaendrod.listener;

import io.github.lida6666.teslaendrod.combat.TeslaDischargeEngine;
import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.item.TeslaRodFactory;
import io.github.lida6666.teslaendrod.model.ArcMode;
import io.github.lida6666.teslaendrod.model.ArcTheme;
import io.github.lida6666.teslaendrod.model.TeslaRodAttributes;
import io.github.lida6666.teslaendrod.visual.TeslaArcRenderer;
import io.github.lida6666.teslaendrod.visual.TeslaSoundEngine;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 处理手持特斯拉电弧避雷针 / 末地烛的交互事件、实体左键攻击触发、持续放电防抖开关、模式/配色切换及冷却控制。
 */
public final class TeslaRodListener implements Listener {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final int STREAM_TOGGLE_DEBOUNCE_TICKS = 6;

    private final PluginConfig config;
    private final TeslaRodFactory factory;
    private final TeslaDischargeEngine dischargeEngine;
    private final TeslaArcRenderer renderer;
    private final TeslaSoundEngine soundEngine;

    private final Map<UUID, EquipmentSlot> streamingPlayers = new HashMap<>();
    private final Map<UUID, Long> cooldownUntilTick = new HashMap<>();
    private final Map<UUID, Long> lastToggleTick = new HashMap<>();
    private long currentTick;

    public TeslaRodListener(
            PluginConfig config,
            TeslaRodFactory factory,
            TeslaDischargeEngine dischargeEngine,
            TeslaArcRenderer renderer,
            TeslaSoundEngine soundEngine
    ) {
        this.config = config;
        this.factory = factory;
        this.dischargeEngine = dischargeEngine;
        this.renderer = renderer;
        this.soundEngine = soundEngine;
    }

    public void setCurrentTick(long currentTick) {
        this.currentTick = currentTick;
    }

    public Map<UUID, EquipmentSlot> streamingPlayers() {
        return streamingPlayers;
    }

    public void stopStreaming(Player player) {
        if (streamingPlayers.remove(player.getUniqueId()) != null) {
            dischargeEngine.clearStreamState(player.getUniqueId());
        }
    }

    public void clearAll() {
        streamingPlayers.clear();
        cooldownUntilTick.clear();
        lastToggleTick.clear();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        EquipmentSlot hand = event.getHand();
        if (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (!factory.isTeslaRod(item)) {
            return;
        }
        // 主手持有特斯拉武器时，忽略副手事件防止双重触发
        if (hand == EquipmentSlot.OFF_HAND && factory.isTeslaRod(player.getInventory().getItemInMainHand())) {
            return;
        }
        if (!player.hasPermission("teslaendrod.use")) {
            event.setCancelled(true);
            player.sendActionBar(MM.deserialize("<red>你没有使用特斯拉电弧武器的权限</red>"));
            return;
        }

        Action action = event.getAction();
        boolean sneaking = player.isSneaking();
        TeslaRodAttributes attrs = factory.readAttributes(item);

        // Shift + 左键：切换放电模式
        if (sneaking && (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK)) {
            event.setCancelled(true);
            cycleMode(player, item, attrs);
            return;
        }

        // Shift + 右键空气：切换视觉主题配色
        if (sneaking && action == Action.RIGHT_CLICK_AIR) {
            event.setCancelled(true);
            ArcTheme nextTheme = attrs.theme().next();
            factory.updateRod(item, attrs.withTheme(nextTheme));
            soundEngine.playSwitchChime(player, 1.75f);
            if (config.enableColoredFlashes()) {
                Vector3f tip = dischargeEngine.computeHandTip(player, hand);
                renderer.spawnParticle(
                        player.getWorld(),
                        renderer.collectReceivers(player.getWorld(), tip.x, tip.y, tip.z),
                        Particle.FLASH,
                        tip.x, tip.y, tip.z, 1, 0, 0, 0, 0,
                        nextTheme.sampleFlashColor(0.2),
                        true
                );
            }
            player.sendActionBar(MM.deserialize(
                    "<gray>✦ 视觉主题切换为: </gray><bold><gradient:" + nextTheme.gradientStartHex()
                            + ":" + nextTheme.gradientEndHex() + ">" + nextTheme.displayName() + "</gradient></bold>"
            ));
            return;
        }

        // Shift + 右键方块：允许放置为特斯拉避雷针 / 线圈电塔
        if (sneaking && action == Action.RIGHT_CLICK_BLOCK) {
            stopStreaming(player);
            if (!config.pylonEnabled() || !player.hasPermission("teslaendrod.place")) {
                event.setCancelled(true);
                player.sendActionBar(MM.deserialize("<red>当前无法放置特斯拉电塔</red>"));
            }
            return;
        }

        // 普通右键：始终取消方块放置并释放当前模式 / 开关持续电弧
        if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            event.setCancelled(true);
            switch (attrs.mode()) {
                case CONTINUOUS -> toggleStream(player, hand, attrs);
                case CHAIN_STORM -> {
                    if (tryConsumeCooldown(player, config.cooldownChainStorm(), "连锁风暴")) {
                        dischargeEngine.fireChainStorm(player, hand, attrs);
                    }
                }
                case TESLA_NOVA -> {
                    if (tryConsumeCooldown(player, config.cooldownTeslaNova(), "特斯拉新星")) {
                        dischargeEngine.fireTeslaNova(player, hand, attrs);
                    }
                }
                case OVERCHARGE_BEAM -> {
                    if (tryConsumeCooldown(player, config.cooldownOverchargeBeam(), "超导过载")) {
                        dischargeEngine.fireOverchargeBeam(player, hand, attrs);
                    }
                }
            }
            return;
        }

        // 普通左键：瞬发高压鞭击电弧
        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            event.setCancelled(true);
            if (tryConsumeCooldown(player, config.cooldownSnap(), "瞬发鞭击")) {
                dischargeEngine.fireQuickSnap(player, hand, attrs);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
            return;
        }
        if (!(event.getDamager() instanceof Player player)) {
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!factory.isTeslaRod(held)) {
            return;
        }
        if (!player.hasPermission("teslaendrod.use")) {
            event.setCancelled(true);
            player.sendActionBar(MM.deserialize("<red>你没有使用特斯拉电弧武器的权限</red>"));
            return;
        }
        TeslaRodAttributes attrs = factory.readAttributes(held);
        if (player.isSneaking()) {
            event.setCancelled(true);
            cycleMode(player, held, attrs);
            return;
        }
        if (tryConsumeCooldown(player, config.cooldownSnap(), "瞬发鞭击")) {
            dischargeEngine.fireQuickSnap(player, EquipmentSlot.HAND, attrs);
        }
    }

    private void cycleMode(Player player, ItemStack item, TeslaRodAttributes attrs) {
        ArcMode nextMode = attrs.mode().next();
        if (nextMode != ArcMode.CONTINUOUS) {
            stopStreaming(player);
        }
        factory.updateRod(item, attrs.withMode(nextMode));
        soundEngine.playSwitchChime(player, 1.4f + nextMode.ordinal() * 0.15f);
        player.sendActionBar(MM.deserialize(
                "<gray>⚡ 放电模式切换为: </gray><bold>" + nextMode.miniMessageTag()
                        + "</bold> <dark_gray>|</dark_gray> <gray>" + nextMode.shortHint() + "</gray>"
        ));
    }

    private void toggleStream(Player player, EquipmentSlot hand, TeslaRodAttributes attrs) {
        UUID id = player.getUniqueId();
        long last = lastToggleTick.getOrDefault(id, -100L);
        if ((currentTick - last) < STREAM_TOGGLE_DEBOUNCE_TICKS) {
            return;
        }
        lastToggleTick.put(id, currentTick);

        if (streamingPlayers.containsKey(id)) {
            stopStreaming(player);
            soundEngine.playSwitchChime(player, 0.9f);
            player.sendActionBar(MM.deserialize("<gray>⚡ 持续电弧已</gray><red>断开</red>"));
        } else {
            streamingPlayers.put(id, hand);
            soundEngine.playSnapCrack(player.getLocation());
            player.sendActionBar(MM.deserialize(
                    "<aqua>⚡ 持续电弧已</aqua><bold><green>开启</green></bold> <dark_gray>|</dark_gray> <gray>再次右键停止</gray>"
            ));
            Vector3f tip = dischargeEngine.computeHandTip(player, hand);
            if (config.enableColoredFlashes()) {
                renderer.spawnParticle(
                        player.getWorld(),
                        renderer.collectReceivers(player.getWorld(), tip.x, tip.y, tip.z),
                        Particle.FLASH,
                        tip.x, tip.y, tip.z, 1, 0, 0, 0, 0,
                        attrs.theme().sampleFlashColor(0.0),
                        true
                );
            }
        }
    }

    private boolean tryConsumeCooldown(Player player, int cooldownTicks, String skillName) {
        if (cooldownTicks <= 0) {
            return true;
        }
        UUID id = player.getUniqueId();
        long until = cooldownUntilTick.getOrDefault(id, 0L);
        if (currentTick < until) {
            double remainingSec = (until - currentTick) / 20.0;
            player.sendActionBar(MM.deserialize(
                    "<yellow>⚡ " + skillName + " 充能中: " + String.format("%.1f", remainingSec) + "s</yellow>"
            ));
            return false;
        }
        cooldownUntilTick.put(id, currentTick + cooldownTicks);
        return true;
    }

    @EventHandler
    public void onItemHeldChange(PlayerItemHeldEvent event) {
        stopStreaming(event.getPlayer());
    }

    @EventHandler
    public void onDropItem(PlayerDropItemEvent event) {
        stopStreaming(event.getPlayer());
    }

    @EventHandler
    public void onSwapHandItems(PlayerSwapHandItemsEvent event) {
        stopStreaming(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        stopStreaming(event.getPlayer());
        cooldownUntilTick.remove(event.getPlayer().getUniqueId());
        lastToggleTick.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        stopStreaming(event.getEntity());
    }
}
