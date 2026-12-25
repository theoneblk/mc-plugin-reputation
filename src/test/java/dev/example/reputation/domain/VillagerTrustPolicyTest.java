package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class VillagerTrustPolicyTest {

    @Test
    void refusesTradeOnceScoreReachesTheThreshold() {
        VillagerTrustSettings settings = new VillagerTrustSettings(true, "hostility", 20, "No.");
        assertFalse(VillagerTrustPolicy.shouldRefuseTrade(19, settings));
        assertTrue(VillagerTrustPolicy.shouldRefuseTrade(20, settings));
        assertTrue(VillagerTrustPolicy.shouldRefuseTrade(21, settings));
    }

    @Test
    void neverRefusesWhenDisabled() {
        VillagerTrustSettings settings = new VillagerTrustSettings(false, "hostility", 20, "No.");
        assertFalse(VillagerTrustPolicy.shouldRefuseTrade(999, settings));
    }
}
