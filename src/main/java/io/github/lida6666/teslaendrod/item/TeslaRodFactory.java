package io.github.lida6666.teslaendrod.item;

import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.keys.TeslaKeys;
import io.github.lida6666.teslaendrod.model.ArcMode;
import io.github.lida6666.teslaendrod.model.ArcTheme;
import io.github.lida6666.teslaendrod.model.TeslaRodAttributes;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import io.papermc.paper.persistence.PersistentDataContainerView;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemRarity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

/**
 * 负责创建、识别和原位更新带 {@code teslaendrod:tesla_arc} 附魔与 PDC 属性的特斯拉避雷针（默认）与末地烛。
 */
public final class TeslaRodFactory {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final NumberFormat INT_FMT = NumberFormat.getIntegerInstance(Locale.US);

    private final PluginConfig config;

    public TeslaRodFactory(PluginConfig config) {
        this.config = config;
    }

    public static boolean isLightningRod(@Nullable Material mat) {
        if (mat == null) {
            return false;
        }
        return switch (mat) {
            case LIGHTNING_ROD,
                 EXPOSED_LIGHTNING_ROD,
                 WEATHERED_LIGHTNING_ROD,
                 OXIDIZED_LIGHTNING_ROD,
                 WAXED_LIGHTNING_ROD,
                 WAXED_EXPOSED_LIGHTNING_ROD,
                 WAXED_WEATHERED_LIGHTNING_ROD,
                 WAXED_OXIDIZED_LIGHTNING_ROD -> true;
            default -> false;
        };
    }

    public static boolean isSupportedCarrier(@Nullable Material mat) {
        return mat == Material.END_ROD || isLightningRod(mat);
    }

    public static @Nullable Material parseCarrier(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        return switch (normalized) {
            case "LIGHTNING_ROD" -> Material.LIGHTNING_ROD;
            case "EXPOSED_LIGHTNING_ROD" -> Material.EXPOSED_LIGHTNING_ROD;
            case "WEATHERED_LIGHTNING_ROD" -> Material.WEATHERED_LIGHTNING_ROD;
            case "OXIDIZED_LIGHTNING_ROD" -> Material.OXIDIZED_LIGHTNING_ROD;
            case "WAXED_LIGHTNING_ROD" -> Material.WAXED_LIGHTNING_ROD;
            case "WAXED_EXPOSED_LIGHTNING_ROD" -> Material.WAXED_EXPOSED_LIGHTNING_ROD;
            case "WAXED_WEATHERED_LIGHTNING_ROD" -> Material.WAXED_WEATHERED_LIGHTNING_ROD;
            case "WAXED_OXIDIZED_LIGHTNING_ROD" -> Material.WAXED_OXIDIZED_LIGHTNING_ROD;
            case "END_ROD" -> Material.END_ROD;
            default -> null;
        };
    }

    public @Nullable Enchantment getTeslaEnchantment() {
        return RegistryAccess.registryAccess()
                .getRegistry(RegistryKey.ENCHANTMENT)
                .get(TeslaKeys.TESLA_ARC_ENCHANTMENT);
    }

    public ItemStack createRod(int level, ArcMode mode, ArcTheme theme) {
        return createRod(Material.LIGHTNING_ROD, level, mode, theme);
    }

    public ItemStack createRod(Material carrier, int level, ArcMode mode, ArcTheme theme) {
        Material safeCarrier = isSupportedCarrier(carrier) ? carrier : Material.LIGHTNING_ROD;
        ItemStack item = ItemStack.of(safeCarrier);
        updateRod(item, new TeslaRodAttributes(level, mode, theme));
        return item;
    }

    public boolean isTeslaRod(@Nullable ItemStack item) {
        if (item == null || !isSupportedCarrier(item.getType())) {
            return false;
        }
        PersistentDataContainerView pdc = item.getPersistentDataContainer();
        if (pdc.has(TeslaKeys.ITEM_MARKER, PersistentDataType.BYTE)) {
            return true;
        }
        Enchantment enchant = getTeslaEnchantment();
        return enchant != null && item.getEnchantmentLevel(enchant) > 0;
    }

    public TeslaRodAttributes readAttributes(ItemStack item) {
        PersistentDataContainerView pdc = item.getPersistentDataContainer();
        Enchantment enchant = getTeslaEnchantment();
        int enchantLevel = enchant != null ? item.getEnchantmentLevel(enchant) : 0;

        int level = pdc.getOrDefault(TeslaKeys.ITEM_LEVEL, PersistentDataType.INTEGER, Math.max(1, enchantLevel));
        if (enchantLevel > 0 && !pdc.has(TeslaKeys.ITEM_MARKER, PersistentDataType.BYTE)) {
            level = enchantLevel;
        }
        ArcMode mode = ArcMode.fromId(pdc.get(TeslaKeys.ITEM_MODE, PersistentDataType.STRING));
        ArcTheme theme = ArcTheme.fromId(pdc.get(TeslaKeys.ITEM_THEME, PersistentDataType.STRING));
        return new TeslaRodAttributes(level, mode, theme);
    }

    public void updateRod(ItemStack item, TeslaRodAttributes attrs) {
        item.setData(DataComponentTypes.MAX_STACK_SIZE, 1);
        item.setData(DataComponentTypes.RARITY, ItemRarity.EPIC);
        item.setData(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);

        Enchantment enchant = getTeslaEnchantment();
        if (enchant != null) {
            item.addUnsafeEnchantment(enchant, attrs.level());
        }

        item.editPersistentDataContainer(pdc -> {
            pdc.set(TeslaKeys.ITEM_MARKER, PersistentDataType.BYTE, (byte) 1);
            pdc.set(TeslaKeys.ITEM_LEVEL, PersistentDataType.INTEGER, attrs.level());
            pdc.set(TeslaKeys.ITEM_MODE, PersistentDataType.STRING, attrs.mode().id());
            pdc.set(TeslaKeys.ITEM_THEME, PersistentDataType.STRING, attrs.theme().id());
            pdc.set(TeslaKeys.ITEM_VOLTAGE_KV, PersistentDataType.INTEGER, attrs.voltageKv());
        });

        boolean lightningRod = isLightningRod(item.getType());
        String carrierTitle = lightningRod ? "⚡ 特斯拉电弧避雷针" : "⚡ 特斯拉电弧末地烛";
        String placeHint = lightningRod ? "放置防御避雷针 (每秒攻击范围内敌人)" : "放置防御电塔 (每秒攻击范围内敌人)";

        ArcTheme theme = attrs.theme();
        Component customName = MM.deserialize(
                "<bold><gradient:" + theme.gradientStartHex() + ":" + theme.gradientEndHex()
                        + ">" + carrierTitle + "</gradient></bold> <dark_gray>[</dark_gray><white>Lv."
                        + attrs.level() + "</white><dark_gray>]</dark_gray>"
        ).decoration(TextDecoration.ITALIC, false);
        item.setData(DataComponentTypes.CUSTOM_NAME, customName);

        String voltageStr = INT_FMT.format(attrs.voltageKv()) + " kV";
        String rangeStr = String.format(Locale.US, "%.0f", attrs.effectiveRange(config)) + " 格";
        String chainStr = attrs.effectiveMaxChains(config) + " 目标";

        List<Component> lore = List.of(
                line("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"),
                line("<gray>高压输出: <gradient:" + theme.gradientStartHex() + ":" + theme.gradientEndHex()
                        + ">" + voltageStr + "</gradient></gray>"),
                line("<gray>附魔等级: <aqua>" + toRoman(attrs.level()) + " (" + attrs.level() + ")</aqua></gray>"),
                line("<gray>放电模式: " + attrs.mode().miniMessageTag() + "</gray>"),
                line("<gray>视觉主题: <gradient:" + theme.gradientStartHex() + ":" + theme.gradientEndHex()
                        + ">" + theme.displayName() + "</gradient></gray>"),
                line("<gray>有效射程: <white>" + rangeStr + "</white>  <dark_gray>|</dark_gray>  连锁: <white>" + chainStr + "</white></gray>"),
                line("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"),
                line("<yellow>▸ 右键</yellow> <gray>释放当前模式 / 开关持续电弧</gray>"),
                line("<yellow>▸ 左键</yellow> <gray>瞬发高压鞭击电弧</gray>"),
                line("<yellow>▸ Shift + 左键</yellow> <gray>切换放电模式</gray>"),
                line("<yellow>▸ Shift + 右键空气</yellow> <gray>切换视觉配色</gray>"),
                line("<yellow>▸ Shift + 右键方块</yellow> <gray>" + placeHint + "</gray>")
        );
        item.setData(DataComponentTypes.LORE, ItemLore.lore(lore));
    }

    private static Component line(String miniMessage) {
        return MM.deserialize(miniMessage).decoration(TextDecoration.ITALIC, false);
    }

    private static String toRoman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            case 6 -> "VI";
            case 7 -> "VII";
            case 8 -> "VIII";
            case 9 -> "IX";
            case 10 -> "X";
            default -> String.valueOf(n);
        };
    }
}
