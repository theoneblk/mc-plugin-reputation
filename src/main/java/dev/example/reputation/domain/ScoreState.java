package dev.example.reputation.domain;

/**
 * The full state behind one ledger score: the value itself, the decay clock
 * (the moment up to which decay has been paid), whether increases are
 * currently locked out (the consecutive-severe-offense recovery floor), and
 * the current severe-offense streak with the time of its latest offense.
 */
public record ScoreState(int score, long lastUpdatedMillis, long lockedUntilMillis, int severeStreak,
        long lastSevereMillis) {

    public ScoreState(int score, long lastUpdatedMillis, long lockedUntilMillis, int severeStreak) {
        this(score, lastUpdatedMillis, lockedUntilMillis, severeStreak, 0);
    }

    public static ScoreState initial(long nowMillis) {
        return new ScoreState(0, nowMillis, 0, 0);
    }

    public boolean lockedAt(long nowMillis) {
        return nowMillis < lockedUntilMillis;
    }

    /** The same lock and streak with another score and decay clock. */
    public ScoreState withScore(int newScore, long clockMillis) {
        return new ScoreState(newScore, clockMillis, lockedUntilMillis, severeStreak, lastSevereMillis);
    }
}
