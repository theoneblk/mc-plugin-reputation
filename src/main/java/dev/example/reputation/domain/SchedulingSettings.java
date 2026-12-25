package dev.example.reputation.domain;

/** Tunable intervals/batch sizes for the decay and persistence-flush scheduled tasks. */
public record SchedulingSettings(long decayIntervalSeconds, int decayBatchSize, long flushIntervalSeconds) {

    /** Largest interval whose conversion to server ticks (x 20) still fits in a long. */
    public static final long MAX_INTERVAL_SECONDS = Long.MAX_VALUE / 20L;

    public SchedulingSettings {
        if (decayIntervalSeconds <= 0 || decayIntervalSeconds > MAX_INTERVAL_SECONDS) {
            throw new IllegalArgumentException(
                    "decay-interval-seconds must be between 1 and " + MAX_INTERVAL_SECONDS);
        }
        if (decayBatchSize <= 0) {
            throw new IllegalArgumentException("decay-batch-size must be positive");
        }
        if (flushIntervalSeconds <= 0 || flushIntervalSeconds > MAX_INTERVAL_SECONDS) {
            throw new IllegalArgumentException(
                    "flush-interval-seconds must be between 1 and " + MAX_INTERVAL_SECONDS);
        }
    }
}
