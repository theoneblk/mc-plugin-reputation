package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.GolemAggressionPolicy;
import dev.example.reputation.domain.VillagerAggressionPolicy;

import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;

/** Captures hurting and killing a settlement's villagers, and killing its iron golems. */
public final class VillagerAggressionListener implements Listener {

    private final ReputationPlugin plugin;

    public VillagerAggressionListener(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Villager villager) || !Harm.hurts(event)
                || !(plugin.attackers().responsible(event) instanceof Player attacker)
                || plugin.worldLink().isLawless(villager.getLocation())) {
            return;
        }
        plugin.locator().homeOf(villager).ifPresent(s -> CaptureApplier.apply(plugin.service(),
                VillagerAggressionPolicy.onVillagerHurt(attacker.getUniqueId(), s.id(),
                        plugin.settings().eventCapture().villagerAggression()),
                plugin.getLogger()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof Villager villager)) {
            return;
        }
        Player killer = plugin.attackers().killerOf(villager);
        if (killer == null || plugin.worldLink().isLawless(villager.getLocation())) {
            return;
        }
        plugin.locator().homeOf(villager).ifPresent(s -> plugin.amends().villagerKilled(killer.getUniqueId(), s.id(),
                CaptureApplier.apply(plugin.service(),
                        VillagerAggressionPolicy.onVillagerKilled(killer.getUniqueId(), s.id(),
                                plugin.settings().eventCapture().villagerAggression()),
                        plugin.getLogger())));
    }

    /** Golems built by players are theirs, not the settlement's. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGolemDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof IronGolem golem) || golem.isPlayerCreated()) {
            return;
        }
        Player killer = plugin.attackers().killerOf(golem);
        if (killer == null || plugin.worldLink().isLawless(golem.getLocation())) {
            return;
        }
        plugin.locator().homeOf(golem).ifPresent(s -> plugin.amends().golemKilled(killer.getUniqueId(), s.id(),
                CaptureApplier.apply(plugin.service(),
                        GolemAggressionPolicy.onGolemKilled(killer.getUniqueId(), s.id(),
                                plugin.settings().eventCapture().golemAggression()),
                        plugin.getLogger())));
    }
}
