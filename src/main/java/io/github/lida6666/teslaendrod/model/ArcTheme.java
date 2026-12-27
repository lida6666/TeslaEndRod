package io.github.lida6666.teslaendrod.model;

import org.bukkit.Color;
import org.bukkit.Material;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Locale;

/**
 * 六套高对比度特斯拉电弧视觉主题（含动态彩虹极光 PRISMATIC）。
 */
public enum ArcTheme {

    CLASSIC_CYAN(
            "classic_cyan",
            "经典蓝白",
            "#F5FDFF",
            "#37E1FF",
            Color.fromRGB(245, 253, 255),
            Color.fromRGB(55, 225, 255),
            Color.fromRGB(75, 70, 255),
            Color.fromRGB(115, 235, 255),
            Color.fromRGB(55, 225, 255),
            Material.WHITE_CONCRETE,
            Material.LIGHT_BLUE_STAINED_GLASS,
            false
    ),
    TESLA_VIOLET(
            "tesla_violet",
            "高压紫电",
            "#FAF0FF",
            "#BE46FF",
            Color.fromRGB(250, 240, 255),
            Color.fromRGB(190, 70, 255),
            Color.fromRGB(85, 0, 210),
            Color.fromRGB(205, 110, 255),
            Color.fromRGB(190, 70, 255),
            Material.WHITE_CONCRETE,
            Material.PURPLE_STAINED_GLASS,
            false
    ),
    CRIMSON_PLASMA(
            "crimson_plasma",
            "等离子红",
            "#FFF5F0",
            "#FF2D4B",
            Color.fromRGB(255, 245, 240),
            Color.fromRGB(255, 45, 75),
            Color.fromRGB(150, 0, 40),
            Color.fromRGB(255, 90, 105),
            Color.fromRGB(255, 45, 75),
            Material.WHITE_CONCRETE,
            Material.RED_STAINED_GLASS,
            false
    ),
    EMERALD_ION(
            "emerald_ion",
            "翡翠电磁",
            "#F0FFF8",
            "#1EFF9B",
            Color.fromRGB(240, 255, 248),
            Color.fromRGB(30, 255, 155),
            Color.fromRGB(0, 120, 115),
            Color.fromRGB(95, 255, 190),
            Color.fromRGB(30, 255, 155),
            Material.WHITE_CONCRETE,
            Material.LIME_STAINED_GLASS,
            false
    ),
    SOLAR_GOLD(
            "solar_gold",
            "鎏金圣雷",
            "#FFFDEB",
            "#FFCD23",
            Color.fromRGB(255, 253, 235),
            Color.fromRGB(255, 205, 35),
            Color.fromRGB(255, 95, 10),
            Color.fromRGB(255, 220, 95),
            Color.fromRGB(255, 205, 35),
            Material.WHITE_CONCRETE,
            Material.YELLOW_STAINED_GLASS,
            false
    ),
    PRISMATIC(
            "prismatic",
            "霓虹极光",
            "#FF7AE5",
            "#44F0FF",
            Color.fromRGB(255, 255, 255),
            Color.fromRGB(68, 240, 255),
            Color.fromRGB(255, 80, 220),
            Color.fromRGB(180, 245, 255),
            Color.fromRGB(120, 235, 255),
            Material.WHITE_CONCRETE,
            Material.CYAN_STAINED_GLASS,
            true
    );

    private static final Material[] RAINBOW_GLASS = {
            Material.RED_STAINED_GLASS,
            Material.ORANGE_STAINED_GLASS,
            Material.YELLOW_STAINED_GLASS,
            Material.LIME_STAINED_GLASS,
            Material.LIGHT_BLUE_STAINED_GLASS,
            Material.CYAN_STAINED_GLASS,
            Material.BLUE_STAINED_GLASS,
            Material.PURPLE_STAINED_GLASS,
            Material.MAGENTA_STAINED_GLASS
    };

    private final String id;
    private final String displayName;
    private final String gradientStartHex;
    private final String gradientEndHex;
    private final Color coreColor;
    private final Color midColor;
    private final Color outerColor;
    private final Color flashColor;
    private final Color glowColor;
    private final Material coreBlock;
    private final Material sheathBlock;
    private final boolean rainbow;

    ArcTheme(
            String id,
            String displayName,
            String gradientStartHex,
            String gradientEndHex,
            Color coreColor,
            Color midColor,
            Color outerColor,
            Color flashColor,
            Color glowColor,
            Material coreBlock,
            Material sheathBlock,
            boolean rainbow
    ) {
        this.id = id;
        this.displayName = displayName;
        this.gradientStartHex = gradientStartHex;
        this.gradientEndHex = gradientEndHex;
        this.coreColor = coreColor;
        this.midColor = midColor;
        this.outerColor = outerColor;
        this.flashColor = flashColor;
        this.glowColor = glowColor;
        this.coreBlock = coreBlock;
        this.sheathBlock = sheathBlock;
        this.rainbow = rainbow;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public String gradientStartHex() {
        return gradientStartHex;
    }

    public String gradientEndHex() {
        return gradientEndHex;
    }

    public Color coreColor() {
        return coreColor;
    }

    public Color midColor() {
        return midColor;
    }

    public Color outerColor() {
        return outerColor;
    }

    public Color flashColor() {
        return flashColor;
    }

    public Color glowColor() {
        return glowColor;
    }

    public Material coreBlock() {
        return coreBlock;
    }

    public Material sheathBlock() {
        return sheathBlock;
    }

    public boolean isRainbow() {
        return rainbow;
    }

    public Color sampleMidColor(double phase) {
        if (!rainbow) {
            return midColor;
        }
        return hsvToColor(positiveMod(phase, 1.0), 0.85, 1.0);
    }

    public Color sampleOuterColor(double phase) {
        if (!rainbow) {
            return outerColor;
        }
        return hsvToColor(positiveMod(phase + 0.14, 1.0), 0.95, 0.88);
    }

    public Color sampleFlashColor(double phase) {
        if (!rainbow) {
            return flashColor;
        }
        return hsvToColor(positiveMod(phase, 1.0), 0.65, 1.0);
    }

    public Color sampleGlowColor(double phase) {
        if (!rainbow) {
            return glowColor;
        }
        return hsvToColor(positiveMod(phase, 1.0), 0.80, 1.0);
    }

    public Material sampleSheathBlock(double phase) {
        if (!rainbow) {
            return sheathBlock;
        }
        int idx = (int) Math.floor(positiveMod(phase, 1.0) * RAINBOW_GLASS.length) % RAINBOW_GLASS.length;
        return RAINBOW_GLASS[idx];
    }

    public ArcTheme next() {
        ArcTheme[] values = values();
        return values[(ordinal() + 1) % values.length];
    }

    public static @Nullable ArcTheme fromId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        return Arrays.stream(values())
                .filter(t -> t.id.equals(normalized) || t.name().toLowerCase(Locale.ROOT).equals(normalized))
                .findFirst()
                .orElse(null);
    }

    private static double positiveMod(double value, double mod) {
        double r = value % mod;
        return r < 0 ? r + mod : r;
    }

    private static Color hsvToColor(double hue, double saturation, double brightness) {
        double h = (hue % 1.0) * 6.0;
        int sector = (int) Math.floor(h);
        double f = h - sector;
        double p = brightness * (1.0 - saturation);
        double q = brightness * (1.0 - f * saturation);
        double t = brightness * (1.0 - (1.0 - f) * saturation);

        double r, g, b;
        switch (sector % 6) {
            case 0 -> { r = brightness; g = t; b = p; }
            case 1 -> { r = q; g = brightness; b = p; }
            case 2 -> { r = p; g = brightness; b = t; }
            case 3 -> { r = p; g = q; b = brightness; }
            case 4 -> { r = t; g = p; b = brightness; }
            default -> { r = brightness; g = p; b = q; }
        }
        return Color.fromRGB(
                (int) Math.round(Math.clamp(r, 0.0, 1.0) * 255.0),
                (int) Math.round(Math.clamp(g, 0.0, 1.0) * 255.0),
                (int) Math.round(Math.clamp(b, 0.0, 1.0) * 255.0)
        );
    }
}
