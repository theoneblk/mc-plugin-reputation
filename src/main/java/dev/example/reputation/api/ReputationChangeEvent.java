package dev.example.reputation.api;

import dev.example.reputation.domain.ReputationTarget;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

/** Called after a score changed for any reason except decay. The player may be offline. */
public final class ReputationChangeEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final UUID playerId;
    private final ReputationTarget target;
    private final String categoryId;
    private final int oldScore;
    private final int newScore;
    private final String cause;

    public ReputationChangeEvent(UUID playerId, ReputationTarget target, String categoryId, int oldScore,
            int newScore, String cause) {
        this.playerId = playerId;
        this.target = target;
        this.categoryId = categoryId;
        this.oldScore = oldScore;
        this.newScore = newScore;
        this.cause = cause;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public ReputationTarget getTarget() {
        return target;
    }

    public String getCategoryId() {
        return categoryId;
    }

    public int getOldScore() {
        return oldScore;
    }

    public int getNewScore() {
        return newScore;
    }

    public String getCause() {
        return cause;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
