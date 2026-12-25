package dev.example.reputation.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.example.reputation.domain.AmendsKind;
import dev.example.reputation.domain.HistoryEntry;
import dev.example.reputation.domain.LedgerChange;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.TargetType;
import dev.example.reputation.service.AmendsBook;
import dev.example.reputation.service.AmendsBook.Owed;
import dev.example.reputation.service.BountyBook.Bounty;
import dev.example.reputation.service.BountyBook.Reward;
import dev.example.reputation.service.DailyLimiter.Count;
import dev.example.reputation.service.ReputationLedger.LedgerEntry;
import dev.example.reputation.service.TextThings;
import dev.example.reputation.service.UnsavedChanges;
import dev.example.reputation.service.VisitTracker.Visit;
import dev.example.worldcore.api.StorageException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AmendsStorageTest {

    private static final long NOW = 1_000_000;
    private static final long EXPIRES = NOW + 1_000;
    private static final AmendsKind ITEMS = AmendsKind.RETURNED_ITEMS;

    private final UUID thief = UUID.randomUUID();
    private final List<LedgerChange> cost = List.of(
            new LedgerChange(thief, ReputationTarget.settlement("riverside"), "hostility", 8, "container-theft"),
            new LedgerChange(thief, ReputationTarget.player(UUID.randomUUID()), "trust", -5, "container-theft"));
    private final List<String> problems = new ArrayList<>();
    private final AmendsBook book = new AmendsBook(TextThings.INSTANCE, problems::add);

    @TempDir
    Path dir;

    private void save(H2ReputationRepository repo, long now) throws StorageException {
        repo.saveChanges(new UnsavedChanges(List.of(), List.of(), List.of(), List.of(), book.drainChanged(now)));
    }

    private AmendsBook restart(H2ReputationRepository repo, long now) throws StorageException {
        AmendsBook restarted = new AmendsBook(TextThings.INSTANCE, problems::add);
        restarted.load(repo.loadAmends(now));
        return restarted;
    }

    /** Rows left in each of the three tables. */
    private List<Integer> rows(Path database) throws Exception {
        try (Connection raw = open(database); Statement st = raw.createStatement();
             ResultSet rs = st.executeQuery("SELECT (SELECT COUNT(*) FROM amends), "
                     + "(SELECT COUNT(*) FROM amends_missing), (SELECT COUNT(*) FROM amends_cost)")) {
            rs.next();
            return List.of(rs.getInt(1), rs.getInt(2), rs.getInt(3));
        }
    }

    private static Connection open(Path database) throws Exception {
        return new org.h2.Driver().connect("jdbc:h2:file:" + database.toAbsolutePath(), new Properties());
    }

    @Test
    void whatIsOwedSurvivesARestartExactly() throws Exception {
        Path database = dir.resolve("reputation");
        String big = "x".repeat(3_000_000);
        book.owe(thief, "riverside", ITEMS, Map.of("diamond", 3, big, 2), cost, NOW, EXPIRES);
        book.owe(thief, "riverside", ITEMS, Map.of("diamond", 1), cost.subList(0, 1), NOW, EXPIRES + 1);
        List<Owed> before = book.owed(thief, "riverside", NOW);
        try (H2ReputationRepository repo = new H2ReputationRepository(database)) {
            save(repo, NOW);
        }
        try (H2ReputationRepository repo = new H2ReputationRepository(database)) {
            AmendsBook restarted = restart(repo, NOW);
            assertEquals(before, restarted.owed(thief, "riverside", NOW));
            assertTrue(restarted.drainChanged(NOW).isEmpty(), "what was just loaded is not unsaved");

            // Oldest first, still, and a new offense doesn't take the place of a stored one.
            restarted.owe(thief, "riverside", ITEMS, Map.of("dirt", 1), cost, NOW, EXPIRES);
            assertEquals(List.of(cost), restarted.repay(thief, "riverside", ITEMS, Map.of("diamond", 3, big, 2), NOW)
                    .settled());
            repo.saveChanges(new UnsavedChanges(List.of(), List.of(), List.of(), List.of(),
                    restarted.drainChanged(NOW)));
            assertEquals(List.of(Map.of("diamond", 1), Map.of("dirt", 1)),
                    restart(repo, NOW).owed(thief, "riverside", NOW).stream().map(Owed::missing).toList());
        }
        assertEquals(List.of(2, 2, 3), rows(database));
        assertEquals(List.of(), problems);
    }

    @Test
    void expiredAmendsAreNotRestoredAndAreDeleted() throws Exception {
        Path database = dir.resolve("reputation");
        book.owe(thief, "riverside", ITEMS, Map.of("diamond", 1), cost, NOW, EXPIRES);
        book.owe(thief, "riverside", ITEMS, Map.of("dirt", 1), cost, NOW, EXPIRES + 1);
        try (H2ReputationRepository repo = new H2ReputationRepository(database)) {
            save(repo, NOW);
            // While the server is off
            assertEquals(1, restart(repo, EXPIRES).owed(thief, "riverside", NOW).size());
        }
        assertEquals(List.of(1, 1, 2), rows(database));
        try (H2ReputationRepository repo = new H2ReputationRepository(database)) {
            // While it runs, without anyone asking
            save(repo, EXPIRES + 1);
        }
        assertEquals(List.of(0, 0, 0), rows(database));
    }

    @Test
    void anUnreadableItemOnlyCostsItsOwnDebtAndIsKeptUntilItExpires() throws Exception {
        book.owe(thief, "riverside", ITEMS, Map.of("diamond", 1), cost, NOW, EXPIRES);
        book.owe(thief, "riverside", ITEMS, Map.of("unknown", 1), cost, NOW, EXPIRES);
        try (H2ReputationRepository repo = new H2ReputationRepository(dir.resolve("reputation"))) {
            save(repo, NOW);
            AmendsBook restarted = restart(repo, NOW);
            assertEquals(1, restarted.owed(thief, "riverside", NOW).size());
            assertEquals(1, problems.size());

            restarted.owe(thief, "riverside", ITEMS, Map.of("dirt", 1), cost, NOW, EXPIRES);
            repo.saveChanges(new UnsavedChanges(List.of(), List.of(), List.of(), List.of(),
                    restarted.drainChanged(NOW)));
            assertEquals(3, repo.loadAmends(NOW).size());
            assertEquals(0, repo.loadAmends(EXPIRES).size());
        }
    }

    @Test
    void scoresAndAmendsAreStoredTogetherOrNotAtAll() throws Exception {
        List<LedgerEntry> scores = List.of(
                new LedgerEntry(thief, TargetType.SETTLEMENT, "riverside", "trust", 5, 1L, 0L, 0));
        book.owe(thief, "x".repeat(300), ITEMS, Map.of("diamond", 1), cost, NOW, EXPIRES); // too long to store
        try (H2ReputationRepository repo = new H2ReputationRepository(dir.resolve("reputation"))) {
            assertThrows(StorageException.class, () -> repo.saveChanges(
                    new UnsavedChanges(scores, List.of(), List.of(), List.of(), book.drainChanged(NOW))));
            assertEquals(List.of(), repo.loadLedgerEntries());
            assertEquals(List.of(), repo.loadAmends(NOW));
        }
    }

    @Test
    void anUnexpectedErrorAlsoStoresNothingAndIsReportedAsAFailedSave() throws Exception {
        book.owe(thief, "riverside", ITEMS, Map.of("emerald", 1), cost, NOW, EXPIRES);
        List<AmendsBook.StoredDebt> open = new ArrayList<>(book.drainChanged(NOW).open());
        open.add(null);
        Bounty bounty = new Bounty(thief, UUID.randomUUID(), new Reward(5, 0));
        List<Bounty> broken = new ArrayList<>(List.of(bounty));
        broken.add(null);

        try (H2ReputationRepository repo = new H2ReputationRepository(dir.resolve("reputation"))) {
            repo.saveBounties(List.of(bounty));

            assertThrows(StorageException.class, () -> repo.saveBounties(broken));
            assertThrows(StorageException.class, () -> repo.saveChanges(new UnsavedChanges(List.of(), List.of(),
                    List.of(), List.of(), new AmendsBook.Changes(open, List.of()))));

            assertEquals(List.of(bounty), repo.loadBounties());
            assertTrue(repo.loadAmends(NOW).isEmpty());
        }
    }

    @Test
    void everythingSurvivesARestart() throws Exception {
        Path database = dir.resolve("restart");
        ReputationTarget riverside = ReputationTarget.settlement("riverside");
        LedgerEntry score = new LedgerEntry(thief, TargetType.SETTLEMENT, "riverside", "trust", 5, 1L, 2L, 3, 4L);
        HistoryEntry history = HistoryEntry.record(thief, riverside, "trust", 5, "trade", 1L);
        Visit visit = new Visit(thief, "riverside");
        Count count = new Count(1, "trade", thief, "riverside", 2);
        Bounty bounty = new Bounty(thief, UUID.randomUUID(), new Reward(7, 0));
        try (H2ReputationRepository repo = new H2ReputationRepository(database)) {
            repo.saveChanges(new UnsavedChanges(List.of(score), List.of(visit), List.of(history), List.of(count),
                    AmendsBook.Changes.NONE));
            repo.saveChanges(new UnsavedChanges(List.of(), List.of(visit), List.of(), List.of(),
                    AmendsBook.Changes.NONE)); // the same visit again is stored once
            repo.saveBounties(List.of(bounty));
        }

        try (H2ReputationRepository repo = new H2ReputationRepository(database)) {
            assertEquals(List.of(score), repo.loadLedgerEntries());
            assertEquals(1, repo.loadRecentHistory(TargetType.SETTLEMENT, "riverside", null, 10).size());
            assertEquals(List.of(visit), repo.loadVisits());
            assertEquals(List.of(count), repo.loadDailyCounts());
            assertEquals(List.of(bounty), repo.loadBounties());

            assertEquals(List.of(), repo.loadAmends(NOW));
            book.owe(thief, "riverside", ITEMS, Map.of("diamond", 1), cost, NOW, EXPIRES);
            save(repo, NOW);
            assertEquals(1, restart(repo, NOW).owed(thief, "riverside", NOW).size());
        }
    }
}
