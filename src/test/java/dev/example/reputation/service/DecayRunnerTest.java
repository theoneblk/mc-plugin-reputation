package dev.example.reputation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.example.reputation.domain.CategoryRegistry;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.TargetType;
import dev.example.reputation.service.ReputationLedger.LedgerEntry;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DecayRunnerTest {

    private static final long DAY = 24L * 60 * 60 * 1000;

    @Test
    void onlyProcessesABoundedBatchPerCall() {
        CategoryRegistry categories = new CategoryRegistry(
                List.of(new ReputationCategory("trust", "Trust", new ReputationCategory.Decay(10, 0, 0, 0))));
        List<LedgerEntry> entries = List.of(
                entry("a", 100),
                entry("b", 100),
                entry("c", 100),
                entry("d", 100));

        DecayRunner.Result result = DecayRunner.runBatch(entries, categories, 0, 2, DAY);

        assertEquals(2, result.changed().size());
        assertEquals(2, result.nextCursor());
    }

    @Test
    void cursorWrapsAroundTheEntryList() {
        CategoryRegistry categories = new CategoryRegistry(
                List.of(new ReputationCategory("trust", "Trust", new ReputationCategory.Decay(10, 0, 0, 0))));
        List<LedgerEntry> entries = List.of(entry("a", 100), entry("b", 100), entry("c", 100));

        DecayRunner.Result result = DecayRunner.runBatch(entries, categories, 2, 2, DAY);

        assertEquals(1, result.nextCursor());
    }

    @Test
    void ignoresEntriesWhoseCategoryIsNoLongerConfigured() {
        CategoryRegistry categories = CategoryRegistry.defaults();
        List<LedgerEntry> entries = List.of(
                new LedgerEntry(UUID.randomUUID(), TargetType.SETTLEMENT, "riverside", "removed-category", 100, 0L,
                        0L, 0));

        DecayRunner.Result result = DecayRunner.runBatch(entries, categories, 0, 10, DAY);

        assertTrue(result.changed().isEmpty());
    }

    /** The corrected time must be saved, or the entry would never start to decay. */
    @Test
    void correctsEntriesFromAClockThatWasWronglyAhead() {
        CategoryRegistry categories = new CategoryRegistry(
                List.of(new ReputationCategory("trust", "Trust", new ReputationCategory.Decay(10, 0, 0, 0))));
        List<LedgerEntry> entries = List.of(new LedgerEntry(UUID.randomUUID(), TargetType.SETTLEMENT, "a", "trust",
                100, 365 * DAY, 0L, 0));

        List<LedgerEntry> corrected = DecayRunner.runBatch(entries, categories, 0, 1, DAY).changed();
        assertEquals(1, corrected.size());
        assertEquals(DAY, corrected.getFirst().lastUpdatedMillis());
        assertEquals(90, DecayRunner.runBatch(corrected, categories, 0, 1, 2 * DAY).changed().getFirst().score());
    }

    private static LedgerEntry entry(String targetId, int score) {
        return new LedgerEntry(UUID.randomUUID(), TargetType.SETTLEMENT, targetId, "trust", score, 0L, 0L, 0);
    }
}
