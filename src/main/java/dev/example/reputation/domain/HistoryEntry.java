package dev.example.reputation.domain;

import java.util.UUID;

/**
 * One append-only history record: the audit trail behind a ledger score.
 * {@code id} is 0 until the repository assigns one on persist.
 */
public record HistoryEntry(long id, UUID actor, TargetType targetType, String targetId, String categoryId,
        int delta, String cause, long timestampMillis) {

    public HistoryEntry {
        if (actor == null) {
            throw new IllegalArgumentException("actor must not be null");
        }
        if (targetType == null) {
            throw new IllegalArgumentException("target type must not be null");
        }
        if (targetId == null || targetId.isBlank()) {
            throw new IllegalArgumentException("target id must not be blank");
        }
        if (categoryId == null || categoryId.isBlank()) {
            throw new IllegalArgumentException("category id must not be blank");
        }
        if (cause == null || cause.isBlank()) {
            throw new IllegalArgumentException("cause must not be blank");
        }
    }

    public static HistoryEntry record(UUID actor, ReputationTarget target, String categoryId, int delta,
            String cause, long nowMillis) {
        return new HistoryEntry(0, actor, target.type(), target.id(), categoryId, delta, cause, nowMillis);
    }
}
