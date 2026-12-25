package dev.example.reputation.domain;

/** The built-in villager-trust consequence: refuse trade once a hostility-style score is too high. */
public final class VillagerTrustPolicy {

    private VillagerTrustPolicy() {
    }

    public static boolean shouldRefuseTrade(int score, VillagerTrustSettings settings) {
        return settings.enabled() && score >= settings.threshold();
    }
}
