package io.github.lida6666.teslaendrod;

import io.github.lida6666.teslaendrod.keys.TeslaKeys;
import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.data.EnchantmentRegistryEntry;
import io.papermc.paper.registry.event.RegistryEvents;
import io.papermc.paper.registry.keys.ItemTypeKeys;
import io.papermc.paper.registry.set.RegistryKeySet;
import io.papermc.paper.registry.set.RegistrySet;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemType;

/**
 * Paper 插件引导器：在注册表冻结前注册原版级自定义附魔 {@code teslaendrod:tesla_arc}。
 * 使用 {@link RegistryEvents#ENCHANTMENT} 保证兼容 Paper 26.1.2 / 26.2 / 26.3 / 26.4+。
 * 仅支持末地烛（{@code END_ROD}）载体。
 */
public final class TeslaEndRodBootstrap implements PluginBootstrap {

    @Override
    public void bootstrap(final BootstrapContext context) {
        final RegistryKeySet<ItemType> supportedCarriers = RegistrySet.keySet(
                RegistryKey.ITEM,
                ItemTypeKeys.END_ROD
        );

        context.getLifecycleManager().registerEventHandler(
                RegistryEvents.ENCHANTMENT.compose(),
                event -> event.registry().register(
                        TeslaKeys.TESLA_ARC_ENCHANTMENT,
                        builder -> builder
                                .description(Component.text("特斯拉电弧", TextColor.color(0x55E8FF)))
                                .supportedItems(supportedCarriers)
                                .primaryItems(supportedCarriers)
                                .anvilCost(2)
                                .maxLevel(5)
                                .weight(5)
                                .minimumCost(EnchantmentRegistryEntry.EnchantmentCost.of(15, 9))
                                .maximumCost(EnchantmentRegistryEntry.EnchantmentCost.of(45, 9))
                                .activeSlots(EquipmentSlotGroup.HAND)
                )
        );
    }
}
