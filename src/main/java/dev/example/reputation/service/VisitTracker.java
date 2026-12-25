package dev.example.reputation.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Which settlements each player has ever entered. Bukkit-free; every method
 * must be called on the main thread.
 */
public final class VisitTracker {

    public record Visit(UUID player, String settlementId) {
    }

    private final Set<Visit> visits = new HashSet<>();
    private final List<Visit> pending = new ArrayList<>();

    public void load(List<Visit> stored) {
        visits.clear();
        visits.addAll(stored);
    }

    /** @return true exactly once per player and settlement */
    public boolean recordVisit(UUID player, String settlementId) {
        Visit visit = new Visit(player, settlementId);
        if (!visits.add(visit)) {
            return false;
        }
        pending.add(visit);
        return true;
    }

    /** Returns and clears the visits not yet handed to storage. */
    public List<Visit> drainPending() {
        List<Visit> drained = List.copyOf(pending);
        pending.clear();
        return drained;
    }

    /** Puts back visits whose save failed. */
    public void requeue(List<Visit> failed) {
        pending.addAll(failed);
    }
}
