package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OffensePolicyTest {

    private static final long DAY = 24L * 60 * 60 * 1000;

    @Test
    void anIsolatedSevereOffenseDoesNotLockFutureIncreases() {
        ReputationCategory category = severeOffenseCategory(3);
        ScoreState state = ScoreState.initial(0L);

        ScoreState afterOffense = OffensePolicy.applyAdjustment(state, category, -20, 0L);
        assertEquals(-20, afterOffense.score());
        assertEquals(1, afterOffense.severeStreak());
        assertTrue(afterOffense.lockedUntilMillis() == 0, "a single severe offense must not lock increases");

        ScoreState afterIncrease = OffensePolicy.applyAdjustment(afterOffense, category, 5, 1_000L);
        assertEquals(-15, afterIncrease.score());
    }

    @Test
    void consecutiveSevereOffensesLockOutFurtherIncreases() {
        ReputationCategory category = severeOffenseCategory(3);
        ScoreState state = ScoreState.initial(0L);

        state = OffensePolicy.applyAdjustment(state, category, -20, 0L);
        state = OffensePolicy.applyAdjustment(state, category, -20, 10L);
        state = OffensePolicy.applyAdjustment(state, category, -20, 20L);
        assertEquals(3, state.severeStreak());
        assertTrue(state.lockedUntilMillis() > 20L);

        ScoreState blockedIncrease = OffensePolicy.applyAdjustment(state, category, 50, 30L);
        assertEquals(state.score(), blockedIncrease.score(), "increase must be blocked while locked");

        long afterLockExpires = state.lockedUntilMillis() + 1;
        ScoreState allowedIncrease = OffensePolicy.applyAdjustment(state, category, 50, afterLockExpires);
        assertEquals(state.score() + 50, allowedIncrease.score());
    }

    @Test
    void goodDeedsBetweenSevereOffensesDoNotPreventTheLock() {
        ReputationCategory category = severeOffenseCategory(3);
        ScoreState state = new ScoreState(90, 0L, 0L, 0);
        for (int i = 0; i < 3; i++) {
            state = OffensePolicy.applyAdjustment(state, category, -20, 10L * i);
            state = OffensePolicy.applyAdjustment(state, category, 1, 10L * i + 5);
        }
        assertTrue(state.lockedAt(30L));
    }

    @Test
    void severeOffensesFarApartStartANewStreak() {
        ReputationCategory category = severeOffenseCategory(2);
        ScoreState state = OffensePolicy.applyAdjustment(ScoreState.initial(0L), category, -20, 0L);
        state = OffensePolicy.applyAdjustment(state, category, -20, 8 * DAY);
        assertEquals(1, state.severeStreak());
        state = OffensePolicy.applyAdjustment(state, category, -20, 15 * DAY);
        assertEquals(2, state.severeStreak());
    }

    @Test
    void adjustmentsKeepTheDecayClockUnlessTheScoreChangesSides() {
        ReputationCategory category = new ReputationCategory("trust", "Trust",
                new ReputationCategory.Decay(0.1, 0, 0, 0));
        ScoreState state = new ScoreState(5, 100L, 0L, 0);
        assertEquals(100L, OffensePolicy.applyAdjustment(state, category, 1, 900L).lastUpdatedMillis());
        assertEquals(900L, OffensePolicy.applyAdjustment(state, category, -9, 900L).lastUpdatedMillis());
        assertEquals(900L, OffensePolicy.applyAdjustment(ScoreState.initial(0L), category, 1, 900L)
                .lastUpdatedMillis());
    }

    @Test
    void decreasesBelowTheSevereThresholdDoNotAffectTheStreak() {
        ReputationCategory category = severeOffenseCategory(3);
        ScoreState state = ScoreState.initial(0L);

        state = OffensePolicy.applyAdjustment(state, category, -2, 0L);
        assertEquals(0, state.severeStreak());
        assertEquals(-2, state.score());
    }

    private static ReputationCategory severeOffenseCategory(int streakThreshold) {
        return new ReputationCategory("hostility", "Hostility",
                new ReputationCategory.Decay(0, 10, streakThreshold, 1.0));
    }
}
