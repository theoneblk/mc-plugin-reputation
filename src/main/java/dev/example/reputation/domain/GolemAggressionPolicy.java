package dev.example.reputation.domain;

import java.util.List;
import java.util.UUID;

/** Translates killing a settlement's iron golem into ledger changes. */
public final class GolemAggressionPolicy {

    private GolemAggressionPolicy() {
    }

    public static List<LedgerChange> onGolemKilled(UUID attacker, String settlementId,
            EventCaptureSettings.GolemAggression settings) {
        if (!settings.enabled()) {
            return List.of();
        }
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        return List.of(
                new LedgerChange(attacker, target, ReputationCategory.HOSTILITY, settings.killHostilityDelta(),
                        "golem-kill"),
                new LedgerChange(attacker, target, ReputationCategory.TRUST, settings.killTrustDelta(),
                        "golem-kill"));
    }
}
