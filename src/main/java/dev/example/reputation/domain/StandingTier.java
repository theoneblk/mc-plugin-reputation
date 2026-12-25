package dev.example.reputation.domain;

/** A player's overall standing with a settlement, worst first. */
public enum StandingTier {
    OUTLAW("Outlaw"),
    DISTRUSTED("Distrusted"),
    NEUTRAL("Neutral"),
    TRUSTED("Trusted"),
    HONORED("Honored");

    private final String displayName;

    StandingTier(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public boolean atLeast(StandingTier other) {
        return compareTo(other) >= 0;
    }
}
