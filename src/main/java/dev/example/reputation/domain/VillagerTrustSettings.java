package dev.example.reputation.domain;

/**
 * The built-in villager-trust consequence: a villager
 * refuses to trade with a player whose standing with the villager's home
 * settlement has risen to or above {@code threshold} in {@code category}.
 */
public record VillagerTrustSettings(boolean enabled, String category, int threshold, String message) {

    public VillagerTrustSettings {
        if (category == null || category.isBlank()) {
            throw new IllegalArgumentException("villager-trust category must not be blank");
        }
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("villager-trust message must not be blank");
        }
    }
}
