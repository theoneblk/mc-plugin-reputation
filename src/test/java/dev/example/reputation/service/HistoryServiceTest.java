package dev.example.reputation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.example.reputation.domain.HistoryEntry;
import dev.example.reputation.domain.ReputationTarget;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HistoryServiceTest {

    @Test
    void drainPendingReturnsAndClearsEverythingRecorded() {
        HistoryService history = new HistoryService();
        ReputationTarget target = ReputationTarget.settlement("riverside");
        history.record(HistoryEntry.record(UUID.randomUUID(), target, "trust", 5, "trade", 0L));
        history.record(HistoryEntry.record(UUID.randomUUID(), target, "trust", -2, "theft", 1L));

        assertEquals(2, history.pendingSize());
        assertEquals(2, history.drainPending().size());
        assertEquals(0, history.pendingSize());
        assertEquals(0, history.drainPending().size());
    }
}
