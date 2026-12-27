package io.github.lida6666.teslaendrod.model;

import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.pylon.PylonTargetingMath;

/**
 * 封装一支特斯拉电弧末地烛的核心属性。
 */
public record TeslaRodAttributes(int level, ArcMode mode, ArcTheme theme) {

    public TeslaRodAttributes {
        level = Math.clamp(level, 1, 10);
        if (mode == null) {
            mode = ArcMode.CONTINUOUS;
        }
        if (theme == null) {
            theme = ArcTheme.CLASSIC_CYAN;
        }
    }

    /** 电压参数（千伏 kV），Lv1 = 500 kV，Lv3 = 1,500 kV，Lv5 = 2,500 kV，Lv10 = 10,000 kV。 */
    public int voltageKv() {
        return level <= 5 ? level * 500 : 2500 + (level - 5) * 1500;
    }

    public double effectiveRange(PluginConfig config) {
        return PylonTargetingMath.effectiveRange(config.baseRange(), config.rangePerLevel(), level);
    }

    public int effectiveMaxChains(PluginConfig config) {
        return config.baseChainTargets() + (level - 1) * config.chainTargetsPerLevel();
    }

    public double damageMultiplier(PluginConfig config) {
        return 1.0 + (level - 1) * config.damageLevelMultiplier();
    }

    public TeslaRodAttributes withMode(ArcMode newMode) {
        return new TeslaRodAttributes(level, newMode, theme);
    }

    public TeslaRodAttributes withTheme(ArcTheme newTheme) {
        return new TeslaRodAttributes(level, mode, newTheme);
    }

    public TeslaRodAttributes withLevel(int newLevel) {
        return new TeslaRodAttributes(newLevel, mode, theme);
    }
}
