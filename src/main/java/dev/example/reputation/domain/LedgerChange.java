package dev.example.reputation.domain;

import java.util.UUID;

/** One requested ledger adjustment, as produced by an event-capture policy. */
public record LedgerChange(UUID actor, ReputationTarget target, String categoryId, int delta, String cause) {

    public LedgerChange {
        if (actor == null) {
            throw new IllegalArgumentException("actor must not be null");
        }
        if (target == null) {
            throw new IllegalArgumentException("target must not be null");
        }
        if (categoryId == null || categoryId.isBlank()) {
            throw new IllegalArgumentException("category id must not be blank");
        }
        if (cause == null || cause.isBlank()) {
            throw new IllegalArgumentException("cause must not be blank");
        }
    }
}
