package dev.example.reputation.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Remembers which hostile mobs recently hurt which players, so killing one
 * can be credited as a rescue. Requiring real damage to someone else, plus a
 * cooldown per (rescuer, rescued) pair, keeps this hard to farm. Bukkit-free
 * and in-memory only: a restart clears cooldowns.
 */
public final class RescueTracker {

    private static final long PRUNE_INTERVAL_MILLIS = 60_000;

    private record Pair(UUID rescuer, UUID rescued) {
    }

    /** Mob to each player it hurt, and when. */
    private final Map<UUID, Map<UUID, Long>> attacks = new HashMap<>();
    private final Map<Pair, Long> lastCredited = new HashMap<>();
    private long lastPrune;

    public void mobHurtPlayer(UUID mob, UUID player, long now, long windowMillis, long cooldownMillis) {
        prune(now, windowMillis, cooldownMillis);
        attacks.computeIfAbsent(mob, id -> new HashMap<>()).put(player, now);
    }

    /** @return the players this kill rescued; each counts at most once per cooldown */
    public List<UUID> mobKilled(UUID mob, UUID killer, long now, long windowMillis, long cooldownMillis) {
        List<UUID> rescued = new ArrayList<>();
        Map<UUID, Long> victims = attacks.remove(mob);
        if (victims == null) {
            return rescued;
        }
        victims.forEach((victim, at) -> {
            if (victim.equals(killer) || now - at > windowMillis) {
                return;
            }
            Pair pair = new Pair(killer, victim);
            Long last = lastCredited.get(pair);
            if (last == null || now - last >= cooldownMillis) {
                lastCredited.put(pair, now);
                rescued.add(victim);
            }
        });
        return rescued;
    }

    /** Forgets a mob that died without a player killing it. */
    public void forget(UUID mob) {
        attacks.remove(mob);
    }

    int trackedMobs() {
        return attacks.size();
    }

    private void prune(long now, long windowMillis, long cooldownMillis) {
        if (now - lastPrune < PRUNE_INTERVAL_MILLIS) {
            return;
        }
        lastPrune = now;
        attacks.values().removeIf(victims -> {
            victims.values().removeIf(at -> now - at > windowMillis);
            return victims.isEmpty();
        });
        lastCredited.values().removeIf(at -> now - at >= cooldownMillis);
    }
}
