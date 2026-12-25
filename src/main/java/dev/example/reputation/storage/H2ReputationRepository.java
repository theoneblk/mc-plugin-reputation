package dev.example.reputation.storage;

import dev.example.reputation.domain.AmendsKind;
import dev.example.reputation.domain.HistoryEntry;
import dev.example.reputation.domain.LedgerChange;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.TargetType;
import dev.example.reputation.service.AmendsBook;
import dev.example.reputation.service.AmendsBook.StoredDebt;
import dev.example.reputation.service.AmendsBook.StoredThing;
import dev.example.reputation.service.BountyBook.Bounty;
import dev.example.reputation.service.BountyBook.Reward;
import dev.example.reputation.service.DailyLimiter.Count;
import dev.example.reputation.service.ReputationLedger.LedgerEntry;
import dev.example.reputation.service.UnsavedChanges;
import dev.example.reputation.service.VisitTracker.Visit;
import dev.example.worldcore.api.Database;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * File-backed H2 storage using a single connection.
 *
 * <p>A single connection is deliberate: while the server runs, everything goes
 * through {@link dev.example.worldcore.api.SaveQueue}, so a pool would add lifecycle complexity
 * without benefit. Methods are synchronized so startup and shutdown calls
 * cannot overlap a running batch.
 */
public final class H2ReputationRepository implements ReputationRepository {

    private static final String UPSERT_CATEGORY =
            "MERGE INTO categories (id, display_name) KEY (id) VALUES (?, ?)";
    private static final String UPSERT_LEDGER_ENTRY =
            "MERGE INTO ledger_entries (actor_id, target_type, target_id, category_id, score, "
                    + "last_updated, locked_until, severe_streak, last_severe) "
                    + "KEY (actor_id, target_type, target_id, category_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String INSERT_HISTORY =
            "INSERT INTO history_entries (actor_id, target_type, target_id, category_id, delta, cause, "
                    + "created_at) VALUES (?, ?, ?, ?, ?, ?, ?)";

    private final Database database;

    /** @param databasePath path without extension; H2 appends {@code .mv.db} */
    public H2ReputationRepository(Path databasePath) throws StorageException {
        database = Database.open(databasePath, Schema.TABLES, Schema.UPGRADES);
    }

    @Override
    public synchronized List<ReputationCategory> loadCategories() throws StorageException {
        List<ReputationCategory> result = new ArrayList<>();
        String sql = "SELECT id, display_name FROM categories";
        try {
            database.query(sql, rs -> {
                result.add(new ReputationCategory(rs.getString(1), rs.getString(2)));
            });
        } catch (SQLException e) {
            throw new StorageException("Could not load categories: " + e.getMessage(), e);
        }
        return result;
    }

    @Override
    public synchronized List<LedgerEntry> loadLedgerEntries() throws StorageException {
        List<LedgerEntry> result = new ArrayList<>();
        String sql = "SELECT actor_id, target_type, target_id, category_id, score, last_updated, "
                + "locked_until, severe_streak, last_severe FROM ledger_entries";
        try {
            database.query(sql, rs -> {
                result.add(new LedgerEntry(
                        UUID.fromString(rs.getString(1)),
                        TargetType.valueOf(rs.getString(2)),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getInt(5),
                        rs.getLong(6),
                        rs.getLong(7),
                        rs.getInt(8),
                        rs.getLong(9)));
            });
        } catch (SQLException e) {
            throw new StorageException("Could not load ledger entries: " + e.getMessage(), e);
        }
        return result;
    }

    @Override
    public synchronized List<HistoryEntry> loadRecentHistory(TargetType targetType, String targetId,
            UUID actorFilter, int limit) throws StorageException {
        List<HistoryEntry> result = new ArrayList<>();
        String sql = "SELECT id, actor_id, target_type, target_id, category_id, delta, cause, created_at "
                + "FROM history_entries WHERE target_type = ? AND target_id = ?"
                + (actorFilter != null ? " AND actor_id = ?" : "")
                + " ORDER BY created_at DESC, id DESC LIMIT ?";
        List<Object> values = new ArrayList<>(List.of(targetType.name(), targetId));
        if (actorFilter != null) {
            values.add(actorFilter.toString());
        }
        values.add(limit);
        try {
            database.query(sql, rs -> result.add(new HistoryEntry(
                    rs.getLong(1),
                    UUID.fromString(rs.getString(2)),
                    TargetType.valueOf(rs.getString(3)),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getInt(6),
                    rs.getString(7),
                    rs.getLong(8))), values.toArray());
        } catch (SQLException e) {
            throw new StorageException("Could not load history: " + e.getMessage(), e);
        }
        return result;
    }

    @Override
    public synchronized void saveCategories(List<ReputationCategory> categories) throws StorageException {
        inTransaction("Could not save categories", () -> {
            database.update("DELETE FROM categories");
            database.batch(UPSERT_CATEGORY, categories,
                    category -> new Object[] {category.id(), category.displayName()});
        });
    }

    @Override
    public synchronized void saveChanges(UnsavedChanges changes) throws StorageException {
        inTransaction("Could not save changes", () -> {
            writeScores(changes.scores());
            writeVisits(changes.visits());
            writeHistory(changes.history());
            writeDailyCounts(changes.dailyCounts());
            writeAmends(changes.amends());
        });
    }

    private void writeScores(List<LedgerEntry> entries) throws SQLException {
        database.batch(UPSERT_LEDGER_ENTRY, entries, entry -> new Object[] {entry.actor().toString(),
                entry.targetType().name(), entry.targetId(), entry.categoryId(), entry.score(),
                entry.lastUpdatedMillis(), entry.lockedUntilMillis(), entry.severeStreak(), entry.lastSevereMillis()});
    }

    private void writeHistory(List<HistoryEntry> entries) throws SQLException {
        database.batch(INSERT_HISTORY, entries, entry -> new Object[] {entry.actor().toString(),
                entry.targetType().name(), entry.targetId(), entry.categoryId(), entry.delta(), entry.cause(),
                entry.timestampMillis()});
    }

    @Override
    public synchronized List<Visit> loadVisits() throws StorageException {
        List<Visit> result = new ArrayList<>();
        try {
            database.query("SELECT player_id, settlement_id FROM settlement_visits", rs -> {
                result.add(new Visit(UUID.fromString(rs.getString(1)), rs.getString(2)));
            });
        } catch (SQLException e) {
            throw new StorageException("Could not load settlement visits: " + e.getMessage(), e);
        }
        return result;
    }

    private void writeVisits(List<Visit> visits) throws SQLException {
        database.batch("MERGE INTO settlement_visits (player_id, settlement_id) "
                        + "KEY (player_id, settlement_id) VALUES (?, ?)", visits,
                visit -> new Object[] {visit.player().toString(), visit.settlementId()});
    }

    @Override
    public synchronized List<Count> loadDailyCounts() throws StorageException {
        List<Count> result = new ArrayList<>();
        try {
            database.query("SELECT count_day, kind, player_id, settlement_id, used FROM daily_counts", rs -> {
                result.add(new Count(rs.getLong(1), rs.getString(2), UUID.fromString(rs.getString(3)),
                        rs.getString(4), rs.getInt(5)));
            });
        } catch (SQLException e) {
            throw new StorageException("Could not load daily counts: " + e.getMessage(), e);
        }
        return result;
    }

    /** All counts saved together are from the same day; only that day's are worth keeping. */
    private void writeDailyCounts(List<Count> counts) throws SQLException {
        if (counts.isEmpty()) {
            return;
        }
        database.update("DELETE FROM daily_counts WHERE count_day <> ?", counts.getFirst().day());
        database.batch("MERGE INTO daily_counts (count_day, kind, player_id, settlement_id, used) "
                        + "KEY (kind, player_id, settlement_id) VALUES (?, ?, ?, ?, ?)", counts,
                count -> new Object[] {count.day(), count.kind(), count.player().toString(), count.settlementId(),
                        count.used()});
    }

    @Override
    public synchronized List<StoredDebt> loadAmends(long nowMillis) throws StorageException {
        List<StoredDebt> result = new ArrayList<>();
        try {
            database.update("DELETE FROM amends WHERE expires_at <= ?", nowMillis);
            database.query("SELECT id, player_id, settlement_id, kind, expires_at FROM amends ORDER BY id", rs -> {
                long id = rs.getLong(1);
                result.add(new StoredDebt(id, UUID.fromString(rs.getString(2)), rs.getString(3),
                        AmendsKind.valueOf(rs.getString(4)), loadMissing(id), loadCost(id), rs.getLong(5)));
            });
        } catch (SQLException e) {
            throw new StorageException("Could not load amends: " + e.getMessage(), e);
        }
        return result;
    }

    private List<StoredThing> loadMissing(long amendsId) throws SQLException, StorageException {
        List<StoredThing> result = new ArrayList<>();
        database.query("SELECT thing, amount FROM amends_missing WHERE amends_id = ? ORDER BY line",
                rs -> result.add(new StoredThing(rs.getBytes(1), rs.getInt(2))), amendsId);
        return result;
    }

    private List<LedgerChange> loadCost(long amendsId) throws SQLException, StorageException {
        List<LedgerChange> result = new ArrayList<>();
        database.query("SELECT actor_id, target_type, target_id, category_id, delta, cause FROM amends_cost "
                + "WHERE amends_id = ? ORDER BY line", rs -> result.add(new LedgerChange(
                        UUID.fromString(rs.getString(1)),
                        new ReputationTarget(TargetType.valueOf(rs.getString(2)), rs.getString(3)),
                        rs.getString(4), rs.getInt(5), rs.getString(6))), amendsId);
        return result;
    }

    /** Replaces each open debt as a whole; what it takes and what it cost go with it. */
    private void writeAmends(AmendsBook.Changes changes) throws SQLException {
        if (changes.isEmpty()) {
            return;
        }
        List<Long> replaced = new ArrayList<>(changes.gone());
        List<Object[]> missing = new ArrayList<>();
        List<Object[]> cost = new ArrayList<>();
        for (StoredDebt debt : changes.open()) {
            replaced.add(debt.id());
            int line = 0;
            for (StoredThing thing : debt.missing()) {
                missing.add(new Object[] {debt.id(), line++, thing.data(), thing.amount()});
            }
            line = 0;
            for (LedgerChange change : debt.cost()) {
                cost.add(new Object[] {debt.id(), line++, change.actor().toString(), change.target().type().name(),
                        change.target().id(), change.categoryId(), change.delta(), change.cause()});
            }
        }
        database.batch("DELETE FROM amends WHERE id = ?", replaced, id -> new Object[] {id});
        database.batch("INSERT INTO amends (id, player_id, settlement_id, kind, expires_at) VALUES (?, ?, ?, ?, ?)",
                changes.open(), debt -> new Object[] {debt.id(), debt.player().toString(), debt.settlementId(),
                        debt.kind().name(), debt.expiresAt()});
        database.batch("INSERT INTO amends_missing (amends_id, line, thing, amount) VALUES (?, ?, ?, ?)",
                missing, row -> row);
        database.batch("INSERT INTO amends_cost (amends_id, line, actor_id, target_type, target_id, category_id, "
                + "delta, cause) VALUES (?, ?, ?, ?, ?, ?, ?, ?)", cost, row -> row);
    }

    @Override
    public synchronized List<Bounty> loadBounties() throws StorageException {
        List<Bounty> result = new ArrayList<>();
        try {
            database.query("SELECT target_id, placer_id, emeralds, money FROM bounties", rs -> {
                result.add(new Bounty(UUID.fromString(rs.getString(1)), UUID.fromString(rs.getString(2)),
                        new Reward(rs.getInt(3), rs.getLong(4))));
            });
        } catch (SQLException e) {
            throw new StorageException("Could not load bounties: " + e.getMessage(), e);
        }
        return result;
    }

    @Override
    public synchronized void saveBounties(List<Bounty> bounties) throws StorageException {
        inTransaction("Could not save bounties", () -> {
            database.update("DELETE FROM bounties");
            database.batch("INSERT INTO bounties (target_id, placer_id, emeralds, money) VALUES (?, ?, ?, ?)", bounties,
                    bounty -> new Object[] {bounty.target().toString(), bounty.placer().toString(),
                            bounty.reward().emeralds(), bounty.reward().money()});
        });
    }

    private interface SqlWork {
        void run() throws SQLException;
    }

    /** Either all of the work is stored or none of it. */
    private void inTransaction(String failure, SqlWork work) throws StorageException {
        try {
            database.inTransaction(connection -> work.run());
        } catch (SQLException | RuntimeException e) {
            throw new StorageException(failure + ": " + e.getMessage(), e);
        }
    }

    @Override
    public void backUpTo(Path file) throws StorageException {
        database.backUpTo(file);
    }

    @Override
    public synchronized void close() {
        database.close();
    }
}
