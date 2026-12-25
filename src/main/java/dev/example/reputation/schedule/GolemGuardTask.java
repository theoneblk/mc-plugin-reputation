package dev.example.reputation.schedule;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.ConsequenceSettings;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.StandingTier;
import dev.example.reputation.listener.Exemptions;

import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Iron golems inside a settlement attack its outlaws on sight, and stop once
 * the player is no longer one (for example, after paying a fine).
 */
public final class GolemGuardTask implements Runnable {

    private record Hunt(UUID player, String settlementId) {
    }

    private final ReputationPlugin plugin;
    private final Map<UUID, Hunt> hunts = new HashMap<>();

    public GolemGuardTask(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        ConsequenceSettings.Golems settings = plugin.settings().consequences().golems();
        hunts.entrySet().removeIf(hunt -> isOver(hunt.getKey(), hunt.getValue(), settings.enabled()));
        if (!settings.enabled()) {
            return;
        }
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (player.isDead() || Exemptions.isExempt(player)) {
                continue;
            }
            Optional<Settlement> settlement = plugin.locator().at(player.getLocation());
            if (settlement.isPresent() && isOutlaw(player.getUniqueId(), settlement.get().id())) {
                alert(player, settlement.get().id(), settings);
            }
        }
    }

    private void alert(Player player, String settlementId, ConsequenceSettings.Golems settings) {
        for (IronGolem golem : player.getLocation().getNearbyEntitiesByType(IronGolem.class, settings.range())) {
            if (golem.getTarget() != null || golem.isPlayerCreated() // the game never lets these attack players
                    || !golem.hasLineOfSight(player)
                    || plugin.locator().at(golem.getLocation()).filter(s -> s.id().equals(settlementId)).isEmpty()) {
                continue;
            }
            golem.setTarget(player);
            hunts.put(golem.getUniqueId(), new Hunt(player.getUniqueId(), settlementId));
        }
    }

    private boolean isOver(UUID golemId, Hunt hunt, boolean enabled) {
        Entity entity = plugin.getServer().getEntity(golemId);
        if (!(entity instanceof IronGolem golem) || golem.getTarget() == null
                || !golem.getTarget().getUniqueId().equals(hunt.player())) {
            return true;
        }
        if (enabled && isOutlaw(hunt.player(), hunt.settlementId())) {
            return false;
        }
        golem.setTarget(null);
        return true;
    }

    private boolean isOutlaw(UUID player, String settlementId) {
        return plugin.service().tier(player, settlementId, System.currentTimeMillis()) == StandingTier.OUTLAW;
    }
}
