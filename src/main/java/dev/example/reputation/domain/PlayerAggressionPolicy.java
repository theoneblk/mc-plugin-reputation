package dev.example.reputation.domain;

import java.util.List;
import java.util.UUID;

/** Translates attacking another player inside a settlement into a crime against that settlement. */
public final class PlayerAggressionPolicy {

    private PlayerAggressionPolicy() {
    }

    /** Called for every hit, including the killing blow; the kill is a separate, additive change. */
    public static List<LedgerChange> onPlayerHurt(UUID attacker, String settlementId,
            EventCaptureSettings.PlayerAggression settings) {
        return changes(attacker, settlementId, settings, settings.attackHostilityDelta(),
                settings.attackTrustDelta(), "pvp-attack-in-settlement");
    }

    public static List<LedgerChange> onPlayerKilled(UUID attacker, String settlementId,
            EventCaptureSettings.PlayerAggression settings) {
        return changes(attacker, settlementId, settings, settings.killHostilityDelta(),
                settings.killTrustDelta(), "pvp-kill-in-settlement");
    }

    private static List<LedgerChange> changes(UUID attacker, String settlementId,
            EventCaptureSettings.PlayerAggression settings, int hostility, int trust, String cause) {
        if (!settings.enabled()) {
            return List.of();
        }
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        return List.of(new LedgerChange(attacker, target, settings.hostilityCategory(), hostility, cause),
                new LedgerChange(attacker, target, settings.trustCategory(), trust, cause));
    }
}
