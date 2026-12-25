package dev.example.reputation.domain;

import java.util.Map;
import java.util.OptionalInt;
import java.util.function.ToIntFunction;

/**
 * How category scores add up to one standing with a settlement, and where
 * each {@link StandingTier} begins. Categories without a weight don't count.
 * The crime category (empty for none) also limits the tier by itself, so that
 * a good name can't excuse serious crimes.
 */
public record StandingSettings(Map<String, Double> weights, String crimeCategory, int outlawAt, int distrustedAt, int trustedAt,
        int honoredAt, boolean announce) {

    public StandingSettings {
        weights = Map.copyOf(weights);
        if (!(outlawAt < distrustedAt && distrustedAt < 0 && 0 < trustedAt && trustedAt < honoredAt)) {
            throw new IllegalArgumentException(
                    "tiers must satisfy outlaw < distrusted < 0 < trusted < honored");
        }
    }

    public int standing(ToIntFunction<String> scoreOfCategory) {
        double sum = 0;
        for (Map.Entry<String, Double> weight : weights.entrySet()) {
            sum += weight.getValue() * scoreOfCategory.applyAsInt(weight.getKey());
        }
        return (int) Math.round(sum);
    }

    /** The tier for these scores: that of the standing, or a worse one if crimes alone would earn it. */
    public StandingTier tier(ToIntFunction<String> scoreOfCategory) {
        StandingTier earned = tierOf(standing(scoreOfCategory));
        StandingTier crimesAlone = tierOf(-Math.max(0, crimes(scoreOfCategory)));
        // Crimes too small to matter by themselves don't limit anything.
        return crimesAlone == StandingTier.NEUTRAL || crimesAlone.atLeast(earned) ? earned : crimesAlone;
    }

    /** How much crime must be worked off before it stops holding the tier down; 0 if it isn't. */
    public int crimesHoldingBack(ToIntFunction<String> scoreOfCategory) {
        StandingTier tier = tier(scoreOfCategory);
        if (tier == tierOf(standing(scoreOfCategory))) {
            return 0;
        }
        return crimes(scoreOfCategory) + (tier == StandingTier.OUTLAW ? outlawAt : distrustedAt) + 1;
    }

    private int crimes(ToIntFunction<String> scoreOfCategory) {
        return crimeCategory.isEmpty() ? 0 : scoreOfCategory.applyAsInt(crimeCategory);
    }

    public StandingTier tierOf(int standing) {
        if (standing <= outlawAt) {
            return StandingTier.OUTLAW;
        }
        if (standing <= distrustedAt) {
            return StandingTier.DISTRUSTED;
        }
        if (standing >= honoredAt) {
            return StandingTier.HONORED;
        }
        return standing >= trustedAt ? StandingTier.TRUSTED : StandingTier.NEUTRAL;
    }

    /** The standing at which the next better tier begins; empty at the top. */
    public OptionalInt nextTierAt(StandingTier tier) {
        return switch (tier) {
            case OUTLAW -> OptionalInt.of(outlawAt + 1);
            case DISTRUSTED -> OptionalInt.of(distrustedAt + 1);
            case NEUTRAL -> OptionalInt.of(trustedAt);
            case TRUSTED -> OptionalInt.of(honoredAt);
            case HONORED -> OptionalInt.empty();
        };
    }
}
