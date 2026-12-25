package dev.example.reputation.domain;

/** One independently tracked reputation dimension, e.g. Trust or Commerce. */
public record ReputationCategory(String id, String displayName, Decay decay) {

    // The categories that built-in events, prices and ways to make amends use.
    public static final String TRUST = "trust";
    public static final String COMMERCE = "commerce";
    public static final String PROTECTION = "protection";
    public static final String EXPLORATION = "exploration";
    public static final String HOSTILITY = "hostility";

    public ReputationCategory {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("category id must not be blank");
        }
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("category display name must not be blank");
        }
        if (decay == null) {
            throw new IllegalArgumentException("decay must not be null");
        }
    }

    public ReputationCategory(String id, String displayName) {
        this(id, displayName, Decay.disabled());
    }

    /**
     * Decay-toward-neutral and recovery-floor configuration for one category.
     * {@code severeOffenseMagnitude == 0} disables severe-offense tracking
     * entirely; {@code perDay == 0} disables decay entirely. A severe offense
     * adds to the streak only if the previous one was within
     * {@code severeOffenseMemoryDays}.
     */
    public record Decay(double perDay, int severeOffenseMagnitude, int severeOffenseStreakThreshold,
            double recoveryFloorDays, double severeOffenseMemoryDays) {

        public static final double DEFAULT_MEMORY_DAYS = 7;

        public Decay(double perDay, int severeOffenseMagnitude, int severeOffenseStreakThreshold,
                double recoveryFloorDays) {
            this(perDay, severeOffenseMagnitude, severeOffenseStreakThreshold, recoveryFloorDays,
                    DEFAULT_MEMORY_DAYS);
        }

        public Decay {
            if (perDay < 0) {
                throw new IllegalArgumentException("decay per-day must not be negative");
            }
            if (severeOffenseMagnitude < 0) {
                throw new IllegalArgumentException("severe-offense magnitude must not be negative");
            }
            if (severeOffenseStreakThreshold < 0) {
                throw new IllegalArgumentException("severe-offense streak threshold must not be negative");
            }
            if (recoveryFloorDays < 0) {
                throw new IllegalArgumentException("recovery floor days must not be negative");
            }
            if (severeOffenseMemoryDays < 0) {
                throw new IllegalArgumentException("severe-offense memory days must not be negative");
            }
        }

        public static Decay disabled() {
            return new Decay(0, 0, 0, 0);
        }
    }
}
