package dev.example.reputation.domain;

/**
 * The built-in villager-trust consequence: a villager
 * refuses to trade with a player whose standing with the villager's home
 * settlement has risen to or above {@code threshold} in hostility.
 */
public record VillagerTrustSettings(boolean enabled, int threshold, String message) {

    public VillagerTrustSettings {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message must not be blank");
        }
    }
}
