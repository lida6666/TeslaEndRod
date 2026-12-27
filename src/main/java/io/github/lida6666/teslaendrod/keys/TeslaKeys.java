package io.github.lida6666.teslaendrod.keys;

import io.papermc.paper.registry.TypedKey;
import io.papermc.paper.registry.keys.EnchantmentKeys;
import net.kyori.adventure.key.Key;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;

/**
 * 集中管理插件使用的自定义附魔注册键与 PDC 键名。
 */
public final class TeslaKeys {

    public static final String NAMESPACE = "teslaendrod";

    public static final TypedKey<Enchantment> TESLA_ARC_ENCHANTMENT =
            EnchantmentKeys.create(Key.key(NAMESPACE, "tesla_arc"));

    public static final NamespacedKey ITEM_MARKER = new NamespacedKey(NAMESPACE, "tesla_rod");
    public static final NamespacedKey ITEM_LEVEL = new NamespacedKey(NAMESPACE, "tesla_level");
    public static final NamespacedKey ITEM_MODE = new NamespacedKey(NAMESPACE, "tesla_mode");
    public static final NamespacedKey ITEM_THEME = new NamespacedKey(NAMESPACE, "tesla_theme");
    public static final NamespacedKey ITEM_VOLTAGE_KV = new NamespacedKey(NAMESPACE, "tesla_voltage_kv");

    /** 标记所有插件生成的临时 Display 实体，避免清理误伤其他插件或建筑展示实体。 */
    public static final NamespacedKey TEMP_DISPLAY_TAG = new NamespacedKey(NAMESPACE, "temp_display");

    /** 持久化保存在区块 PDC 中的特斯拉电塔坐标数据。 */
    public static final NamespacedKey CHUNK_PYLONS = new NamespacedKey(NAMESPACE, "chunk_pylons");

    private TeslaKeys() {
    }
}
