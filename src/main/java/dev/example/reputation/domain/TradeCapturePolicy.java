package dev.example.reputation.domain;

import java.util.List;
import java.util.UUID;

/** Translates a completed villager trade inside a settlement's region into ledger changes. */
public final class TradeCapturePolicy {

    private TradeCapturePolicy() {
    }

    public static List<LedgerChange> onTradeCompleted(UUID actor, String settlementId,
            EventCaptureSettings.Trade settings) {
        if (!settings.enabled()) {
            return List.of();
        }
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        return List.of(
                new LedgerChange(actor, target, settings.commerceCategory(), settings.commerceDelta(), "trade"),
                new LedgerChange(actor, target, settings.trustCategory(), settings.trustDelta(), "trade"));
    }
}
