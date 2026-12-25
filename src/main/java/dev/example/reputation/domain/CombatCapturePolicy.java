package dev.example.reputation.domain;

import java.util.List;
import java.util.UUID;

/**
 * Translates captured combat events into ledger changes. Bukkit-free so it
 * can be unit-tested without a server, matching the {@code SpawnPolicy}
 * pattern.
 */
public final class CombatCapturePolicy {

    private CombatCapturePolicy() {
    }

    /**
     * A player attacking another player raises the attacker's hostility toward
     * the victim. Called for every hit, including the killing blow; the kill
     * itself is a separate, additive change via {@link #onPlayerKill}.
     */
    public static List<LedgerChange> onPlayerAttack(UUID attacker, UUID victim,
            EventCaptureSettings.Combat settings) {
        if (!settings.enabled() || attacker.equals(victim)) {
            return List.of();
        }
        return List.of(new LedgerChange(attacker, ReputationTarget.player(victim), ReputationCategory.HOSTILITY,
                settings.attackHostilityDelta(), "pvp-attack"));
    }

    /** Killing another player raises the attacker's hostility toward them further. */
    public static List<LedgerChange> onPlayerKill(UUID attacker, UUID victim,
            EventCaptureSettings.Combat settings) {
        if (!settings.enabled() || attacker.equals(victim)) {
            return List.of();
        }
        return List.of(new LedgerChange(attacker, ReputationTarget.player(victim), ReputationCategory.HOSTILITY,
                settings.killHostilityDelta(), "pvp-kill"));
    }

    /** Killing a hostile mob while standing inside a settlement's region credits protection. */
    public static List<LedgerChange> onDefendSettlement(UUID defender, String settlementId,
            EventCaptureSettings.Combat settings) {
        if (!settings.enabled()) {
            return List.of();
        }
        return List.of(new LedgerChange(defender, ReputationTarget.settlement(settlementId),
                ReputationCategory.PROTECTION, settings.defendDelta(), "defend-settlement"));
    }
}
