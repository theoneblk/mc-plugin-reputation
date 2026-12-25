package dev.example.reputation.domain;

import java.util.UUID;

/**
 * The counterpart of a reputation ledger entry: either another player
 * (identified by UUID string) or a registered settlement (identified by its
 * settlement id).
 */
public record ReputationTarget(TargetType type, String id) {

    public ReputationTarget {
        if (type == null) {
            throw new IllegalArgumentException("target type must not be null");
        }
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("target id must not be blank");
        }
    }

    public static ReputationTarget player(UUID playerId) {
        return new ReputationTarget(TargetType.PLAYER, playerId.toString());
    }

    public static ReputationTarget settlement(String settlementId) {
        return new ReputationTarget(TargetType.SETTLEMENT, settlementId);
    }
}
