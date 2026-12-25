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
import dev.example.reputation.service.DailyLimiter.Count;
import dev.example.reputation.service.ReputationLedger.LedgerEntry;
import dev.example.reputation.service.UnsavedChanges;
import dev.example.reputation.service.VisitTracker.Visit;
import dev.example.worldcore.api.Database;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * File-backed H2 storage using a single connection.
 *
 * <p>A single connection is deliberate: while the server runs, everything goes
 * through {@link StorageThread}, so a pool would add lifecycle complexity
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
        try {
            database = Database.open(databasePath, Schema.TABLES);
        } catch (SQLException e) {
            throw new StorageException("Could not open the database: " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized List<ReputationCategory> loadCategories() throws StorageException {
        List<ReputationCategory> result = new ArrayList<>();
        String sql = "SELECT id, display_name FROM categories";
        try (PreparedStatement ps = database.connection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new ReputationCategory(rs.getString(1), rs.getString(2)));
            }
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
        try (PreparedStatement ps = database.connection().prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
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
            }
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
        try (PreparedStatement ps = database.connection().prepareStatement(sql)) {
            int index = 1;
            ps.setString(index++, targetType.name());
            ps.setString(index++, targetId);
            if (actorFilter != null) {
                ps.setString(index++, actorFilter.toString());
            }
            ps.setInt(index, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new HistoryEntry(
                            rs.getLong(1),
                            UUID.fromString(rs.getString(2)),
                            TargetType.valueOf(rs.getString(3)),
                            rs.getString(4),
                            rs.getString(5),
                            rs.getInt(6),
                            rs.getString(7),
                            rs.getLong(8)));
                }
            }
        } catch (SQLException e) {
            throw new StorageException("Could not load history: " + e.getMessage(), e);
        }
        return result;
    }

    @Override
    public synchronized void saveCategories(List<ReputationCategory> categories) throws StorageException {
        inTransaction("Could not save categories", () -> {
            try (Statement st = database.connection().createStatement()) {
                st.execute("DELETE FROM categories");
            }
            try (PreparedStatement ps = database.connection().prepareStatement(UPSERT_CATEGORY)) {
                for (ReputationCategory category : categories) {
                    ps.setString(1, category.id());
                    ps.setString(2, category.displayName());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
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
        if (entries.isEmpty()) {
            return;
        }
        try (PreparedStatement ps = database.connection().prepareStatement(UPSERT_LEDGER_ENTRY)) {
            for (LedgerEntry entry : entries) {
                bindLedgerEntry(ps, entry);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void bindLedgerEntry(PreparedStatement ps, LedgerEntry entry) throws SQLException {
        ps.setString(1, entry.actor().toString());
        ps.setString(2, entry.targetType().name());
        ps.setString(3, entry.targetId());
        ps.setString(4, entry.categoryId());
        ps.setInt(5, entry.score());
        ps.setLong(6, entry.lastUpdatedMillis());
        ps.setLong(7, entry.lockedUntilMillis());
        ps.setInt(8, entry.severeStreak());
        ps.setLong(9, entry.lastSevereMillis());
    }

    private void writeHistory(List<HistoryEntry> entries) throws SQLException {
        if (entries.isEmpty()) {
            return;
        }
        try (PreparedStatement ps = database.connection().prepareStatement(INSERT_HISTORY)) {
            for (HistoryEntry entry : entries) {
                ps.setString(1, entry.actor().toString());
                ps.setString(2, entry.targetType().name());
                ps.setString(3, entry.targetId());
                ps.setString(4, entry.categoryId());
                ps.setInt(5, entry.delta());
                ps.setString(6, entry.cause());
                ps.setLong(7, entry.timestampMillis());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    @Override
    public synchronized List<Visit> loadVisits() throws StorageException {
        List<Visit> result = new ArrayList<>();
        try (PreparedStatement ps = database.connection().prepareStatement(
                "SELECT player_id, settlement_id FROM settlement_visits");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new Visit(UUID.fromString(rs.getString(1)), rs.getString(2)));
            }
        } catch (SQLException e) {
            throw new StorageException("Could not load settlement visits: " + e.getMessage(), e);
        }
        return result;
    }

    private void writeVisits(List<Visit> visits) throws SQLException {
        if (visits.isEmpty()) {
            return;
        }
        try (PreparedStatement ps = database.connection().prepareStatement(
                "MERGE INTO settlement_visits (player_id, settlement_id) "
                        + "KEY (player_id, settlement_id) VALUES (?, ?)")) {
            for (Visit visit : visits) {
                ps.setString(1, visit.player().toString());
                ps.setString(2, visit.settlementId());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    @Override
    public synchronized List<Count> loadDailyCounts() throws StorageException {
        List<Count> result = new ArrayList<>();
        try (PreparedStatement ps = database.connection().prepareStatement(
                "SELECT count_day, kind, player_id, settlement_id, used FROM daily_counts");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new Count(rs.getLong(1), rs.getString(2), UUID.fromString(rs.getString(3)),
                        rs.getString(4), rs.getInt(5)));
            }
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
        try (PreparedStatement ps = database.connection().prepareStatement("DELETE FROM daily_counts WHERE count_day <> ?")) {
            ps.setLong(1, counts.getFirst().day());
            ps.executeUpdate();
        }
        try (PreparedStatement ps = database.connection().prepareStatement(
                "MERGE INTO daily_counts (count_day, kind, player_id, settlement_id, used) "
                        + "KEY (kind, player_id, settlement_id) VALUES (?, ?, ?, ?, ?)")) {
            for (Count count : counts) {
                ps.setLong(1, count.day());
                ps.setString(2, count.kind());
                ps.setString(3, count.player().toString());
                ps.setString(4, count.settlementId());
                ps.setInt(5, count.used());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    @Override
    public synchronized List<StoredDebt> loadAmends(long nowMillis) throws StorageException {
        List<StoredDebt> result = new ArrayList<>();
        try {
            try (PreparedStatement ps = database.connection().prepareStatement("DELETE FROM amends WHERE expires_at <= ?")) {
                ps.setLong(1, nowMillis);
                ps.executeUpdate();
            }
            try (Statement st = database.connection().createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT id, player_id, settlement_id, kind, expires_at FROM amends ORDER BY id")) {
                while (rs.next()) {
                    long id = rs.getLong(1);
                    result.add(new StoredDebt(id, UUID.fromString(rs.getString(2)), rs.getString(3),
                            AmendsKind.valueOf(rs.getString(4)), loadMissing(id), loadCost(id), rs.getLong(5)));
                }
            }
        } catch (SQLException e) {
            throw new StorageException("Could not load amends: " + e.getMessage(), e);
        }
        return result;
    }

    private List<StoredThing> loadMissing(long amendsId) throws SQLException {
        List<StoredThing> result = new ArrayList<>();
        try (PreparedStatement ps = database.connection().prepareStatement(
                "SELECT thing, amount FROM amends_missing WHERE amends_id = ? ORDER BY line")) {
            ps.setLong(1, amendsId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new StoredThing(rs.getBytes(1), rs.getInt(2)));
                }
            }
        }
        return result;
    }

    private List<LedgerChange> loadCost(long amendsId) throws SQLException {
        List<LedgerChange> result = new ArrayList<>();
        try (PreparedStatement ps = database.connection().prepareStatement(
                "SELECT actor_id, target_type, target_id, category_id, delta, cause FROM amends_cost "
                        + "WHERE amends_id = ? ORDER BY line")) {
            ps.setLong(1, amendsId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new LedgerChange(UUID.fromString(rs.getString(1)),
                            new ReputationTarget(TargetType.valueOf(rs.getString(2)), rs.getString(3)),
                            rs.getString(4), rs.getInt(5), rs.getString(6)));
                }
            }
        }
        return result;
    }

    /** Replaces each open debt as a whole; what it takes and what it cost go with it. */
    private void writeAmends(AmendsBook.Changes changes) throws SQLException {
        if (changes.isEmpty()) {
            return;
        }
        try (PreparedStatement delete = database.connection().prepareStatement("DELETE FROM amends WHERE id = ?");
             PreparedStatement amends = database.connection().prepareStatement(
                     "INSERT INTO amends (id, player_id, settlement_id, kind, expires_at) VALUES (?, ?, ?, ?, ?)");
             PreparedStatement missing = database.connection().prepareStatement(
                     "INSERT INTO amends_missing (amends_id, line, thing, amount) VALUES (?, ?, ?, ?)");
             PreparedStatement cost = database.connection().prepareStatement(
                     "INSERT INTO amends_cost (amends_id, line, actor_id, target_type, target_id, category_id, "
                             + "delta, cause) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")) {
            for (long id : changes.gone()) {
                delete.setLong(1, id);
                delete.addBatch();
            }
            for (StoredDebt debt : changes.open()) {
                delete.setLong(1, debt.id());
                delete.addBatch();
                amends.setLong(1, debt.id());
                amends.setString(2, debt.player().toString());
                amends.setString(3, debt.settlementId());
                amends.setString(4, debt.kind().name());
                amends.setLong(5, debt.expiresAt());
                amends.addBatch();
                int line = 0;
                for (StoredThing thing : debt.missing()) {
                    missing.setLong(1, debt.id());
                    missing.setInt(2, line++);
                    missing.setBytes(3, thing.data());
                    missing.setInt(4, thing.amount());
                    missing.addBatch();
                }
                line = 0;
                for (LedgerChange change : debt.cost()) {
                    cost.setLong(1, debt.id());
                    cost.setInt(2, line++);
                    cost.setString(3, change.actor().toString());
                    cost.setString(4, change.target().type().name());
                    cost.setString(5, change.target().id());
                    cost.setString(6, change.categoryId());
                    cost.setInt(7, change.delta());
                    cost.setString(8, change.cause());
                    cost.addBatch();
                }
            }
            delete.executeBatch();
            amends.executeBatch();
            missing.executeBatch();
            cost.executeBatch();
        }
    }

    @Override
    public synchronized List<Bounty> loadBounties() throws StorageException {
        List<Bounty> result = new ArrayList<>();
        try (PreparedStatement ps = database.connection().prepareStatement(
                "SELECT target_id, placer_id, emeralds FROM bounties");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new Bounty(UUID.fromString(rs.getString(1)), UUID.fromString(rs.getString(2)),
                        rs.getInt(3)));
            }
        } catch (SQLException e) {
            throw new StorageException("Could not load bounties: " + e.getMessage(), e);
        }
        return result;
    }

    @Override
    public synchronized void saveBounties(List<Bounty> bounties) throws StorageException {
        inTransaction("Could not save bounties", () -> {
            try (Statement st = database.connection().createStatement()) {
                st.execute("DELETE FROM bounties");
            }
            try (PreparedStatement ps = database.connection().prepareStatement(
                    "INSERT INTO bounties (target_id, placer_id, emeralds) VALUES (?, ?, ?)")) {
                for (Bounty bounty : bounties) {
                    ps.setString(1, bounty.target().toString());
                    ps.setString(2, bounty.placer().toString());
                    ps.setInt(3, bounty.emeralds());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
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
        try {
            database.backUpTo(file);
        } catch (SQLException e) {
            throw new StorageException("Could not back up to " + file + ": " + e.getMessage(), e);
        }
    }

    @Override
    public synchronized void close() {
        try {
            database.close();
        } catch (SQLException ignored) {
            // best effort
        }
    }
}
