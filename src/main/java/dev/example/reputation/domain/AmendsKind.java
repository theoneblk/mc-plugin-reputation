package dev.example.reputation.domain;

/** The ways to make up for an offense against a settlement by undoing the damage. */
public enum AmendsKind {
    RETURNED_ITEMS("returned-items"),
    REPLACED_CONTAINER("replaced-container"),
    REBUILT_GOLEM("rebuilt-golem"),
    CURED_VILLAGER("cured-villager");

    private final String id;

    AmendsKind(String id) {
        this.id = id;
    }

    /** As used in config.yml and as the cause in the history. */
    public String id() {
        return id;
    }
}
