package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.function.ToIntFunction;
import org.junit.jupiter.api.Test;

class StandingPoliciesTest {

    private final StandingSettings standing =
            new StandingSettings(Map.of("trust", 1.0, "hostility", -1.0), "hostility", -20, -8, 25, 60, true);

    @Test
    void tiersBeginExactlyAtTheirThresholds() {
        assertEquals(StandingTier.OUTLAW, standing.tierOf(-20));
        assertEquals(StandingTier.DISTRUSTED, standing.tierOf(-19));
        assertEquals(StandingTier.DISTRUSTED, standing.tierOf(-8));
        assertEquals(StandingTier.NEUTRAL, standing.tierOf(-7));
        assertEquals(StandingTier.NEUTRAL, standing.tierOf(24));
        assertEquals(StandingTier.TRUSTED, standing.tierOf(25));
        assertEquals(StandingTier.HONORED, standing.tierOf(60));
        for (StandingTier tier : StandingTier.values()) {
            standing.nextTierAt(tier).ifPresent(next ->
                    assertEquals(tier.ordinal() + 1, standing.tierOf(next).ordinal()));
        }
        assertThrows(IllegalArgumentException.class,
                () -> new StandingSettings(Map.of(), "", -8, -20, 25, 60, true));
    }

    @Test
    void aGoodNameDoesNotExcuseCrimes() {
        assertEquals(StandingTier.HONORED, standing.tier(scores(100, 7)));
        assertEquals(StandingTier.DISTRUSTED, standing.tier(scores(100, 8)));
        assertEquals(StandingTier.OUTLAW, standing.tier(scores(100, 20)));
        assertEquals(StandingTier.OUTLAW, standing.tier(scores(-30, 0)));

        assertEquals(0, standing.crimesHoldingBack(scores(100, 7)));
        assertEquals(0, standing.crimesHoldingBack(scores(0, 10)));
        assertEquals(StandingTier.DISTRUSTED, standing.tier(scores(100, 25 - standing.crimesHoldingBack(scores(100, 25)))));
        assertEquals(StandingTier.HONORED, standing.tier(scores(100, 12 - standing.crimesHoldingBack(scores(100, 12)))));
    }

    private static ToIntFunction<String> scores(int trust, int hostility) {
        return category -> category.equals("trust") ? trust : hostility;
    }


    @Test
    void pricesRoundToWholeItems() {
        var prices = new ConsequenceSettings.Prices(true, 50, 25, -10, -20);
        assertEquals(5, prices.adjustment(20, StandingTier.DISTRUSTED));
        assertEquals(-4, prices.adjustment(20, StandingTier.HONORED));
        assertEquals(0, prices.adjustment(20, StandingTier.NEUTRAL));
        assertEquals(0, prices.adjustment(1, StandingTier.DISTRUSTED));
        assertEquals(0, new ConsequenceSettings.Prices(false, 50, 25, -10, -20)
                .adjustment(20, StandingTier.DISTRUSTED));
    }

    @Test
    void donationsWorkOffHostilityFirstAndTakeOnlyWhatCounts() {
        assertEquals(new DonationPolicy.Plan(48, 2, 1), DonationPolicy.plan(63, 16, 2, 50));
        assertEquals(new DonationPolicy.Plan(32, 2, 0), DonationPolicy.plan(64, 16, 2, 0));
        assertEquals(new DonationPolicy.Plan(16, 0, 1), DonationPolicy.plan(64, 16, 0, 1));
        assertEquals(0, DonationPolicy.plan(15, 16, 5, 50).itemsTaken());
    }
}
