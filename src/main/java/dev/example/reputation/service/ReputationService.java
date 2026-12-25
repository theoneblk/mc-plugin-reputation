package dev.example.reputation.service;

import dev.example.reputation.domain.CategoryRegistry;
import dev.example.reputation.domain.DecayPolicy;
import dev.example.reputation.domain.HistoryEntry;
import dev.example.reputation.domain.LedgerChange;
import dev.example.reputation.domain.OffensePolicy;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.ScoreState;
import dev.example.reputation.domain.Settlements;
import dev.example.reputation.domain.StandingSettings;
import dev.example.reputation.domain.StandingTier;
import dev.example.reputation.domain.TargetType;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Orchestrates the category/settlement registries, the ledger, and history:
 * validates that a category exists, and that a settlement counterpart is
 * registered, before any read or write reaches the ledger; applies the
 * severe-offense recovery-floor rule and the score limit on every
 * adjustment; records an append-only history entry alongside every change;
 * and tells the observer about score and tier changes. Bukkit-free.
 */
public final class ReputationService {

    private final ReputationLedger ledger;
    private final HistoryService history;
    private CategoryRegistry categories;
    private final Settlements settlements;
    private StandingSettings standing;
    private int scoreLimit;
    private ReputationObserver observer;

    public ReputationService(CategoryRegistry categories, Settlements settlements,
            ReputationLedger ledger, HistoryService history) {
        this.categories = categories;
        this.settlements = settlements;
        this.ledger = ledger;
        this.history = history;
    }

    public CategoryRegistry categories() {
        return categories;
    }

    public Settlements settlements() {
        return settlements;
    }

    public ReputationLedger ledger() {
        return ledger;
    }

    public HistoryService history() {
        return history;
    }

    public void updateCategories(CategoryRegistry categories) {
        this.categories = categories;
    }

    /**
     * Scores already beyond the limit are brought back to it right away, so that the next small
     * change doesn't look like a huge one.
     *
     * @param scoreLimit the furthest a score can get from zero; 0 means unlimited
     */
    public void updateRules(StandingSettings standing, int scoreLimit) {
        this.standing = standing;
        this.scoreLimit = scoreLimit;
        if (scoreLimit > 0) {
            ledger.limitScores(scoreLimit);
        }
    }

    public void observe(ReputationObserver observer) {
        this.observer = observer;
    }

    /** The stored score, which may not yet have the decay that is due. Prefer the timed overload. */
    public int get(UUID actor, ReputationTarget target, String categoryId) {
        validate(target, categoryId);
        return ledger.score(actor, target, categoryId);
    }

    /** The score with the decay that is due by {@code nowMillis} applied, without storing it. */
    public int get(UUID actor, ReputationTarget target, String categoryId, long nowMillis) {
        validate(target, categoryId);
        return scoreAt(actor, target, categoryId, nowMillis);
    }

    /**
     * The score of one (actor, target, category) with decay applied up to {@code nowMillis}, without
     * storing it. Reads must not lag the decay batches in {@code DecayTask}, or an outlaw would stay
     * one until their entry happens to come up.
     */
    private int scoreAt(UUID actor, ReputationTarget target, String categoryId, long nowMillis) {
        ScoreState state = ledger.state(actor, target, categoryId, nowMillis);
        return categories.byId(categoryId)
                .map(category -> DecayPolicy.decay(state, category, nowMillis).score())
                .orElse(state.score());
    }

    /** The weighted sum of the stored scores with a settlement; 0 until rules are configured. */
    public int standing(UUID actor, String settlementId) {
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        return standing == null ? 0
                : standing.standing(category -> ledger.score(actor, target, category));
    }

    /** The weighted sum with decay due by {@code nowMillis} applied; 0 until rules are configured. */
    public int standing(UUID actor, String settlementId, long nowMillis) {
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        return standing == null ? 0
                : standing.standing(category -> scoreAt(actor, target, category, nowMillis));
    }

    public StandingTier tier(UUID actor, String settlementId) {
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        return standing == null ? StandingTier.NEUTRAL
                : standing.tier(category -> ledger.score(actor, target, category));
    }

    /** The tier with decay due by {@code nowMillis} applied. */
    public StandingTier tier(UUID actor, String settlementId, long nowMillis) {
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        return standing == null ? StandingTier.NEUTRAL
                : standing.tier(category -> scoreAt(actor, target, category, nowMillis));
    }

    /** One player's place in a settlement's ranking. */
    public record Ranked(UUID player, int standing) {
    }

    /** The players a settlement thinks best of, best first; only those with a positive standing. */
    public List<Ranked> ranking(String settlementId, int limit) {
        long now = System.currentTimeMillis();
        return ledger.actorsToward(ReputationTarget.settlement(settlementId)).stream()
                .map(player -> new Ranked(player, standing(player, settlementId, now)))
                .filter(ranked -> ranked.standing() > 0)
                .sorted(Comparator.comparingInt(Ranked::standing).reversed())
                .limit(limit)
                .toList();
    }

    /**
     * How much crime a player must work off before it stops holding their tier down, with decay due by
     * {@code nowMillis} applied; 0 if it isn't.
     */
    public int crimesHoldingBack(UUID actor, String settlementId, long nowMillis) {
        ReputationTarget target = ReputationTarget.settlement(settlementId);
        return standing == null ? 0
                : standing.crimesHoldingBack(category -> scoreAt(actor, target, category, nowMillis));
    }

    /**
     * A player's positive scores toward all other players in one category, with decay applied. This is
     * the hostility that makes someone Wanted.
     */
    public int hostilityTowardPlayers(UUID actor, String categoryId, long nowMillis) {
        ReputationCategory category = categories.byId(categoryId).orElse(null);
        return ledger.totalTowardPlayers(actor, categoryId, state -> category == null ? state.score()
                : DecayPolicy.decay(state, category, nowMillis).score());
    }

    /** The score after applying any decay that is due but not processed yet. */
    public int settle(UUID actor, ReputationTarget target, String categoryId, long nowMillis) {
        ReputationCategory category = validate(target, categoryId);
        ScoreState before = ledger.state(actor, target, categoryId, nowMillis);
        ScoreState after = DecayPolicy.decay(before, category, nowMillis);
        if (!after.equals(before)) {
            applyDecay(actor, target, categoryId, after);
        }
        return after.score();
    }

    /** How much further a score can rise right now: 0 while it is locked or at the limit. */
    public int roomToRise(UUID actor, ReputationTarget target, String categoryId, long nowMillis) {
        ScoreState state = ledger.state(actor, target, categoryId, nowMillis);
        if (state.lockedAt(nowMillis)) {
            return 0;
        }
        return scoreLimit == 0 ? Integer.MAX_VALUE
                : Math.max(0, scoreLimit - scoreAt(actor, target, categoryId, nowMillis));
    }

    public int adjust(UUID actor, ReputationTarget target, String categoryId, int delta, String cause) {
        return adjust(actor, target, categoryId, delta, cause, System.currentTimeMillis());
    }

    /** @param nowMillis explicit for tests; production callers use the {@code adjust} overload above. */
    public int adjust(UUID actor, ReputationTarget target, String categoryId, int delta, String cause,
            long nowMillis) {
        ReputationCategory category = validate(target, categoryId);
        ScoreState previous = decayed(actor, target, category, nowMillis);
        ScoreState updated = OffensePolicy.applyAdjustment(previous, category, delta, nowMillis);
        return store(actor, target, categoryId, previous.score(),
                updated.withScore(limited(updated.score()), updated.lastUpdatedMillis()), cause, nowMillis);
    }

    /**
     * Works a positive score (such as hostility) down toward zero, never past
     * it and never as an offense. @return how many points were worked off
     */
    public int redeem(UUID actor, ReputationTarget target, String categoryId, int points, String cause,
            long nowMillis) {
        ReputationCategory category = validate(target, categoryId);
        ScoreState previous = decayed(actor, target, category, nowMillis);
        int redeemed = Math.min(points, previous.score());
        if (redeemed <= 0) {
            return 0;
        }
        store(actor, target, categoryId, previous.score(),
                previous.withScore(previous.score() - redeemed, previous.lastUpdatedMillis()), cause, nowMillis);
        return redeemed;
    }

    /**
     * Gives back part of what an offense changed: works off a score it raised, never past zero, or
     * raises one it lowered, unless that is locked.
     */
    public void refund(LedgerChange cost, int percent, String cause, long nowMillis) {
        int points = (int) (Math.abs((long) cost.delta()) * percent / 100);
        if (points == 0) {
            return;
        }
        if (cost.delta() > 0) {
            redeem(cost.actor(), cost.target(), cost.categoryId(), points, cause, nowMillis);
        } else {
            adjust(cost.actor(), cost.target(), cost.categoryId(), points, cause, nowMillis);
        }
    }

    public int set(UUID actor, ReputationTarget target, String categoryId, int value, String cause) {
        return set(actor, target, categoryId, value, cause, System.currentTimeMillis());
    }

    public int set(UUID actor, ReputationTarget target, String categoryId, int value, String cause,
            long nowMillis) {
        validate(target, categoryId);
        return store(actor, target, categoryId, scoreAt(actor, target, categoryId, nowMillis),
                new ScoreState(limited(value), nowMillis, 0, 0), cause, nowMillis);
    }

    /** Stores the result of a scheduled decay step, which is not recorded in history. */
    public void applyDecay(UUID actor, ReputationTarget target, String categoryId, ScoreState state) {
        applyAndReportTier(actor, target, categoryId, state);
    }

    private ScoreState decayed(UUID actor, ReputationTarget target, ReputationCategory category, long nowMillis) {
        return DecayPolicy.decay(ledger.state(actor, target, category.id(), nowMillis), category, nowMillis);
    }

    private int store(UUID actor, ReputationTarget target, String categoryId, int oldScore, ScoreState updated,
            String cause, long nowMillis) {
        applyAndReportTier(actor, target, categoryId, updated);
        int delta = updated.score() - oldScore;
        if (delta != 0) {
            history.record(HistoryEntry.record(actor, target, categoryId, delta, cause, nowMillis));
            if (observer != null) {
                observer.scoreChanged(actor, target, categoryId, oldScore, updated.score(), cause);
            }
        }
        return updated.score();
    }

    /**
     * The tier of the stored scores. Changes are reported when stored, so this must not apply decay
     * that is still due: a change caused by decay would then look the same before and after.
     */
    private StandingTier tierWith(UUID actor, ReputationTarget target) {
        return target.type() == TargetType.SETTLEMENT ? tier(actor, target.id()) : StandingTier.NEUTRAL;
    }

    /**
     * The observer hears of the tier before the score: it may let others react to the score by changing
     * it again, and that change's tiers have to come after this one's.
     */
    private void applyAndReportTier(UUID actor, ReputationTarget target, String categoryId, ScoreState state) {
        StandingTier before = tierWith(actor, target);
        ledger.apply(actor, target, categoryId, state);
        StandingTier after = tierWith(actor, target);
        // Scores with removed settlements are kept, and still decay, but mean nothing.
        if (observer != null && after != before && settlements.contains(target.id())) {
            observer.tierChanged(actor, target.id(), before, after);
        }
    }

    private int limited(int score) {
        return scoreLimit == 0 ? score : Math.clamp(score, -scoreLimit, scoreLimit);
    }

    private ReputationCategory validate(ReputationTarget target, String categoryId) {
        ReputationCategory category = categories.byId(categoryId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown reputation category: " + categoryId));
        if (target.type() == TargetType.SETTLEMENT && !settlements.contains(target.id())) {
            throw new IllegalArgumentException("Unknown settlement: " + target.id());
        }
        return category;
    }
}
