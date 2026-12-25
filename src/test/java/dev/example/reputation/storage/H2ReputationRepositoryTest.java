package dev.example.reputation.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.example.reputation.domain.HistoryEntry;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.TargetType;
import dev.example.reputation.service.ReputationLedger.LedgerEntry;
import dev.example.reputation.service.AmendsBook;
import dev.example.reputation.service.BountyBook.Bounty;
import dev.example.reputation.service.BountyBook.Reward;
import dev.example.reputation.service.DailyLimiter.Count;
import dev.example.reputation.service.UnsavedChanges;
import dev.example.reputation.service.VisitTracker.Visit;
import dev.example.worldcore.api.Database;
import dev.example.worldcore.api.StorageException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class H2ReputationRepositoryTest {

    @TempDir
    Path dir;

    @Test
    void roundTripsCategoriesAndLedgerAcrossReopen() throws Exception {
        UUID actor = UUID.randomUUID();
        Path db = dir.resolve("reputation");
        try (H2ReputationRepository repo = new H2ReputationRepository(db)) {
            repo.saveCategories(List.of(new ReputationCategory("trust", "Trust")));
            repo.saveChanges(scores(List.of(
                    new LedgerEntry(actor, TargetType.SETTLEMENT, "riverside", "trust", 42, 100L, 200L, 1, 90L))));
            repo.saveChanges(history(List.of(
                    HistoryEntry.record(actor, ReputationTarget.settlement("riverside"), "trust", 42, "admin-set",
                            100L))));
        }
        try (H2ReputationRepository repo = new H2ReputationRepository(db)) {

            List<ReputationCategory> categories = repo.loadCategories();
            assertEquals(1, categories.size());
            assertEquals("Trust", categories.get(0).displayName());

            List<LedgerEntry> entries = repo.loadLedgerEntries();
            assertEquals(1, entries.size());
            assertEquals(actor, entries.get(0).actor());
            assertEquals(TargetType.SETTLEMENT, entries.get(0).targetType());
            assertEquals("riverside", entries.get(0).targetId());
            assertEquals("trust", entries.get(0).categoryId());
            assertEquals(42, entries.get(0).score());
            assertEquals(100L, entries.get(0).lastUpdatedMillis());
            assertEquals(200L, entries.get(0).lockedUntilMillis());
            assertEquals(1, entries.get(0).severeStreak());
            assertEquals(90L, entries.get(0).lastSevereMillis());

            List<HistoryEntry> history = repo.loadRecentHistory(TargetType.SETTLEMENT, "riverside", null, 10);
            assertEquals(1, history.size());
            assertEquals(42, history.get(0).delta());
            assertEquals("admin-set", history.get(0).cause());
        }
    }

    @Test
    void savingScoresUpdatesOnlyTheGivenRowsWithoutClearingOthers() throws Exception {
        UUID actor = UUID.randomUUID();
        try (H2ReputationRepository repo = new H2ReputationRepository(dir.resolve("upsert"))) {
            repo.saveChanges(scores(List.of(
                    new LedgerEntry(actor, TargetType.SETTLEMENT, "riverside", "trust", 1, 0L, 0L, 0),
                    new LedgerEntry(actor, TargetType.SETTLEMENT, "riverside", "commerce", 5, 0L, 0L, 0))));

            repo.saveChanges(scores(List.of(
                    new LedgerEntry(actor, TargetType.SETTLEMENT, "riverside", "trust", 9, 50L, 0L, 0))));

            List<LedgerEntry> entries = repo.loadLedgerEntries();
            assertEquals(2, entries.size());
        }
    }

    @Test
    void historyIsAppendOnlyAndNeverOverwritesAnEarlierEntry() throws Exception {
        UUID actor = UUID.randomUUID();
        try (H2ReputationRepository repo = new H2ReputationRepository(dir.resolve("history"))) {
            ReputationTarget target = ReputationTarget.settlement("riverside");
            repo.saveChanges(history(List.of(HistoryEntry.record(actor, target, "trust", 5, "trade", 100L))));
            repo.saveChanges(history(List.of(HistoryEntry.record(actor, target, "trust", -2, "theft", 200L))));

            List<HistoryEntry> history = repo.loadRecentHistory(TargetType.SETTLEMENT, "riverside", null, 10);
            assertEquals(2, history.size());
            assertEquals("theft", history.get(0).cause());
            assertEquals("trade", history.get(1).cause());
        }
    }

    @Test
    void savingReplacesThePreviousContentsEntirely() throws Exception {
        UUID actor = UUID.randomUUID();
        try (H2ReputationRepository repo = new H2ReputationRepository(dir.resolve("db"))) {
            repo.saveCategories(List.of(new ReputationCategory("trust", "Trust"),
                    new ReputationCategory("commerce", "Commerce")));
            repo.saveCategories(List.of(new ReputationCategory("trust", "Trust")));
            assertEquals(1, repo.loadCategories().size());

            repo.saveChanges(scores(List.of(
                    new LedgerEntry(actor, TargetType.SETTLEMENT, "riverside", "trust", 1, 0L, 0L, 0))));
            repo.saveChanges(scores(List.of(
                    new LedgerEntry(actor, TargetType.SETTLEMENT, "riverside", "trust", 2, 0L, 0L, 0))));
            List<LedgerEntry> entries = repo.loadLedgerEntries();
            assertEquals(1, entries.size());
            assertEquals(2, entries.get(0).score());
        }
    }


    @Test
    void bountiesFromBeforeMoneyKeepTheirEmeralds() throws Exception {
        Bounty old = new Bounty(UUID.randomUUID(), UUID.randomUUID(), new Reward(7, 0));
        try (Database released = Database.open(dir.resolve("old"), Schema.TABLES)) {
            released.inTransaction(db -> db.createStatement().execute("INSERT INTO bounties VALUES ('"
                    + old.target() + "', '" + old.placer() + "', 7)"));
        }
        for (int start = 0; start < 2; start++) {
            try (H2ReputationRepository repo = new H2ReputationRepository(dir.resolve("old"))) {
                assertEquals(List.of(old), repo.loadBounties());
            }
        }
    }

    @Test
    void savingBountiesReplacesTheStoredOnes() throws Exception {
        Bounty first = new Bounty(UUID.randomUUID(), UUID.randomUUID(), new Reward(10, 0));
        Bounty second = new Bounty(first.target(), UUID.randomUUID(), new Reward(20, 5_000_000_000L));
        try (H2ReputationRepository repo = new H2ReputationRepository(dir.resolve("bounties"))) {
            repo.saveBounties(List.of(first, second));
            assertEquals(2, repo.loadBounties().size());
            repo.saveBounties(List.of(second));
            assertEquals(List.of(second), repo.loadBounties());
        }
    }


    @Test
    void aFailedSaveStoresNothingSoItCanBeRepeated() throws Exception {
        UUID actor = UUID.randomUUID();
        ReputationTarget target = ReputationTarget.settlement("riverside");
        List<LedgerEntry> scores = List.of(
                new LedgerEntry(actor, TargetType.SETTLEMENT, "riverside", "trust", 5, 1L, 0L, 0));
        try (H2ReputationRepository repo = new H2ReputationRepository(dir.resolve("atomic"))) {
            HistoryEntry good = HistoryEntry.record(actor, target, "trust", 5, "trade", 1L);
            HistoryEntry tooLong = HistoryEntry.record(actor, target, "trust", 5, "x".repeat(200), 1L);
            assertThrows(StorageException.class, () -> repo.saveChanges(new UnsavedChanges(scores,
                    List.of(new Visit(actor, "riverside")), List.of(good, tooLong), List.of(),
                    AmendsBook.Changes.NONE)));
            assertEquals(List.of(), repo.loadLedgerEntries());
            assertEquals(List.of(), repo.loadVisits());
            assertEquals(List.of(), repo.loadRecentHistory(TargetType.SETTLEMENT, "riverside", null, 10));

            repo.saveChanges(new UnsavedChanges(scores, List.of(), List.of(good), List.of(),
                    AmendsBook.Changes.NONE));
            assertEquals(1, repo.loadRecentHistory(TargetType.SETTLEMENT, "riverside", null, 10).size());
        }
    }


    @Test
    void keepsOnlyTheLatestDaysCounts() throws Exception {
        UUID player = UUID.randomUUID();
        try (H2ReputationRepository repo = new H2ReputationRepository(dir.resolve("counts"))) {
            repo.saveChanges(counts(new Count(1, "trade", player, "riverside", 2),
                    new Count(1, "donate", player, "riverside", 1)));
            repo.saveChanges(counts(new Count(1, "trade", player, "riverside", 4)));
            assertEquals(2, repo.loadDailyCounts().size());
            assertTrue(repo.loadDailyCounts().contains(new Count(1, "trade", player, "riverside", 4)));

            Count nextDay = new Count(2, "trade", player, "riverside", 1);
            repo.saveChanges(counts(nextDay));
            assertEquals(List.of(nextDay), repo.loadDailyCounts());
        }
    }

    private static UnsavedChanges counts(Count... counts) {
        return new UnsavedChanges(List.of(), List.of(), List.of(), List.of(counts), AmendsBook.Changes.NONE);
    }

    private static UnsavedChanges scores(List<LedgerEntry> scores) {
        return new UnsavedChanges(scores, List.of(), List.of(), List.of(), AmendsBook.Changes.NONE);
    }

    private static UnsavedChanges visits(List<Visit> visits) {
        return new UnsavedChanges(List.of(), visits, List.of(), List.of(), AmendsBook.Changes.NONE);
    }

    private static UnsavedChanges history(List<HistoryEntry> history) {
        return new UnsavedChanges(List.of(), List.of(), history, List.of(), AmendsBook.Changes.NONE);
    }
}
