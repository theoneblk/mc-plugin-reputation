package dev.example.reputation.service;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Remembers who attacked whom first, so that hitting back is not an offense. Bukkit-free, in-memory only. */
public final class ProvocationTracker {

    private static final long PRUNE_INTERVAL_MILLIS = 60_000;

    private record Attack(UUID aggressor, UUID victim) {
    }

    private final Map<Attack, Long> attacks = new HashMap<>();
    private long lastPrune;

    /** Records a hit. @return whether it was self-defense */
    public boolean hit(UUID attacker, UUID victim, long now, long windowMillis) {
        if (now - lastPrune >= PRUNE_INTERVAL_MILLIS) {
            lastPrune = now;
            attacks.values().removeIf(at -> now - at > windowMillis);
        }
        if (isSelfDefense(attacker, victim, now, windowMillis)) {
            return true;
        }
        attacks.put(new Attack(attacker, victim), now);
        return false;
    }

    public boolean isSelfDefense(UUID attacker, UUID victim, long now, long windowMillis) {
        Long provoked = attacks.get(new Attack(victim, attacker));
        return windowMillis > 0 && provoked != null && now - provoked <= windowMillis;
    }
}
