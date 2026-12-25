package dev.example.reputation.service;

import dev.example.reputation.domain.CategoryRegistry;
import dev.example.reputation.domain.DecayPolicy;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ScoreState;
import dev.example.reputation.service.ReputationLedger.LedgerEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Applies {@link DecayPolicy} to a bounded slice of ledger entries per call,
 * round-robin across calls via {@code cursor}, so decay is a scheduled,
 * bounded recalculation rather than a per-tick scan of every stored
 * relationship. Bukkit-free; the scheduling itself is a thin adapter.
 */
public final class DecayRunner {

    private DecayRunner() {
    }

    public record Result(List<LedgerEntry> changed, int nextCursor) {
    }

    public static Result runBatch(List<LedgerEntry> allEntries, CategoryRegistry categories, int cursor,
            int batchSize, long nowMillis) {
        int total = allEntries.size();
        if (total == 0) {
            return new Result(List.of(), 0);
        }

        List<LedgerEntry> changed = new ArrayList<>();
        int steps = Math.min(batchSize, total);
        int index = Math.floorMod(cursor, total);
        for (int i = 0; i < steps; i++) {
            LedgerEntry entry = allEntries.get(index);
            Optional<ReputationCategory> category = categories.byId(entry.categoryId());
            if (category.isPresent()) {
                ScoreState before = entry.state();
                ScoreState after = DecayPolicy.decay(before, category.get(), nowMillis);
                if (!after.equals(before)) {
                    changed.add(new LedgerEntry(entry.actor(), entry.targetType(), entry.targetId(),
                            entry.categoryId(), after.score(), after.lastUpdatedMillis(),
                            after.lockedUntilMillis(), after.severeStreak(), after.lastSevereMillis()));
                }
            }
            index = (index + 1) % total;
        }
        return new Result(changed, index);
    }
}
