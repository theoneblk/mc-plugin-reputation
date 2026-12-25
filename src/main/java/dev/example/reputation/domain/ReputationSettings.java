package dev.example.reputation.domain;

/**
 * The configuration-driven state of the plugin: which categories and settlements exist, what is
 * captured, and what standing leads to. {@code scoreLimit} is the furthest a score can get from
 * zero; 0 means unlimited.
 */
public record ReputationSettings(CategoryRegistry categories,
        EventCaptureSettings eventCapture, VillagerTrustSettings villagerTrust, SchedulingSettings scheduling,
        int scoreLimit, CaptureLimits limits, StandingSettings standing, ConsequenceSettings consequences,
        RedemptionSettings redemption, WantedSettings wanted, boolean sidebar) {

    public ReputationSettings {
        if (categories == null) {
            throw new IllegalArgumentException("categories must not be null");
        }
        if (eventCapture == null) {
            throw new IllegalArgumentException("eventCapture must not be null");
        }
        if (villagerTrust == null) {
            throw new IllegalArgumentException("villagerTrust must not be null");
        }
        if (scheduling == null) {
            throw new IllegalArgumentException("scheduling must not be null");
        }
        if (limits == null || standing == null || consequences == null || redemption == null
                || wanted == null) {
            throw new IllegalArgumentException("limits, standing, consequences, redemption"
                    + " and wanted must not be null");
        }
        if (scoreLimit < 0) {
            throw new IllegalArgumentException("scoreLimit must not be negative");
        }
    }
}
