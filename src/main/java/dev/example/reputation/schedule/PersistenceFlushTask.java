package dev.example.reputation.schedule;

import dev.example.reputation.service.AmendsBook;
import dev.example.reputation.service.BountyBook;
import dev.example.reputation.service.DailyLimiter;
import dev.example.reputation.service.ReputationService;
import dev.example.reputation.service.UnsavedChanges;
import dev.example.reputation.service.VisitTracker;
import dev.example.reputation.storage.ReputationRepository;
import dev.example.reputation.storage.StorageThread;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

/**
 * Periodically collects what changed on the main thread (cheap, in-memory
 * only) and has the storage thread write it. Skips a cycle rather than piling
 * up if the previous write is still under way. Changes that could not be
 * written are put back and tried again with the next ones, and so are bounties,
 * which are otherwise saved as soon as they change.
 */
public final class PersistenceFlushTask implements Runnable {

    private final ReputationService service;
    private final VisitTracker visits;
    private final DailyLimiter limiter;
    private final AmendsBook amends;
    private final BountyBook bounties;
    private final ReputationRepository repository;
    private final StorageThread storage;
    private final Logger logger;
    private final AtomicBoolean writing = new AtomicBoolean(false);
    private final AtomicReference<UnsavedChanges> failed = new AtomicReference<>();
    /** Whether the stored bounties may be out of date. */
    private final AtomicBoolean bountiesUnsaved = new AtomicBoolean(false);

    public PersistenceFlushTask(ReputationService service, VisitTracker visits, DailyLimiter limiter,
            AmendsBook amends, BountyBook bounties, ReputationRepository repository, StorageThread storage,
            Logger logger) {
        this.service = service;
        this.visits = visits;
        this.limiter = limiter;
        this.amends = amends;
        this.bounties = bounties;
        this.repository = repository;
        this.storage = storage;
        this.logger = logger;
    }

    @Override
    public void run() {
        if (!writing.compareAndSet(false, true)) {
            return;
        }
        UnsavedChanges changes = collect();
        if (changes.isEmpty() && !bountiesUnsaved.get()) {
            writing.set(false);
            return;
        }
        storage.submit(() -> {
            try {
                writeChanges(changes);
                writeBounties();
            } finally {
                writing.set(false);
            }
        });
    }

    /**
     * Saves everything, then copies the database. Main thread only.
     *
     * @param file the zip file to write
     * @param done completes when the file is written, or fails if either step failed
     * @return false, having done nothing, if a write is still under way; ask again next tick
     */
    public boolean backUpTo(Path file, CompletableFuture<Void> done) {
        if (!writing.compareAndSet(false, true)) {
            return false;
        }
        UnsavedChanges changes = collect();
        storage.submit(() -> {
            try {
                // Both, so that one failing doesn't cost the other.
                if (!(writeChanges(changes) & writeBounties())) {
                    throw new StorageException("recent changes could not be saved");
                }
                repository.backUpTo(file);
                done.complete(null);
            } catch (StorageException | RuntimeException e) {
                done.completeExceptionally(e);
            } finally {
                writing.set(false);
            }
        });
        return true;
    }

    /** @return whether there is nothing left to save */
    private boolean writeChanges(UnsavedChanges changes) {
        if (changes.isEmpty()) {
            return true;
        }
        try {
            repository.saveChanges(changes);
            return true;
        } catch (StorageException e) {
            failed.set(changes);
            logger.severe("Could not save recent changes; will try again: " + e.getMessage());
            return false;
        }
    }

    /** Everything not saved yet, including what a previous attempt failed to. Main thread only. */
    public UnsavedChanges collect() {
        UnsavedChanges unsaved = failed.getAndSet(null);
        if (unsaved != null) {
            unsaved.putBack(service, visits, limiter, amends);
        }
        return UnsavedChanges.take(service, visits, limiter, amends, System.currentTimeMillis());
    }

    /** Saves right away rather than with the next flush: these are players' emeralds. */
    public void saveBounties() {
        bountiesUnsaved.set(true);
        storage.submit(this::writeBounties);
    }

    /**
     * Storage thread only. Reads the bounties as they are now, not as they were when the save was
     * requested, so a retry never stores an older state than an earlier save did.
     *
     * @return whether they are saved
     */
    private boolean writeBounties() {
        // Cleared before reading, so a change made from here on is saved again.
        if (!bountiesUnsaved.getAndSet(false)) {
            return true;
        }
        boolean saved = false;
        try {
            repository.saveBounties(bounties.all());
            saved = true;
        } catch (StorageException e) {
            logger.severe(e.getMessage() + ". Will try again with the next periodic save.");
        } finally {
            if (!saved) {
                bountiesUnsaved.set(true);
            }
        }
        return saved;
    }
}
