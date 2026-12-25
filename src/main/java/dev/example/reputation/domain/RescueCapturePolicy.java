package dev.example.reputation.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Translates saving other players from a hostile mob into ledger changes toward them. */
public final class RescueCapturePolicy {

    private RescueCapturePolicy() {
    }

    public static List<LedgerChange> onRescue(UUID rescuer, Collection<UUID> rescued,
            EventCaptureSettings.Rescue settings) {
        List<LedgerChange> changes = new ArrayList<>();
        if (!settings.enabled()) {
            return changes;
        }
        for (UUID player : rescued) {
            ReputationTarget target = ReputationTarget.player(player);
            changes.add(new LedgerChange(rescuer, target, settings.protectionCategory(),
                    settings.protectionDelta(), "rescue"));
            changes.add(new LedgerChange(rescuer, target, settings.trustCategory(), settings.trustDelta(),
                    "rescue"));
        }
        return changes;
    }
}
