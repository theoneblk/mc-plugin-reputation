package dev.example.reputation.domain;

import java.util.Set;

/**
 * How much the built-in events change standing, for the built-in event capture. Each sub-section can be disabled independently.
 */
public record EventCaptureSettings(Combat combat, Theft theft, Trade trade,
        VillagerAggression villagerAggression, Exploration exploration, Rescue rescue,
        GolemAggression golemAggression, PlayerAggression playerAggression, VillageDamage villageDamage) {

    public EventCaptureSettings {
        if (combat == null) {
            throw new IllegalArgumentException("combat settings must not be null");
        }
        if (theft == null) {
            throw new IllegalArgumentException("theft settings must not be null");
        }
        if (trade == null) {
            throw new IllegalArgumentException("trade settings must not be null");
        }
        if (villagerAggression == null) {
            throw new IllegalArgumentException("villager aggression settings must not be null");
        }
        if (exploration == null) {
            throw new IllegalArgumentException("exploration settings must not be null");
        }
        if (rescue == null) {
            throw new IllegalArgumentException("rescue settings must not be null");
        }
        if (golemAggression == null) {
            throw new IllegalArgumentException("golem aggression settings must not be null");
        }
        if (playerAggression == null) {
            throw new IllegalArgumentException("player aggression settings must not be null");
        }
        if (villageDamage == null) {
            throw new IllegalArgumentException("village damage settings must not be null");
        }
    }

    /** Player-vs-player hostility and settlement-defense protection. */
    public record Combat(boolean enabled, int attackHostilityDelta, int killHostilityDelta,
            int defendDelta) {
    }

    /**
     * Breaking a container inside a settlement's region, or (if {@code containers}) taking items out of one.
     * Another player's containers count too, and toward that player as well. {@code protectedBlocks} are
     * other blocks that must not be broken.
     */
    public record Theft(boolean enabled, int hostilityDelta, int trustDelta, Set<String> protectedBlocks, boolean containers) {

        public Theft {
            protectedBlocks = Set.copyOf(protectedBlocks);
        }
    }

    /** Completing a trade with a villager inside a settlement's region. */
    public record Trade(boolean enabled, int commerceDelta, int trustDelta) {
    }

    /** Hurting or killing a villager inside a settlement's region. */
    public record VillagerAggression(boolean enabled, int attackHostilityDelta,
            int killHostilityDelta, int attackTrustDelta, int killTrustDelta) {
    }

    /** Attacking another player inside a settlement's region, as a crime against the settlement. */
    public record PlayerAggression(boolean enabled, int attackHostilityDelta,
            int killHostilityDelta, int attackTrustDelta, int killTrustDelta) {
    }

    /** Killing an iron golem of a settlement. */
    public record GolemAggression(boolean enabled, int killHostilityDelta,
            int killTrustDelta) {
    }

    /** Entering a settlement's region for the first time ever. */
    public record Exploration(boolean enabled, int delta) {
    }

    /** Destroying the buildings of a discovered village; the deltas are for every few blocks. */
    public record VillageDamage(boolean enabled, int hostilityDelta, int trustDelta) {
    }

    /** Killing a hostile mob that recently hurt another player. */
    public record Rescue(boolean enabled, int protectionDelta, int trustDelta, long windowMillis, long cooldownMillis) {

        public Rescue {
            if (windowMillis < 1) {
                throw new IllegalArgumentException("window-seconds must be at least 1");
            }
            if (cooldownMillis < 0) {
                throw new IllegalArgumentException("cooldown-minutes must not be negative");
            }
        }
    }
}
