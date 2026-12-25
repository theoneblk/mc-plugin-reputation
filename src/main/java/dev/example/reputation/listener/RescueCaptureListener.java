package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.RescueCapturePolicy;
import dev.example.reputation.service.RescueTracker;

import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;

import java.util.List;
import java.util.UUID;

/** Captures killing a hostile mob that recently hurt another player. */
public final class RescueCaptureListener implements Listener {

    private final ReputationPlugin plugin;
    private final RescueTracker tracker = new RescueTracker();

    public RescueCaptureListener(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerHurt(EntityDamageByEntityEvent event) {
        EventCaptureSettings.Rescue settings = plugin.settings().eventCapture().rescue();
        if (!settings.enabled() || !Harm.hurts(event) || !(event.getEntity() instanceof Player victim)) {
            return;
        }
        Entity attacker = plugin.attackers().responsible(event);
        if (attacker instanceof Enemy) {
            tracker.mobHurtPlayer(attacker.getUniqueId(), victim.getUniqueId(), System.currentTimeMillis(),
                    settings.windowMillis(), settings.cooldownMillis());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof Enemy mob)) {
            return;
        }
        Player killer = mob.getKiller();
        if (killer == null || plugin.worldLink().isLawless(mob.getLocation())) {
            tracker.forget(mob.getUniqueId());
            return;
        }
        EventCaptureSettings.Rescue settings = plugin.settings().eventCapture().rescue();
        List<UUID> rescued = tracker.mobKilled(mob.getUniqueId(), killer.getUniqueId(),
                System.currentTimeMillis(), settings.windowMillis(), settings.cooldownMillis());
        CaptureApplier.apply(plugin.service(),
                RescueCapturePolicy.onRescue(killer.getUniqueId(), rescued, settings), plugin.getLogger());
    }
}
