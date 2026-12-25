package dev.example.reputation.api;

import dev.example.reputation.domain.StandingTier;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/** Called after a player's standing with a settlement moved to another tier, including through decay. */
public final class StandingTierChangeEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID playerId;
    private final String settlementId;
    private final StandingTier oldTier;
    private final StandingTier newTier;

    public StandingTierChangeEvent(UUID playerId, String settlementId, StandingTier oldTier, StandingTier newTier) {
        this.playerId = playerId;
        this.settlementId = settlementId;
        this.oldTier = oldTier;
        this.newTier = newTier;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public String getSettlementId() {
        return settlementId;
    }

    public StandingTier getOldTier() {
        return oldTier;
    }

    public StandingTier getNewTier() {
        return newTier;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
