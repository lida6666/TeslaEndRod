package io.github.lida6666.teslaendrod.model;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Locale;

/**
 * 特斯拉电弧末地烛的四种放电模式。
 */
public enum ArcMode {

    CONTINUOUS(
            "continuous",
            "持续电弧",
            "<aqua>持续电弧</aqua>",
            "右键开关 20TPS 持续等离子束并自动连锁导电"
    ),
    CHAIN_STORM(
            "chain_storm",
            "连锁风暴",
            "<light_purple>连锁风暴</light_purple>",
            "三股编织高压电弧，逐帧向周围大范围连锁扩散"
    ),
    TESLA_NOVA(
            "tesla_nova",
            "特斯拉新星",
            "<gold>特斯拉新星</gold>",
            "0.4s 电磁内爆蓄力后引爆 360° 球形特斯拉电牢"
    ),
    OVERCHARGE_BEAM(
            "overcharge_beam",
            "超导过载",
            "<red>超导过载</red>",
            "三螺旋超导主束 + Radial 分叉 + 音爆冲击波环"
    );

    private final String id;
    private final String displayName;
    private final String miniMessageTag;
    private final String shortHint;

    ArcMode(String id, String displayName, String miniMessageTag, String shortHint) {
        this.id = id;
        this.displayName = displayName;
        this.miniMessageTag = miniMessageTag;
        this.shortHint = shortHint;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String miniMessageTag() {
        return miniMessageTag;
    }

    public String shortHint() {
        return shortHint;
    }

    public ArcMode next() {
        ArcMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static @Nullable ArcMode fromId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        return Arrays.stream(values())
                .filter(m -> m.id.equals(normalized) || m.name().toLowerCase(Locale.ROOT).equals(normalized))
                .findFirst()
                .orElse(null);
    }
}
