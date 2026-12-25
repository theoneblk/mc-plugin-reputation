package dev.example.reputation.domain;

/**
 * Applies one ledger delta under a category's severe-offense recovery-floor
 * rule: repeated severe (large-magnitude negative) offenses lock out further
 * increases for a configured period, so repeated offenses are worse than one
 * isolated incident. Only time clears the streak; good deeds in between do
 * not. Bukkit-free, unit-testable in isolation.
 */
public final class OffensePolicy {

    private static final long MILLIS_PER_DAY = 24L * 60 * 60 * 1000;

    private OffensePolicy() {
    }

    public static ScoreState applyAdjustment(ScoreState previous, ReputationCategory category, int delta,
            long nowMillis) {
        ReputationCategory.Decay decay = category.decay();
        int score = saturatedAdd(previous.score(), delta);
        long clock = decayClock(previous, score, decay, nowMillis);

        if (delta < 0 && decay.severeOffenseMagnitude() > 0
                && Math.abs((long) delta) >= decay.severeOffenseMagnitude()) {
            int streak = remembered(previous, decay, nowMillis) ? previous.severeStreak() + 1 : 1;
            long lockedUntil = previous.lockedUntilMillis();
            if (streak >= decay.severeOffenseStreakThreshold()) {
                lockedUntil = nowMillis + (long) (decay.recoveryFloorDays() * MILLIS_PER_DAY);
            }
            return new ScoreState(score, clock, lockedUntil, streak, nowMillis);
        }
        if (delta > 0 && previous.lockedAt(nowMillis)) {
            return previous;
        }
        return previous.withScore(score, clock);
    }

    private static boolean remembered(ScoreState previous, ReputationCategory.Decay decay, long nowMillis) {
        return previous.severeStreak() > 0
                && nowMillis - previous.lastSevereMillis() <= (long) (decay.severeOffenseMemoryDays() * MILLIS_PER_DAY);
    }

    /**
     * Keeps the decay clock running through adjustments, so regular activity
     * cannot postpone decay. It restarts only when there was nothing to
     * decay, or the score now decays in the other direction.
     */
    private static long decayClock(ScoreState previous, int score, ReputationCategory.Decay decay, long nowMillis) {
        boolean restart = decay.perDay() <= 0 || Integer.signum(previous.score()) != Integer.signum(score);
        return restart ? nowMillis : previous.lastUpdatedMillis();
    }

    private static int saturatedAdd(int a, int b) {
        return Math.clamp((long) a + b, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }
}
