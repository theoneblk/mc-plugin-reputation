package dev.example.reputation.domain;

/**
 * Moves a score toward neutral (0) over time, at a category's configured
 * per-day rate. Bukkit-free so it can be unit-tested without a server, per
 * the plan's decay requirement that this be a bounded recalculation rather
 * than a per-tick scan.
 */
public final class DecayPolicy {

    private static final long MILLIS_PER_DAY = 24L * 60 * 60 * 1000;

    private DecayPolicy() {
    }

    /**
     * Returns {@code state} unchanged if decay is disabled or not yet due. If the clock moved
     * backwards only the state's times are corrected, or nothing would decay, and a lock would
     * not end, until the old time is reached again.
     */
    public static ScoreState decay(ScoreState state, ReputationCategory category, long nowMillis) {
        if (state.lastSevereMillis() > nowMillis) {
            long longestLock = nowMillis + (long) (category.decay().recoveryFloorDays() * MILLIS_PER_DAY);
            state = new ScoreState(state.score(), state.lastUpdatedMillis(),
                    Math.min(state.lockedUntilMillis(), longestLock), state.severeStreak(), nowMillis);
        }
        double perDay = category.decay().perDay();
        if (perDay <= 0 || nowMillis == state.lastUpdatedMillis()) {
            return state;
        }
        if (nowMillis < state.lastUpdatedMillis()) {
            return state.withScore(state.score(), nowMillis);
        }

        double elapsedDays = (nowMillis - state.lastUpdatedMillis()) / (double) MILLIS_PER_DAY;
        // Scores are whole numbers, so only whole points decay. The epsilon absorbs rounding.
        long points = (long) Math.floor(perDay * elapsedDays + 1e-9);
        int score = state.score();
        if (points <= 0 || score == 0) {
            return state;
        }
        if (points >= Math.abs((long) score)) {
            return state.withScore(0, nowMillis);
        }

        int decayed = (int) (score - Integer.signum(score) * points);
        // Advance the clock only by the time those points took, so the leftover
        // fraction carries over however often this runs.
        long paidFor = Math.min(nowMillis,
                state.lastUpdatedMillis() + Math.round(points / perDay * MILLIS_PER_DAY));
        return state.withScore(decayed, paidFor);
    }
}
