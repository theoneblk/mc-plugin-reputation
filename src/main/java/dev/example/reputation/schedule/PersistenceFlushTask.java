package dev.example.reputation.schedule;

import dev.example.reputation.service.AmendsBook;
import dev.example.reputation.service.BountyBook;
import dev.example.reputation.service.DailyLimiter;
import dev.example.reputation.service.ReputationService;
import dev.example.reputation.service.UnsavedChanges;
import dev.example.reputation.service.VisitTracker;
import dev.example.reputation.storage.ReputationRepository;
import dev.example.worldcore.api.BatchSaver;
import dev.example.worldcore.api.SaveQueue;
import dev.example.worldcore.api.StorageException;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/**
 * Periodically collects what changed on the main thread (cheap, in-memory
 * only) and has it written off the main thread. Skips a cycle rather than piling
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
    private final SaveQueue storage;
    private final Logger logger;
    private final BatchSaver<UnsavedChanges> saver;
    /** Whether the stored bounties may be out of date. */
    private final AtomicBoolean bountiesUnsaved = new AtomicBoolean(false);

    public PersistenceFlushTask(ReputationService service, VisitTracker visits, DailyLimiter limiter,
            AmendsBook amends, BountyBook bounties, ReputationRepository repository, SaveQueue storage,
            Executor mainThread, Logger logger) {
        this.service = service;
        this.visits = visits;
        this.limiter = limiter;
        this.amends = amends;
        this.bounties = bounties;
        this.repository = repository;
        this.storage = storage;
        this.logger = logger;
        this.saver = new BatchSaver<>(storage, mainThread, logger, "reputation changes", new Changes());
    }

    @Override
    public void run() {
        saver.save();
        if (bountiesUnsaved.get()) {
            storage.execute(this::writeBounties);
        }
    }

    /**
     * Saves everything, then copies the database. Main thread only.
     *
     * @param file the zip file to write
     * @return a future that fails if either step failed
     */
    public CompletableFuture<Void> backUpTo(Path file) {
        return saver.saveThen(() -> {
            if (!writeBounties()) {
                throw new StorageException("bounties could not be saved");
            }
            repository.backUpTo(file);
        });
    }

    /** Finishes the queue and saves every change but the bounties. See {@link BatchSaver#finish}. */
    public void finish(long timeoutSeconds) {
        saver.finish(timeoutSeconds);
    }

    /** Saves right away rather than with the next flush: these are players' emeralds. */
    public void saveBounties() {
        bountiesUnsaved.set(true);
        storage.execute(this::writeBounties);
    }

    /**
     * Only as queued work. Reads the bounties as they are now, not as they were when the save was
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

    private final class Changes implements BatchSaver.Changes<UnsavedChanges> {

        @Override
        public UnsavedChanges take() {
            return UnsavedChanges.take(service, visits, limiter, amends, System.currentTimeMillis());
        }

        @Override
        public boolean isEmpty(UnsavedChanges batch) {
            return batch.isEmpty();
        }

        @Override
        public void putBack(UnsavedChanges batch) {
            batch.putBack(service, visits, limiter, amends);
        }

        @Override
        public void write(UnsavedChanges batch) throws StorageException {
            repository.saveChanges(batch);
        }
    }
}
