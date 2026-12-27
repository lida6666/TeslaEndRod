package io.github.lida6666.teslaendrod.combat;

import io.github.lida6666.teslaendrod.model.ArcTheme;
import io.github.lida6666.teslaendrod.visual.TeslaArcRenderer;
import io.github.lida6666.teslaendrod.visual.TeslaSoundEngine;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 管理触电生物身上的圣艾尔摩之火窜动电弧以及落点电离余烬效果。
 */
public final class ShockStatusManager {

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

    private final TeslaArcRenderer renderer;
    private final TeslaSoundEngine soundEngine;
    private final Map<UUID, ShockState> shockedEntities = new HashMap<>();
    private final List<ScorchPoint> scorchPoints = new ArrayList<>();

    public ShockStatusManager(TeslaArcRenderer renderer, TeslaSoundEngine soundEngine) {
        this.renderer = renderer;
        this.soundEngine = soundEngine;
    }

    public void applyShock(LivingEntity entity, int durationTicks, ArcTheme theme) {
        ShockState existing = shockedEntities.get(entity.getUniqueId());
        if (existing != null) {
            existing.remainingTicks = Math.max(existing.remainingTicks, durationTicks);
            existing.theme = theme;
        } else {
            shockedEntities.put(entity.getUniqueId(), new ShockState(durationTicks, theme));
        }
    }

    public void addScorchPoint(Location location, int durationTicks, ArcTheme theme) {
        if (scorchPoints.size() >= 64) {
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
            if (currentTick % 2 == 0) {
                renderer.renderShockCrawl(living, state.theme, phase);
            }
            if (currentTick % 6 == 0) {
                soundEngine.playShockTick(living.getLocation());
            }
        }

        Iterator<ScorchPoint> scorchIt = scorchPoints.iterator();
        while (scorchIt.hasNext()) {
            ScorchPoint sp = scorchIt.next();
            sp.remainingTicks--;
            if (sp.remainingTicks <= 0) {
                scorchIt.remove();
                continue;
            }
            World world = sp.location.getWorld();
            if (world == null) {
                scorchIt.remove();
                continue;
            }
            if (currentTick % 3 == 0) {
                TeslaArcRenderer.spawnParticle(
                        world, Particle.ELECTRIC_SPARK,
                        sp.location.getX(), sp.location.getY() + 0.08, sp.location.getZ(),
                        2, 0.25, 0.12, 0.25, 0.08, null
                );
            }
            if (currentTick % 5 == 0) {
                TeslaArcRenderer.spawnParticle(
                        world, Particle.END_ROD,
                        sp.location.getX(), sp.location.getY() + 0.1, sp.location.getZ(),
                        1, 0.18, 0.10, 0.18, 0.04, null
                );
            }
        }
    }
}
