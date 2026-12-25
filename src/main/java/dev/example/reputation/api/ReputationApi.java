package dev.example.reputation.api;

import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.StandingTier;

import org.bukkit.Location;

import java.util.Optional;
import java.util.UUID;

/**
 * What other plugins can ask and do. Get it from Bukkit's services manager:
 * {@code getServer().getServicesManager().load(ReputationApi.class)}. Only
 * use it on the main thread. Players may be offline.
 */
public interface ReputationApi {

    int MAX_CAUSE_LENGTH = 128;

    /** @throws IllegalArgumentException if the category or settlement doesn't exist */
    int getScore(UUID playerId, ReputationTarget target, String categoryId);

    /**
     * Raises or lowers a score by the same rules as anything players do, including the score limit and
     * the lockout after severe offenses.
     *
     * @param cause a short reason for the history, such as {@code quest-completed}
     * @return the new score
     * @throws IllegalArgumentException if the category or settlement doesn't exist, or the cause is blank or
     *         longer than {@link #MAX_CAUSE_LENGTH}
     */
    int adjustScore(UUID playerId, ReputationTarget target, String categoryId, int delta, String cause);

    /** The weighted sum of a player's scores with a settlement; 0 if there is no such settlement. */
    int getStanding(UUID playerId, String settlementId);

    /** Neutral if there is no such settlement. */
    StandingTier getTier(UUID playerId, String settlementId);

    /** The id of the settlement at a place. */
    Optional<String> getSettlementAt(Location location);

    boolean isWanted(UUID playerId);
}
