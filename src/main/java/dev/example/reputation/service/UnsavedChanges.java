package dev.example.reputation.service;

import dev.example.reputation.domain.HistoryEntry;
import dev.example.reputation.service.DailyLimiter.Count;
import dev.example.reputation.service.ReputationLedger.LedgerEntry;
import dev.example.reputation.service.VisitTracker.Visit;

import java.util.List;

/** Everything that changed since the last save, taken on the main thread and written on another. */
public record UnsavedChanges(List<LedgerEntry> scores, List<Visit> visits, List<HistoryEntry> history,
        List<Count> dailyCounts, AmendsBook.Changes amends) {

    public static UnsavedChanges take(ReputationService service, VisitTracker visits, DailyLimiter limiter,
            AmendsBook amends, long nowMillis) {
        return new UnsavedChanges(service.ledger().drainChanged(), visits.drainPending(),
                service.history().drainPending(), limiter.drainChanged(), amends.drainChanged(nowMillis));
    }

    /** Puts changes whose save failed back, to be saved again in whatever state they are in by then. */
    public void putBack(ReputationService service, VisitTracker visitTracker, DailyLimiter limiter,
            AmendsBook amendsBook) {
        service.ledger().markChanged(scores);
        visitTracker.requeue(visits);
        service.history().requeue(history);
        limiter.markChanged(dailyCounts);
        amendsBook.markChanged(amends);
    }

    public boolean isEmpty() {
        return scores.isEmpty() && visits.isEmpty() && history.isEmpty() && dailyCounts.isEmpty()
                && amends.isEmpty();
    }
}
