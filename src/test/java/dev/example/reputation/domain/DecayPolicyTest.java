package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

class DecayPolicyTest {

    private static final long DAY = 24L * 60 * 60 * 1000;

    @Test
    void doesNothingWhenDecayIsDisabled() {
        ReputationCategory category = new ReputationCategory("trust", "Trust");
        ScoreState state = new ScoreState(10, 0L, 0L, 0);
        assertSame(state, DecayPolicy.decay(state, category, DAY));
    }

    @Test
    void movesAPositiveScoreDownTowardZeroButNeverPastIt() {
        ReputationCategory category = category(5.0);
        ScoreState state = new ScoreState(12, 0L, 0L, 0);

        ScoreState afterOneDay = DecayPolicy.decay(state, category, DAY);
        assertEquals(7, afterOneDay.score());

        ScoreState afterThreeDays = DecayPolicy.decay(state, category, 3 * DAY);
        assertEquals(0, afterThreeDays.score());
    }

    @Test
    void movesANegativeScoreUpTowardZeroButNeverPastIt() {
        ReputationCategory category = category(5.0);
        ScoreState state = new ScoreState(-12, 0L, 0L, 0);

        ScoreState afterOneDay = DecayPolicy.decay(state, category, DAY);
        assertEquals(-7, afterOneDay.score());
    }

    /** Otherwise nothing would decay until real time caught up with the wrong clock. */
    @Test
    void decaysAgainAfterTheClockWasWronglyAhead() {
        ReputationCategory category = category(5.0);
        ScoreState ahead = new ScoreState(12, 365 * DAY, 999L, 2);

        ScoreState corrected = DecayPolicy.decay(ahead, category, DAY);
        assertEquals(new ScoreState(12, DAY, 999L, 2), corrected);
        assertEquals(7, DecayPolicy.decay(corrected, category, 2 * DAY).score());
    }

    /** Otherwise trust would stay locked until real time caught up with the wrong clock. */
    @Test
    void aLockSetWhileTheClockWasAheadLastsNoLongerThanUsual() {
        for (double perDay : new double[] {5, 0}) {
            ReputationCategory category = new ReputationCategory("trust", "Trust",
                    new ReputationCategory.Decay(perDay, 10, 3, 3));
            ScoreState ahead = new ScoreState(-10, 365 * DAY, 368 * DAY, 3, 365 * DAY);

            ScoreState corrected = DecayPolicy.decay(ahead, category, DAY);
            assertEquals(4 * DAY, corrected.lockedUntilMillis());
            assertEquals(DAY, corrected.lastSevereMillis());
            assertEquals(3, corrected.severeStreak());
            assertEquals(-10, corrected.score());
        }
    }

    @Test
    void preservesLockAndStreakAcrossDecay() {
        ReputationCategory category = category(5.0);
        ScoreState state = new ScoreState(10, 0L, 999L, 2);
        ScoreState decayed = DecayPolicy.decay(state, category, DAY);
        assertEquals(999L, decayed.lockedUntilMillis());
        assertEquals(2, decayed.severeStreak());
    }

    @Test
    void frequentChecksDecayAtTheConfiguredDailyRate() {
        long fiveMinutes = 5L * 60 * 1000;
        for (int start : new int[] {20, -20}) {
            ReputationCategory category = category(0.2);
            ScoreState state = new ScoreState(start, 0L, 0L, 0);
            for (long now = fiveMinutes; now <= 50 * DAY; now += fiveMinutes) {
                state = DecayPolicy.decay(state, category, now);
            }
            // 0.2 per day for 50 days is 10 points, however many times decay ran.
            assertEquals(start / 2, state.score());
        }
    }

    private static ReputationCategory category(double perDay) {
        return new ReputationCategory("trust", "Trust", new ReputationCategory.Decay(perDay, 0, 0, 0));
    }
}
