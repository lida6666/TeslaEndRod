package io.github.lida6666.teslaendrod.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.github.lida6666.teslaendrod.config.ParticleRateScaler;
import io.github.lida6666.teslaendrod.config.PerformanceGuard;
import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.item.TeslaRodFactory;
import io.github.lida6666.teslaendrod.model.ArcMode;
import io.github.lida6666.teslaendrod.model.ArcTheme;
import io.github.lida6666.teslaendrod.model.PerformanceProfile;
import io.github.lida6666.teslaendrod.model.TeslaRodAttributes;
import io.github.lida6666.teslaendrod.pylon.TeslaPylonManager;
import io.github.lida6666.teslaendrod.visual.DisplayEntityManager;
import io.github.lida6666.teslaendrod.visual.TeslaArcRenderer;
import io.github.lida6666.teslaendrod.visual.TeslaSoundEngine;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Paper 26.x 原生 Brigadier 指令树：{@code /tesla}（别名 {@code /teslarod}、{@code /ter}）。
 * 支持通过 {@code /tesla quality} 与 {@code /tesla particle <0-200>} 实时调节性能与带宽。
 */
public final class TeslaCommand {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final List<String> PARTICLE_SUGGESTIONS = List.of("0", "25", "50", "75", "100", "150", "200");

    private final PluginConfig config;
    private final PerformanceGuard guard;
    private final TeslaRodFactory factory;
    private final TeslaArcRenderer renderer;
    private final DisplayEntityManager displayManager;
    private final TeslaPylonManager pylonManager;
    private final TeslaSoundEngine soundEngine;
    private final Runnable clearAction;

    public TeslaCommand(
            PluginConfig config,
            PerformanceGuard guard,
            TeslaRodFactory factory,
            TeslaArcRenderer renderer,
            DisplayEntityManager displayManager,
            TeslaPylonManager pylonManager,
            TeslaSoundEngine soundEngine,
            Runnable clearAction
    ) {
        this.config = config;
        this.guard = guard;
        this.factory = factory;
        this.renderer = renderer;
        this.displayManager = displayManager;
        this.pylonManager = pylonManager;
        this.soundEngine = soundEngine;
        this.clearAction = clearAction;
    }

    public void register(Commands commands) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("tesla")
                .requires(src -> src.getSender().hasPermission("teslaendrod.use"))
                .executes(ctx -> {
                    sendHelp(ctx.getSource().getSender());
                    return Command.SINGLE_SUCCESS;
                })
                .then(buildGiveCommand())
                .then(buildEnchantCommand())
                .then(buildModeCommand())
                .then(buildThemeCommand())
                .then(buildQualityCommand())
                .then(buildParticleCommand())
                .then(buildAutoAimCommand())
                .then(buildInfoCommand())
                .then(buildClearCommand())
                .then(buildReloadCommand());

        commands.register(root.build(), "获取与管理特斯拉电弧末地烛", List.of("teslarod", "ter"));
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildGiveCommand() {
        return Commands.literal("give")
                .requires(src -> src.getSender().hasPermission("teslaendrod.admin"))
                .executes(ctx -> {
                    if (!(ctx.getSource().getSender() instanceof Player player)) {
                        ctx.getSource().getSender().sendMessage(MM.deserialize("<red>控制台请指定玩家：/tesla give <玩家> [等级] [主题] [模式]</red>"));
                        return 0;
                    }
                    return giveRod(ctx.getSource().getSender(), List.of(player), 3, ArcTheme.CLASSIC_CYAN, ArcMode.CONTINUOUS);
                })
                .then(Commands.argument("player", ArgumentTypes.players())
                        .executes(ctx -> giveRod(
                                ctx.getSource().getSender(),
                                resolvePlayers(ctx),
                                3, ArcTheme.CLASSIC_CYAN, ArcMode.CONTINUOUS
                        ))
                        .then(Commands.argument("level", IntegerArgumentType.integer(1, 10))
                                .executes(ctx -> giveRod(
                                        ctx.getSource().getSender(),
                                        resolvePlayers(ctx),
                                        IntegerArgumentType.getInteger(ctx, "level"),
                                        ArcTheme.CLASSIC_CYAN,
                                        ArcMode.CONTINUOUS
                                ))
                                .then(Commands.argument("theme", StringArgumentType.word())
                                        .suggests((ctx, builder) -> suggestThemes(builder))
                                        .executes(ctx -> {
                                            ArcTheme theme = ArcTheme.fromId(StringArgumentType.getString(ctx, "theme"));
                                            if (theme == null) {
                                                ctx.getSource().getSender().sendMessage(MM.deserialize("<red>未知视觉主题，请使用 Tab 补全查看可用选项。</red>"));
                                                return 0;
                                            }
                                            return giveRod(
                                                    ctx.getSource().getSender(),
                                                    resolvePlayers(ctx),
                                                    IntegerArgumentType.getInteger(ctx, "level"),
                                                    theme,
                                                    ArcMode.CONTINUOUS
                                            );
                                        })
                                        .then(Commands.argument("mode", StringArgumentType.word())
                                                .suggests((ctx, builder) -> suggestModes(builder))
                                                .executes(ctx -> {
                                                    ArcTheme theme = ArcTheme.fromId(StringArgumentType.getString(ctx, "theme"));
                                                    ArcMode mode = ArcMode.fromId(StringArgumentType.getString(ctx, "mode"));
                                                    if (theme == null) {
                                                        ctx.getSource().getSender().sendMessage(MM.deserialize("<red>未知视觉主题，请使用 Tab 补全查看可用选项。</red>"));
                                                        return 0;
                                                    }
                                                    if (mode == null) {
                                                        ctx.getSource().getSender().sendMessage(MM.deserialize("<red>未知放电模式，请使用 Tab 补全查看可用选项。</red>"));
                                                        return 0;
                                                    }
                                                    return giveRod(
                                                            ctx.getSource().getSender(),
                                                            resolvePlayers(ctx),
                                                            IntegerArgumentType.getInteger(ctx, "level"),
                                                            theme,
                                                            mode
                                                    );
                                                })
                                        )
                                )
                        )
                );
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildEnchantCommand() {
        return Commands.literal("enchant")
                .requires(src -> src.getSender().hasPermission("teslaendrod.admin"))
                .executes(ctx -> enchantHeld(ctx.getSource().getSender(), 3))
                .then(Commands.argument("level", IntegerArgumentType.integer(1, 10))
                        .executes(ctx -> enchantHeld(ctx.getSource().getSender(), IntegerArgumentType.getInteger(ctx, "level"))));
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildModeCommand() {
        return Commands.literal("mode")
                .then(Commands.argument("mode", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestModes(builder))
                        .executes(ctx -> {
                            CommandSender sender = ctx.getSource().getSender();
                            if (!(sender instanceof Player player)) {
                                sender.sendMessage(MM.deserialize("<red>该指令只能由玩家执行。</red>"));
                                return 0;
                            }
                            ArcMode mode = ArcMode.fromId(StringArgumentType.getString(ctx, "mode"));
                            if (mode == null) {
                                sender.sendMessage(MM.deserialize("<red>未知放电模式，请使用 Tab 补全查看。</red>"));
                                return 0;
                            }
                            ItemStack held = player.getInventory().getItemInMainHand();
                            if (!factory.isTeslaRod(held)) {
                                sender.sendMessage(MM.deserialize("<red>请先在主手握持特斯拉电弧末地烛！</red>"));
                                return 0;
                            }
                            TeslaRodAttributes attrs = factory.readAttributes(held);
                            factory.updateRod(held, attrs.withMode(mode));
                            soundEngine.playSwitchChime(player, 1.55f);
                            player.sendMessage(MM.deserialize("<aqua>⚡ 已切换放电模式为: </aqua>" + mode.miniMessageTag()));
                            return Command.SINGLE_SUCCESS;
                        }));
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildThemeCommand() {
        return Commands.literal("theme")
                .then(Commands.argument("theme", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestThemes(builder))
                        .executes(ctx -> {
                            CommandSender sender = ctx.getSource().getSender();
                            if (!(sender instanceof Player player)) {
                                sender.sendMessage(MM.deserialize("<red>该指令只能由玩家执行。</red>"));
                                return 0;
                            }
                            ArcTheme theme = ArcTheme.fromId(StringArgumentType.getString(ctx, "theme"));
                            if (theme == null) {
                                sender.sendMessage(MM.deserialize("<red>未知视觉主题，请使用 Tab 补全查看。</red>"));
                                return 0;
                            }
                            ItemStack held = player.getInventory().getItemInMainHand();
                            if (!factory.isTeslaRod(held)) {
                                sender.sendMessage(MM.deserialize("<red>请先在主手握持特斯拉电弧末地烛！</red>"));
                                return 0;
                            }
                            TeslaRodAttributes attrs = factory.readAttributes(held);
                            factory.updateRod(held, attrs.withTheme(theme));
                            soundEngine.playSwitchChime(player, 1.8f);
                            player.sendMessage(MM.deserialize(
                                    "<aqua>✦ 已切换视觉主题为: </aqua><gradient:" + theme.gradientStartHex()
                                            + ":" + theme.gradientEndHex() + ">" + theme.displayName() + "</gradient>"
                            ));
                            return Command.SINGLE_SUCCESS;
                        }));
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildQualityCommand() {
        return Commands.literal("quality")
                .requires(src -> src.getSender().hasPermission("teslaendrod.admin"))
                .then(Commands.argument("profile", StringArgumentType.word())
                        .suggests((ctx, builder) -> suggestProfiles(builder))
                        .executes(ctx -> {
                            CommandSender sender = ctx.getSource().getSender();
                            PerformanceProfile profile = PerformanceProfile.fromId(StringArgumentType.getString(ctx, "profile"));
                            if (profile == null) {
                                sender.sendMessage(MM.deserialize("<red>未知性能档位，可选：eco、balanced、ultra。</red>"));
                                return 0;
                            }
                            config.setProfileAndSave(profile);
                            int scaledBudget = ParticleRateScaler.scaleBudget(config.maxParticlesPerTick(), config.particleRatePercent());
                            sender.sendMessage(MM.deserialize(
                                    "<green>⚡ 已切换性能档位为 </green><aqua>" + profile.id()
                                            + "</aqua> <gray>(" + profile.displayName()
                                            + " | 粒子预算 " + scaledBudget
                                            + "/tick [" + config.particleRatePercent() + "%]"
                                            + " | Display上限 " + config.maxActiveDisplays() + ")</gray>"
                            ));
                            return Command.SINGLE_SUCCESS;
                        }));
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildParticleCommand() {
        return Commands.literal("particle")
                .requires(src -> src.getSender().hasPermission("teslaendrod.admin"))
                .then(Commands.argument("percent", IntegerArgumentType.integer(ParticleRateScaler.MIN_PERCENT, ParticleRateScaler.MAX_PERCENT))
                        .suggests((ctx, builder) -> suggestParticlePercents(builder))
                        .executes(ctx -> {
                            int percent = IntegerArgumentType.getInteger(ctx, "percent");
                            config.setParticleRatePercentAndSave(percent);
                            int scaledBudget = ParticleRateScaler.scaleBudget(
                                    guard.effectiveParticleBudget(config.maxParticlesPerTick()),
                                    config.particleRatePercent()
                            );
                            if (config.particleRatePercent() == 0) {
                                ctx.getSource().getSender().sendMessage(MM.deserialize(
                                        "<yellow>⚡ 粒子特效率已设为 0%（已关闭全部粒子发包，保留 3D 光束与伤害）。</yellow>"
                                ));
                            } else {
                                ctx.getSource().getSender().sendMessage(MM.deserialize(
                                        "<green>⚡ 粒子特效率已调整为 </green><aqua>" + config.particleRatePercent()
                                                + "%</aqua> <gray>(当前每 tick 粒子预算 " + scaledBudget + "/tick)</gray>"
                                ));
                            }
                            return Command.SINGLE_SUCCESS;
                        }));
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildAutoAimCommand() {
        return Commands.literal("autoaim")
                .requires(src -> src.getSender().hasPermission("teslaendrod.admin"))
                .then(Commands.literal("on")
                        .executes(ctx -> {
                            config.setAutoAimEnabledAndSave(true);
                            ctx.getSource().getSender().sendMessage(MM.deserialize(
                                    "<green>⚡ 自动索敌已开启</green> <gray>(准星半角 " + String.format(Locale.US, "%.0f°", config.autoAimConeAngleDegrees()) + ")</gray>"
                            ));
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("off")
                        .executes(ctx -> {
                            config.setAutoAimEnabledAndSave(false);
                            ctx.getSource().getSender().sendMessage(MM.deserialize("<yellow>⚡ 自动索敌已关闭（仅直瞄模式）。</yellow>"));
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("angle")
                        .then(Commands.argument("degrees", IntegerArgumentType.integer(5, 60))
                                .executes(ctx -> {
                                    int deg = IntegerArgumentType.getInteger(ctx, "degrees");
                                    config.setAutoAimAngleAndSave(deg);
                                    ctx.getSource().getSender().sendMessage(MM.deserialize(
                                            "<green>⚡ 自动索敌准星半角已调整为 </green><aqua>" + deg + "°</aqua> <gray>(总锥角 " + (deg * 2) + "°)</gray>"
                                    ));
                                    return Command.SINGLE_SUCCESS;
                                })));
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildInfoCommand() {
        return Commands.literal("info")
                .executes(ctx -> {
                    CommandSender sender = ctx.getSource().getSender();
                    boolean enchantLoaded = factory.getTeslaEnchantment() != null;
                    String stateColor = switch (guard.state()) {
                        case NORMAL -> "<green>";
                        case THROTTLED -> "<yellow>";
                        case EMERGENCY -> "<red>";
                    };
                    sender.sendMessage(MM.deserialize("<dark_gray>━━━━ </dark_gray><gradient:#F5FDFF:#37E1FF><bold>TeslaEndRod 状态</bold></gradient><dark_gray> ━━━━</dark_gray>"));
                    sender.sendMessage(MM.deserialize("<gray>自定义附魔注册: " + (enchantLoaded ? "<green>teslaendrod:tesla_arc (已加载)</green>" : "<yellow>未找到注册表条目 (PDC模式运行)</yellow>")));
                    sender.sendMessage(MM.deserialize("<gray>性能档位: <aqua>" + config.profile().id() + "</aqua> (" + config.profile().displayName()
                            + ") <dark_gray>|</dark_gray> 视距裁剪: <white>" + String.format(Locale.US, "%.0f", config.viewDistance()) + "格</white>"));
                    sender.sendMessage(MM.deserialize("<gray>自动索敌: " + (config.autoAimEnabled()
                            ? "<green>开启 (" + String.format(Locale.US, "%.0f°", config.autoAimConeAngleDegrees()) + ")</green>"
                            : "<yellow>关闭 (直瞄)</yellow>")
                            + " <dark_gray>|</dark_gray> 第一人称保护: <white>" + String.format(Locale.US, "%.1f格", config.firstPersonClearRadius()) + "</white>"));
                    sender.sendMessage(MM.deserialize("<gray>TPS 自动保护: " + stateColor + guard.state().label() + "</" + (guard.state() == PerformanceGuard.ThrottleState.NORMAL ? "green" : (guard.state() == PerformanceGuard.ThrottleState.THROTTLED ? "yellow" : "red"))
                            + "> <dark_gray>|</dark_gray> MSPT: <white>" + String.format(Locale.US, "%.1fms", guard.lastMspt())
                            + "</white> <dark_gray>|</dark_gray> TPS: <white>" + String.format(Locale.US, "%.1f", guard.lastTps()) + "</white>"));
                    sender.sendMessage(MM.deserialize("<gray>粒子: <white>" + renderer.lastTickParticleCount() + "/" + renderer.currentTickBudget()
                            + " (特效率 " + config.particleRatePercent() + "%)</white>"
                            + " <dark_gray>|</dark_gray> Display: <white>" + displayManager.activeCount() + "/" + config.maxActiveDisplays()
                            + "</white> <dark_gray>|</dark_gray> 余晖: <white>" + renderer.activeArcCount() + "/" + config.maxActiveArcs()
                            + "</white> <dark_gray>|</dark_gray> 电塔: <white>" + pylonManager.pylonCount()
                            + " (每" + String.format(Locale.US, "%.1fs", config.pylonAttackIntervalTicks() / 20.0)
                            + "攻击 / 复用手持射程 " + String.format(Locale.US, "%.0f+%.0f", config.baseRange(), config.rangePerLevel()) + "/级)</white>"));
                    if (sender instanceof Player player) {
                        ItemStack held = player.getInventory().getItemInMainHand();
                        if (factory.isTeslaRod(held)) {
                            TeslaRodAttributes attrs = factory.readAttributes(held);
                            sender.sendMessage(MM.deserialize(
                                    "<gray>当前手持: <white>末地烛</white> <aqua>Lv." + attrs.level() + "</aqua> (" + attrs.voltageKv() + " kV) "
                                            + attrs.mode().miniMessageTag() + " <dark_gray>|</dark_gray> "
                                            + "<gradient:" + attrs.theme().gradientStartHex() + ":" + attrs.theme().gradientEndHex() + ">"
                                            + attrs.theme().displayName() + "</gradient>"
                            ));
                        }
                    }
                    return Command.SINGLE_SUCCESS;
                });
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildClearCommand() {
        return Commands.literal("clear")
                .requires(src -> src.getSender().hasPermission("teslaendrod.admin"))
                .executes(ctx -> {
                    clearAction.run();
                    ctx.getSource().getSender().sendMessage(MM.deserialize("<green>⚡ 已立即清空所有活跃电弧、持续放电状态与临时 3D Display 实体。</green>"));
                    return Command.SINGLE_SUCCESS;
                });
    }

    private LiteralArgumentBuilder<CommandSourceStack> buildReloadCommand() {
        return Commands.literal("reload")
                .requires(src -> src.getSender().hasPermission("teslaendrod.admin"))
                .executes(ctx -> {
                    config.reload();
                    ctx.getSource().getSender().sendMessage(MM.deserialize(
                            "<green>⚡ TeslaEndRod config.yml 已热重载（档位: " + config.profile().id()
                                    + "，粒子特效率: " + config.particleRatePercent() + "%）。</green>"
                    ));
                    return Command.SINGLE_SUCCESS;
                });
    }

    private int giveRod(CommandSender sender, List<Player> targets, int level, ArcTheme theme, ArcMode mode) {
        if (targets.isEmpty()) {
            sender.sendMessage(MM.deserialize("<red>未找到目标玩家。</red>"));
            return 0;
        }
        for (Player target : targets) {
            ItemStack rod = factory.createRod(level, mode, theme);
            Map<Integer, ItemStack> overflow = target.getInventory().addItem(rod);
            for (ItemStack leftover : overflow.values()) {
                target.getWorld().dropItemNaturally(target.getLocation(), leftover);
            }
            soundEngine.playSwitchChime(target, 1.85f);
            target.sendMessage(MM.deserialize(
                    "<aqua>⚡ 你获得了 </aqua><gradient:" + theme.gradientStartHex() + ":" + theme.gradientEndHex()
                            + "><bold>特斯拉电弧末地烛</bold></gradient> <white>[Lv." + level + "]</white> "
                            + mode.miniMessageTag()
            ));
        }
        sender.sendMessage(MM.deserialize(
                "<green>已发放 " + targets.size() + " 支特斯拉电弧末地烛 (Lv." + level
                        + ", " + theme.displayName() + ", " + mode.displayName() + ")。</green>"
        ));
        return targets.size();
    }

    private int enchantHeld(CommandSender sender, int level) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(MM.deserialize("<red>该指令只能由玩家执行。</red>"));
            return 0;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType() != Material.END_ROD) {
            sender.sendMessage(MM.deserialize("<red>请先在主手握持末地烛！</red>"));
            return 0;
        }
        TeslaRodAttributes attrs = factory.isTeslaRod(held)
                ? factory.readAttributes(held).withLevel(level)
                : new TeslaRodAttributes(level, ArcMode.CONTINUOUS, ArcTheme.CLASSIC_CYAN);
        factory.updateRod(held, attrs);
        soundEngine.playSwitchChime(player, 1.9f);
        player.sendMessage(MM.deserialize(
                "<aqua>⚡ 已将手持末地烛注入特斯拉电弧属性 </aqua><white>[Lv." + attrs.level()
                        + " / " + attrs.voltageKv() + " kV]</white>"
        ));
        return Command.SINGLE_SUCCESS;
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(MM.deserialize("<dark_gray>━━━━ </dark_gray><gradient:#F5FDFF:#37E1FF><bold>TeslaEndRod 指令帮助</bold></gradient><dark_gray> ━━━━</dark_gray>"));
        sender.sendMessage(MM.deserialize("<yellow>/tesla give [玩家] [等级1-10] [主题] [模式]</yellow> <gray>- 获取特斯拉电弧末地烛</gray>"));
        sender.sendMessage(MM.deserialize("<yellow>/tesla enchant [等级1-10]</yellow> <gray>- 为手持末地烛赋予特斯拉附魔</gray>"));
        sender.sendMessage(MM.deserialize("<yellow>/tesla mode <模式></yellow> <gray>- 切换放电模式（continuous / chain_storm / overcharge_beam）</gray>"));
        sender.sendMessage(MM.deserialize("<yellow>/tesla theme <主题></yellow> <gray>- 切换视觉配色</gray>"));
        sender.sendMessage(MM.deserialize("<yellow>/tesla quality <eco|balanced|ultra></yellow> <gray>- 一键切换服务端性能档位</gray>"));
        sender.sendMessage(MM.deserialize("<yellow>/tesla particle <0-200></yellow> <gray>- 按百分比调整粒子特效率（省带宽）</gray>"));
        sender.sendMessage(MM.deserialize("<yellow>/tesla autoaim <on|off|angle <5-60>></yellow> <gray>- 开关准星附近自动索敌或调整半角</gray>"));
        sender.sendMessage(MM.deserialize("<yellow>/tesla info</yellow> <gray>- 查看 MSPT / TPS 保护 / 粒子特效率与 Display 监控</gray>"));
        sender.sendMessage(MM.deserialize("<yellow>/tesla clear</yellow> <gray>- 清理所有活跃电弧与 3D 展示实体</gray>"));
        sender.sendMessage(MM.deserialize("<yellow>/tesla reload</yellow> <gray>- 热重载配置文件</gray>"));
    }

    private static List<Player> resolvePlayers(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return ctx.getArgument("player", PlayerSelectorArgumentResolver.class).resolve(ctx.getSource());
    }

    private static CompletableFuture<Suggestions> suggestThemes(SuggestionsBuilder builder) {
        String prefix = builder.getRemainingLowerCase();
        for (ArcTheme t : ArcTheme.values()) {
            if (t.id().startsWith(prefix)) {
                builder.suggest(t.id());
            }
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestModes(SuggestionsBuilder builder) {
        String prefix = builder.getRemainingLowerCase();
        for (ArcMode m : ArcMode.values()) {
            if (m.id().startsWith(prefix)) {
                builder.suggest(m.id());
            }
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestProfiles(SuggestionsBuilder builder) {
        String prefix = builder.getRemainingLowerCase();
        for (PerformanceProfile p : PerformanceProfile.values()) {
            if (p.id().startsWith(prefix)) {
                builder.suggest(p.id());
            }
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestParticlePercents(SuggestionsBuilder builder) {
        String prefix = builder.getRemainingLowerCase();
        for (String val : PARTICLE_SUGGESTIONS) {
            if (val.startsWith(prefix)) {
                builder.suggest(val);
            }
        }
        return builder.buildFuture();
    }
}
