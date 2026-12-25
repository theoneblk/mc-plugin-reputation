package dev.example.reputation.storage;

import dev.example.reputation.domain.HistoryEntry;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.TargetType;
import dev.example.reputation.service.AmendsBook.StoredDebt;
import dev.example.reputation.service.BountyBook.Bounty;
import dev.example.reputation.service.DailyLimiter.Count;
import dev.example.reputation.service.ReputationLedger.LedgerEntry;
import dev.example.reputation.service.UnsavedChanges;
import dev.example.reputation.service.VisitTracker.Visit;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * Storage boundary. The rest of the plugin only knows this interface, so the
 * H2 implementation can later be joined by another database.
 *
 * <p>Must only be called through {@link dev.example.worldcore.api.SaveQueue}, except during startup
 * and shutdown.
 */
public interface ReputationRepository extends AutoCloseable {

    List<ReputationCategory> loadCategories() throws StorageException;

    List<LedgerEntry> loadLedgerEntries() throws StorageException;

    /** Replaces the stored category registry with exactly this list. */
    void saveCategories(List<ReputationCategory> categories) throws StorageException;

    List<Bounty> loadBounties() throws StorageException;

    /** Replaces the stored bounties with exactly these. */
    void saveBounties(List<Bounty> bounties) throws StorageException;

    /**
     * Updates the given scores, daily counts and amends, adds the given visits, and appends to the history, leaving
     * everything else as it is except counts from other days, which may be dropped. Stores all of it or, on failure, none of it, so it is safe to try again.
     */
    void saveChanges(UnsavedChanges changes) throws StorageException;

    /** Most recent history for a target, optionally filtered to one actor, newest first. */
    List<HistoryEntry> loadRecentHistory(TargetType targetType, String targetId, UUID actorFilter,
            int limit) throws StorageException;

    List<Count> loadDailyCounts() throws StorageException;

    List<Visit> loadVisits() throws StorageException;

    /** Deletes what players can no longer make amends for, and returns the rest, oldest first. */
    List<StoredDebt> loadAmends(long nowMillis) throws StorageException;

    /** Writes a copy of everything stored to a new zip file. */
    void backUpTo(Path file) throws StorageException;

    @Override
    void close();
}
