package dev.example.reputation.schedule;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.service.DecayRunner;
import dev.example.reputation.service.ReputationLedger;
import dev.example.reputation.service.ReputationLedger.LedgerEntry;

import java.util.List;

/**
 * Thin Bukkit adapter around {@link DecayRunner}: runs on the main thread
 * (it only touches the in-memory ledger, no I/O) and applies one bounded
 * batch per invocation, carrying the round-robin cursor between runs.
 */
public final class DecayTask implements Runnable {

    private static final int BATCH_SIZE = 200;

    private final ReputationPlugin plugin;
    private int cursor = 0;

    public DecayTask(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        ReputationLedger ledger = plugin.service().ledger();
        List<LedgerEntry> snapshot = ledger.entries();
        DecayRunner.Result result = DecayRunner.runBatch(snapshot, plugin.service().categories(), cursor,
                BATCH_SIZE, System.currentTimeMillis());
        cursor = result.nextCursor();
        for (LedgerEntry entry : result.changed()) {
            ReputationTarget target = new ReputationTarget(entry.targetType(), entry.targetId());
            plugin.service().applyDecay(entry.actor(), target, entry.categoryId(), entry.state());
        }
    }
}
