package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TradeCapturePolicyTest {

    private final UUID actor = UUID.randomUUID();

    @Test
    void aCompletedTradeRaisesCommerceAndTrust() {
        EventCaptureSettings.Trade settings = new EventCaptureSettings.Trade(true, "commerce", 1, "trust", 1);
        List<LedgerChange> changes = TradeCapturePolicy.onTradeCompleted(actor, "riverside", settings);
        assertEquals(2, changes.size());
        assertTrue(changes.stream().anyMatch(c -> c.categoryId().equals("commerce") && c.delta() == 1));
        assertTrue(changes.stream().anyMatch(c -> c.categoryId().equals("trust") && c.delta() == 1));
    }

    @Test
    void producesNoChangesWhenDisabled() {
        EventCaptureSettings.Trade settings = new EventCaptureSettings.Trade(false, "commerce", 1, "trust", 1);
        assertEquals(0, TradeCapturePolicy.onTradeCompleted(actor, "riverside", settings).size());
    }
}
