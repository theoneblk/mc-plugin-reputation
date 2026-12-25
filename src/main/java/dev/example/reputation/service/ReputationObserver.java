package dev.example.reputation.service;

import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.StandingTier;

import java.util.UUID;

/** Told about every score change after it has been applied, on the thread that made it. */
public interface ReputationObserver {

    void scoreChanged(UUID actor, ReputationTarget target, String categoryId, int oldScore, int newScore,
            String cause);

    void tierChanged(UUID actor, String settlementId, StandingTier oldTier, StandingTier newTier);
}
