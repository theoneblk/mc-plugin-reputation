package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.ExplorationCapturePolicy;
import dev.example.reputation.domain.Settlement;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Optional;

/** Rewards a player's first ever visit to each settlement. WorldCore reports the arrivals. */
public final class ExplorationCapture {

    private final ReputationPlugin plugin;

    public ExplorationCapture(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    /** The first-visit rule. Safe to repeat: a settlement is awarded once per player. */
    public void visit(Player player, Location at) {
        EventCaptureSettings.Exploration settings = plugin.settings().eventCapture().exploration();
        if (!settings.enabled() || Exemptions.isExempt(player)) {
            return;
        }
        Optional<Settlement> settlement = plugin.locator().at(at);
        if (settlement.isPresent() && plugin.visits().recordVisit(player.getUniqueId(), settlement.get().id())) {
            CaptureApplier.apply(plugin.service(), ExplorationCapturePolicy.onFirstVisit(player.getUniqueId(),
                    settlement.get().id(), settings), plugin.getLogger());
        }
    }
}
