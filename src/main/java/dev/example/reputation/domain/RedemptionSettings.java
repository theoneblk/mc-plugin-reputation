package dev.example.reputation.domain;

import java.util.Map;

/** Ways to work off hostility with a settlement. */
public record RedemptionSettings(String hostilityCategory, int defendPoints, Fine fine, Donation donation,
        AmendsSettings amends) {

    public RedemptionSettings {
        if (defendPoints < 0) {
            throw new IllegalArgumentException("defend-points must not be negative");
        }
    }

    public record Fine(boolean enabled, int emeraldsPerPoint) {

        public Fine {
            if (emeraldsPerPoint < 1) {
                throw new IllegalArgumentException("fine.emeralds-per-point must be at least 1");
            }
        }
    }

    /** {@code itemsPerPoint} maps a material name to how many of it are worth one point. */
    public record Donation(boolean enabled, String trustCategory, int dailyLimit,
            Map<String, Integer> itemsPerPoint) {

        public Donation {
            itemsPerPoint = Map.copyOf(itemsPerPoint);
            if (dailyLimit < 0) {
                throw new IllegalArgumentException("donation.daily-limit must not be negative");
            }
            if (itemsPerPoint.values().stream().anyMatch(amount -> amount < 1)) {
                throw new IllegalArgumentException("donation.items amounts must be at least 1");
            }
        }
    }
}
