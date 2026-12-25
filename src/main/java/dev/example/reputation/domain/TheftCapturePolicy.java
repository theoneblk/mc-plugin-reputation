package dev.example.reputation.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Translates theft inside a settlement's region into ledger changes. */
public final class TheftCapturePolicy {

    private TheftCapturePolicy() {
    }

    /** @param owners the other players whose blocks were broken */
    public static List<LedgerChange> onProtectedBlockBroken(UUID actor, String settlementId, Collection<UUID> owners,
            EventCaptureSettings.Theft settings) {
        if (!settings.enabled()) {
            return List.of();
        }
        return theft(actor, settlementId, owners, "theft", settings);
    }

    /**
     * Whether breaking this block can be theft at all.
     *
     * @param container whether the block holds items, as chests, hoppers and furnaces do
     */
    public static boolean protectsBlock(boolean container, String materialName, EventCaptureSettings.Theft settings) {
        return settings.enabled() && (container || settings.protectedBlocks().contains(materialName));
    }

    /** Whether taking items out of containers should be watched at all. */
    public static boolean watchesContainers(EventCaptureSettings.Theft settings) {
        return settings.enabled() && settings.containers();
    }

    /**
     * One viewing of a protected container ended with the player having taken items that were not theirs.
     *
     * @param owners the other players the container belongs to
     */
    public static List<LedgerChange> onContainerRobbed(UUID actor, String settlementId, Collection<UUID> owners,
            EventCaptureSettings.Theft settings) {
        if (!watchesContainers(settings)) {
            return List.of();
        }
        return theft(actor, settlementId, owners, "container-theft", settings);
    }

    private static List<LedgerChange> theft(UUID actor, String settlementId, Collection<UUID> owners,
            String cause, EventCaptureSettings.Theft settings) {
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        List<LedgerChange> changes = new ArrayList<>();
        changes.add(new LedgerChange(actor, target, ReputationCategory.HOSTILITY, settings.hostilityDelta(), cause));
        changes.add(new LedgerChange(actor, target, ReputationCategory.TRUST, settings.trustDelta(), cause));
        owners.stream().filter(owner -> !owner.equals(actor)).distinct().forEach(owner -> changes.add(
                new LedgerChange(actor, ReputationTarget.player(owner), ReputationCategory.HOSTILITY,
                        settings.hostilityDelta(), cause)));
        return changes;
    }
}
