package dev.example.reputation.domain;

import java.util.List;
import java.util.UUID;

/** Translates a player's first ever visit to a settlement into ledger changes. */
public final class ExplorationCapturePolicy {

    private ExplorationCapturePolicy() {
    }

    public static List<LedgerChange> onFirstVisit(UUID actor, String settlementId,
            EventCaptureSettings.Exploration settings) {
        if (!settings.enabled()) {
            return List.of();
        }
        return List.of(new LedgerChange(actor, ReputationTarget.settlement(settlementId), ReputationCategory.EXPLORATION,
                settings.delta(), "first-visit"));
    }
}
