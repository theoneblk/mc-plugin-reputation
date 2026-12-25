package dev.example.reputation.domain;

import java.util.List;
import java.util.UUID;

/** Translates tearing down a village's buildings into ledger changes. */
public final class VillageDamagePolicy {

    /** How many destroyed blocks make up one offense, so that a slip costs nothing. */
    public static final int BLOCKS_PER_OFFENSE = 5;

    private VillageDamagePolicy() {
    }

    /** @param offenses how many times {@link #BLOCKS_PER_OFFENSE} blocks were destroyed */
    public static List<LedgerChange> onDamage(UUID actor, String settlementId, int offenses,
            EventCaptureSettings.VillageDamage settings) {
        if (!settings.enabled() || offenses == 0) {
            return List.of();
        }
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        return List.of(
                new LedgerChange(actor, target, ReputationCategory.HOSTILITY,
                        offenses * settings.hostilityDelta(), "village-damage"),
                new LedgerChange(actor, target, ReputationCategory.TRUST,
                        offenses * settings.trustDelta(), "village-damage"));
    }
}
