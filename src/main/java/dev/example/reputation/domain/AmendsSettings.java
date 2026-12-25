package dev.example.reputation.domain;

import java.util.Map;

/**
 * How much of an offense's cost undoing the damage gives back, and for how long that is possible.
 * A kind without a percentage, or with 0, is turned off.
 */
public record AmendsSettings(boolean enabled, long windowMillis, Map<AmendsKind, Integer> percents) {

    public AmendsSettings {
        percents = Map.copyOf(percents);
        if (windowMillis < 1) {
            throw new IllegalArgumentException("hours must be at least 1");
        }
        percents.forEach((kind, percent) -> {
            if (percent < 0 || percent > 100) {
                throw new IllegalArgumentException(kind.id() + "-percent must be between 0 and 100");
            }
        });
    }

    /** 0 if this kind is turned off. */
    public int percent(AmendsKind kind) {
        return enabled ? percents.getOrDefault(kind, 0) : 0;
    }
}
