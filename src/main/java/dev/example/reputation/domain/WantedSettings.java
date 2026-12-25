package dev.example.reputation.domain;

/**
 * When a player's unprovoked attacks on others make them fair game.
 *
 * @param threshold the total hostility toward other players at which someone becomes Wanted
 * @param maxBounty the most emeralds one player can put on another; 0 turns bounties off
 */
public record WantedSettings(boolean enabled, int threshold, int maxBounty, boolean announce) {

    public WantedSettings {
        if (threshold < 1) {
            throw new IllegalArgumentException("threshold must be at least 1");
        }
        if (maxBounty < 0) {
            throw new IllegalArgumentException("max-bounty must not be negative");
        }
    }
}
