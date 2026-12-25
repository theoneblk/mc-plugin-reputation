package dev.example.reputation.domain;

/**
 * Guards against farming and against punishing victims. Daily limits are per
 * player and settlement; 0 means unlimited.
 */
public record CaptureLimits(int tradesPerDay, int defendsPerDay, long selfDefenseMillis) {

    public CaptureLimits {
        if (tradesPerDay < 0 || defendsPerDay < 0) {
            throw new IllegalArgumentException("daily limits must not be negative");
        }
        if (selfDefenseMillis < 0) {
            throw new IllegalArgumentException("self-defense-seconds must not be negative");
        }
    }
}
