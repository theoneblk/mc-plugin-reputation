package dev.example.reputation;

import dev.example.reputation.api.ReputationApi;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.StandingTier;

import org.bukkit.Location;

import java.util.Optional;
import java.util.UUID;

/** Connects {@link ReputationApi} to the running plugin. */
final class PluginApi implements ReputationApi {

    private final ReputationPlugin plugin;

    PluginApi(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public int getScore(UUID playerId, ReputationTarget target, String categoryId) {
        return plugin.service().settle(playerId, target, categoryId, System.currentTimeMillis());
    }

    @Override
    public int adjustScore(UUID playerId, ReputationTarget target, String categoryId, int delta, String cause) {
        if (cause == null || cause.isBlank() || cause.length() > MAX_CAUSE_LENGTH) {
            throw new IllegalArgumentException("cause must have 1 to " + MAX_CAUSE_LENGTH + " characters");
        }
        return plugin.service().adjust(playerId, target, categoryId, delta, cause);
    }

    @Override
    public int getStanding(UUID playerId, String settlementId) {
        return exists(settlementId)
                ? plugin.service().standing(playerId, settlementId, System.currentTimeMillis()) : 0;
    }

    @Override
    public StandingTier getTier(UUID playerId, String settlementId) {
        return exists(settlementId)
                ? plugin.service().tier(playerId, settlementId, System.currentTimeMillis()) : StandingTier.NEUTRAL;
    }

    @Override
    public Optional<String> getSettlementAt(Location location) {
        return plugin.locator().at(location).map(Settlement::id);
    }

    @Override
    public boolean isWanted(UUID playerId) {
        return plugin.wanted().isWanted(playerId);
    }

    private boolean exists(String settlementId) {
        return plugin.service().settlements().contains(settlementId);
    }
}
