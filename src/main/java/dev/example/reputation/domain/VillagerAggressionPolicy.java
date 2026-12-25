package dev.example.reputation.domain;

import java.util.List;
import java.util.UUID;

/** Translates harming a villager inside a settlement's region into ledger changes. */
public final class VillagerAggressionPolicy {

    private VillagerAggressionPolicy() {
    }

    /** Called for every hit, including the killing blow; the kill is a separate, additive change. */
    public static List<LedgerChange> onVillagerHurt(UUID attacker, String settlementId,
            EventCaptureSettings.VillagerAggression settings) {
        return changes(attacker, settlementId, settings, settings.attackHostilityDelta(),
                settings.attackTrustDelta(), "villager-attack");
    }

    public static List<LedgerChange> onVillagerKilled(UUID attacker, String settlementId,
            EventCaptureSettings.VillagerAggression settings) {
        return changes(attacker, settlementId, settings, settings.killHostilityDelta(),
                settings.killTrustDelta(), "villager-kill");
    }

    private static List<LedgerChange> changes(UUID attacker, String settlementId,
            EventCaptureSettings.VillagerAggression settings, int hostility, int trust, String cause) {
        if (!settings.enabled()) {
            return List.of();
        }
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        return List.of(new LedgerChange(attacker, target, settings.hostilityCategory(), hostility, cause),
                new LedgerChange(attacker, target, settings.trustCategory(), trust, cause));
    }
}
