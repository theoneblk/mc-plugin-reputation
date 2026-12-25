package dev.example.reputation.listener;

import io.papermc.paper.event.player.PlayerTradeEvent;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.TradeCapturePolicy;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.Optional;

/** Captures a completed villager trade inside a settlement's region as commerce. */
public final class TradeCaptureListener implements Listener {

    private final ReputationPlugin plugin;

    public TradeCaptureListener(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrade(PlayerTradeEvent event) {
        if (Exemptions.isExempt(event.getPlayer())) {
            return; // or it would use up the daily limit
        }
        Optional<Settlement> settlement = plugin.locator().homeOf(event.getVillager());
        if (settlement.isEmpty() || !plugin.settings().eventCapture().trade().enabled()
                || !plugin.limiter().tryUse("trade", event.getPlayer().getUniqueId(), settlement.get().id(),
                        plugin.settings().limits().tradesPerDay(), System.currentTimeMillis())) {
            return;
        }
        CaptureApplier.apply(plugin.service(),
                TradeCapturePolicy.onTradeCompleted(event.getPlayer().getUniqueId(), settlement.get().id(),
                        plugin.settings().eventCapture().trade()),
                plugin.getLogger());
    }
}
