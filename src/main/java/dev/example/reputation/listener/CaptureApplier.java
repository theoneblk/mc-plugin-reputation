package dev.example.reputation.listener;

import dev.example.reputation.domain.LedgerChange;
import dev.example.reputation.service.ReputationService;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/** Shared glue between the Bukkit-free capture policies and {@link ReputationService}. */
final class CaptureApplier {

    private CaptureApplier() {
    }

    /** @return the changes as they really happened, e.g. less than asked for at the score limit */
    static List<LedgerChange> apply(ReputationService service, List<LedgerChange> changes, Logger logger) {
        List<LedgerChange> applied = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (LedgerChange change : changes) {
            if (change.delta() == 0) {
                continue; // configured to have no effect; don't disturb the decay clock
            }
            Player actor = Bukkit.getPlayer(change.actor());
            if (actor != null && Exemptions.isExempt(actor)) {
                continue;
            }
            try {
                int before = service.settle(change.actor(), change.target(), change.categoryId(), now);
                int after = service.adjust(change.actor(), change.target(), change.categoryId(), change.delta(),
                        change.cause(), now);
                if (after != before) {
                    applied.add(new LedgerChange(change.actor(), change.target(), change.categoryId(),
                            after - before, change.cause()));
                }
            } catch (IllegalArgumentException e) {
                logger.warning("Could not apply reputation change (" + change.cause() + "): " + e.getMessage());
            }
        }
        return applied;
    }
}
