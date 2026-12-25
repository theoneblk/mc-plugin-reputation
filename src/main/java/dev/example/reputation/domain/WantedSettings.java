package dev.example.reputation.domain;

/**
 * When a player's unprovoked attacks on others, and thefts from them, make them fair game.
 *
 * @param threshold the total hostility toward other players at which someone becomes Wanted
 * @param maxBountyEmeralds the most emeralds one player can put on another; 0 allows none
 * @param maxBountyMoney the most money one player can put on another; 0 allows none
 */
public record WantedSettings(boolean enabled, int threshold, int maxBountyEmeralds, int maxBountyMoney,
        boolean announce) {

    public WantedSettings {
        if (threshold < 1) {
            throw new IllegalArgumentException("threshold must be at least 1");
        }
        if (maxBountyEmeralds < 0) {
            throw new IllegalArgumentException("max-bounty-emeralds must not be negative");
        }
        if (maxBountyMoney < 0) {
            throw new IllegalArgumentException("max-bounty-money must not be negative");
        }
    }
}
