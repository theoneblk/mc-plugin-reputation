package dev.example.reputation.domain;

/** What a player's standing with a settlement does in the world. */
public record ConsequenceSettings(boolean refuseOutlaws, Prices prices, Golems golems, boolean blockHoppers) {

    /** Percentages added to what villagers ask for; negative is a discount. */
    public record Prices(boolean enabled, int outlawPercent, int distrustedPercent, int trustedPercent,
            int honoredPercent) {

        public Prices {
            for (int percent : new int[] {outlawPercent, distrustedPercent, trustedPercent, honoredPercent}) {
                if (percent < -100 || percent > 1000) {
                    throw new IllegalArgumentException("percentages must be between -100 and 1000");
                }
            }
        }

        public int percent(StandingTier tier) {
            return switch (tier) {
                case OUTLAW -> outlawPercent;
                case DISTRUSTED -> distrustedPercent;
                case NEUTRAL -> 0;
                case TRUSTED -> trustedPercent;
                case HONORED -> honoredPercent;
            };
        }

        /** How many items to add to (or take off) a trade that normally asks for {@code baseAmount}. */
        public int adjustment(int baseAmount, StandingTier tier) {
            return enabled ? Math.round(baseAmount * percent(tier) / 100f) : 0;
        }
    }

    /** Iron golems attacking outlaws on sight. */
    public record Golems(boolean enabled, int range) {

        public Golems {
            if (range < 1 || range > 64) {
                throw new IllegalArgumentException("range must be between 1 and 64");
            }
        }
    }
}
