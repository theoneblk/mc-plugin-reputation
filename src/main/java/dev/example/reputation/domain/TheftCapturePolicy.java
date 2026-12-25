package dev.example.reputation.domain;

import java.util.List;
import java.util.UUID;

/** Translates theft inside a settlement's region into ledger changes. */
public final class TheftCapturePolicy {

    private TheftCapturePolicy() {
    }

    public static List<LedgerChange> onProtectedBlockBroken(UUID actor, String settlementId, String materialName,
            EventCaptureSettings.Theft settings) {
        if (!protectsBlock(materialName, settings)) {
            return List.of();
        }
        return theft(actor, settlementId, "theft", settings);
    }

    /** Whether breaking this block can be theft at all. */
    public static boolean protectsBlock(String materialName, EventCaptureSettings.Theft settings) {
        return settings.enabled() && settings.protectedBlocks().contains(materialName);
    }

    /** Whether taking items out of this block should be watched at all. */
    public static boolean watchesContainer(String materialName, EventCaptureSettings.Theft settings) {
        return settings.containers() && protectsBlock(materialName, settings);
    }

    /** One viewing of a protected container ended with the player having taken items that were not theirs. */
    public static List<LedgerChange> onContainerRobbed(UUID actor, String settlementId,
            EventCaptureSettings.Theft settings) {
        if (!settings.enabled() || !settings.containers()) {
            return List.of();
        }
        return theft(actor, settlementId, "container-theft", settings);
    }

    private static List<LedgerChange> theft(UUID actor, String settlementId, String cause,
            EventCaptureSettings.Theft settings) {
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        return List.of(
                new LedgerChange(actor, target, settings.hostilityCategory(), settings.hostilityDelta(), cause),
                new LedgerChange(actor, target, settings.trustCategory(), settings.trustDelta(), cause));
    }
}
