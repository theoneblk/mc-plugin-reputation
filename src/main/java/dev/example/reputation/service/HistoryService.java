package dev.example.reputation.service;

import dev.example.reputation.domain.HistoryEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * Buffers append-only history entries between scheduled flushes to storage.
 * Bukkit-free; every mutation must happen on the main thread, same as
 * {@link ReputationLedger}, so the periodic flush task can safely drain and
 * hand a snapshot to an async writer.
 */
public final class HistoryService {

    private final List<HistoryEntry> pending = new ArrayList<>();

    public void record(HistoryEntry entry) {
        pending.add(entry);
    }

    /** Returns and clears everything recorded since the last drain. */
    public List<HistoryEntry> drainPending() {
        List<HistoryEntry> drained = List.copyOf(pending);
        pending.clear();
        return drained;
    }

    /** Puts back entries whose save failed, before anything recorded since. */
    public void requeue(List<HistoryEntry> failed) {
        pending.addAll(0, failed);
    }

    /** Everything recorded since the last drain, oldest first, left in place. */
    public List<HistoryEntry> pending() {
        return List.copyOf(pending);
    }

    public int pendingSize() {
        return pending.size();
    }
}
