package io.github.lida6666.teslaendrod.combat;

import io.github.lida6666.teslaendrod.config.ParticleRateScaler;
import io.github.lida6666.teslaendrod.config.PerformanceGuard;
import io.github.lida6666.teslaendrod.config.PluginConfig;
import io.github.lida6666.teslaendrod.model.ArcTheme;
import io.github.lida6666.teslaendrod.visual.TeslaArcRenderer;
import io.github.lida6666.teslaendrod.visual.TeslaSoundEngine;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 管理触电生物身上的圣艾尔摩之火窜动电弧以及落点电离余烬效果（含硬上限、距离裁剪、百分比节流）。
 */
public final class ShockStatusManager {

    private static final int MAX_SHOCKED_ENTITIES = 24;
    private static final int MAX_SCORCH_POINTS = 24;

    private static final class ShockState {
        int remainingTicks;
        ArcTheme theme;

        ShockState(int remainingTicks, ArcTheme theme) {
            this.remainingTicks = remainingTicks;
            this.theme = theme;
        }
    }

    private static final class ScorchPoint {
        final Location location;
        int remainingTicks;
        final ArcTheme theme;

        ScorchPoint(Location location, int remainingTicks, ArcTheme theme) {
            this.location = location.clone();
            this.remainingTicks = remainingTicks;
            this.theme = theme;
        }
    }

    private final PluginConfig config;
    private final PerformanceGuard guard;
    private final TeslaArcRenderer renderer;
    private final TeslaSoundEngine soundEngine;
    private final Map<UUID, ShockState> shockedEntities = new HashMap<>();
    private final List<ScorchPoint> scorchPoints = new ArrayList<>();

    public ShockStatusManager(
            PluginConfig config,
            PerformanceGuard guard,
            TeslaArcRenderer renderer,
            TeslaSoundEngine soundEngine
    ) {
        this.config = config;
        this.guard = guard;
        this.renderer = renderer;
        this.soundEngine = soundEngine;
    }

    public void applyShock(LivingEntity entity, int durationTicks, ArcTheme theme) {
        UUID id = entity.getUniqueId();
        ShockState existing = shockedEntities.get(id);
        if (existing != null) {
            existing.remainingTicks = Math.max(existing.remainingTicks, durationTicks);
            existing.theme = theme;
            return;
        }
        if (shockedEntities.size() >= MAX_SHOCKED_ENTITIES) {
            Iterator<UUID> it = shockedEntities.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        shockedEntities.put(id, new ShockState(durationTicks, theme));
    }

    public void addScorchPoint(Location location, int durationTicks, ArcTheme theme) {
        if (scorchPoints.size() >= MAX_SCORCH_POINTS) {
            scorchPoints.removeFirst();
        }
        scorchPoints.add(new ScorchPoint(location, durationTicks, theme));
    }

    public void clearAll() {
        shockedEntities.clear();
        scorchPoints.clear();
    }

    public void tick(long currentTick) {
        double phase = (currentTick % 40) / 40.0;
        boolean decorative = guard.allowDecorativeEffects();
        int percent = config.particleRatePercent();
        int crawlInterval = ParticleRateScaler.scaleInterval(3, percent);
        int scorchInterval = ParticleRateScaler.scaleInterval(4, percent);
        int scorchCount = ParticleRateScaler.scaleCount(2, percent, 1);

        Iterator<Map.Entry<UUID, ShockState>> entityIt = shockedEntities.entrySet().iterator();
        while (entityIt.hasNext()) {
            Map.Entry<UUID, ShockState> entry = entityIt.next();
            ShockState state = entry.getValue();
            state.remainingTicks--;
            Entity entity = Bukkit.getEntity(entry.getKey());
            if (!(entity instanceof LivingEntity living) || !living.isValid() || living.isDead() || state.remainingTicks <= 0) {
                entityIt.remove();
                continue;
            }
            if (decorative && crawlInterval > 0 && currentTick % crawlInterval == 0) {
                renderer.renderShockCrawl(living, state.theme, phase);
            }
            if (decorative && currentTick % 9 == 0) {
                soundEngine.playShockTick(living.getLocation());
            }
        }

        for (int i = scorchPoints.size() - 1; i >= 0; i--) {
            ScorchPoint sp = scorchPoints.get(i);
            sp.remainingTicks--;
            if (sp.remainingTicks <= 0) {
                int last = scorchPoints.size() - 1;
                if (i != last) {
                    scorchPoints.set(i, scorchPoints.get(last));
                }
                scorchPoints.remove(last);
                continue;
            }
            if (!decorative || scorchInterval <= 0 || scorchCount <= 0) {
                continue;
            }
            World world = sp.location.getWorld();
            if (world == null) {
                continue;
            }
            if (currentTick % scorchInterval == 0) {
                List<Player> receivers = renderer.collectReceivers(world, sp.location.getX(), sp.location.getY(), sp.location.getZ());
                if (!receivers.isEmpty()) {
                    renderer.spawnParticle(
                            world, receivers, Particle.ELECTRIC_SPARK,
                            sp.location.getX(), sp.location.getY() + 0.08, sp.location.getZ(),
                            scorchCount, 0.25, 0.12, 0.25, 0.08, null, false
                    );
                }
            }
        }
    }
}
