package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.StandingTier;
import dev.example.reputation.domain.VillagerTrustPolicy;
import dev.example.reputation.domain.VillagerTrustSettings;
import dev.example.worldcore.api.Notice;

import net.kyori.adventure.text.Component;

import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;

import java.util.Optional;
import java.util.UUID;

/** Villagers refuse to trade with outlaws and with players their settlement considers too hostile. */
public final class VillagerTrustListener implements Listener {

    private final ReputationPlugin plugin;

    public VillagerTrustListener(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof Villager villager)) {
            return;
        }
        VillagerTrustSettings settings = plugin.settings().villagerTrust();
        Optional<Settlement> settlement = plugin.locator().homeOf(villager);
        if (settlement.isEmpty()) {
            return;
        }
        UUID player = event.getPlayer().getUniqueId();
        boolean tooHostile = settings.enabled() && VillagerTrustPolicy.shouldRefuseTrade(plugin.service().get(player,
                ReputationTarget.settlement(settlement.get().id()), ReputationCategory.HOSTILITY,
                System.currentTimeMillis()), settings);
        boolean outlaw = plugin.settings().consequences().refuseOutlaws()
                && plugin.service().tier(player, settlement.get().id(), System.currentTimeMillis())
                        == StandingTier.OUTLAW;
        if (tooHostile || outlaw) {
            event.setCancelled(true);
            plugin.worldLink().publish(Notice.answer(event.getPlayer()).chat(Component.text(settings.message())));
        }
    }
}
