package dev.example.reputation.listener;

import org.bukkit.event.entity.EntityDamageEvent;

/** Tells attacks that hurt from those that did nothing. */
final class Harm {

    private Harm() {
    }

    /**
     * Whether this did any harm, also if only to absorption hearts: the final damage leaves those out, and
     * then whoever was attacked first would look like the attacker when hitting back.
     */
    @SuppressWarnings("deprecation") // there is no other way to ask what absorption took
    static boolean hurts(EntityDamageEvent event) {
        return event.getFinalDamage() - event.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION) > 0;
    }
}
