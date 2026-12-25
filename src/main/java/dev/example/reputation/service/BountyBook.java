package dev.example.reputation.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The emeralds players have put on each other's heads. Changed on the main
 * thread, read by the thread that saves it, hence synchronized. Bukkit-free.
 */
public final class BountyBook {

    /** What one player has put on another. */
    public record Bounty(UUID target, UUID placer, int emeralds) {
    }

    private final Map<UUID, Map<UUID, Integer>> byTarget = new HashMap<>();

    public synchronized void load(List<Bounty> bounties) {
        byTarget.clear();
        bounties.forEach(b -> add(b.target(), b.placer(), b.emeralds()));
    }

    public synchronized void add(UUID target, UUID placer, int emeralds) {
        if (emeralds < 1) {
            throw new IllegalArgumentException("a bounty must be at least 1");
        }
        byTarget.computeIfAbsent(target, id -> new LinkedHashMap<>()).merge(placer, emeralds, Math::addExact);
    }

    public synchronized int placedBy(UUID target, UUID placer) {
        return byTarget.getOrDefault(target, Map.of()).getOrDefault(placer, 0);
    }

    /** Everything one player has put on others. */
    public synchronized List<Bounty> placedBy(UUID placer) {
        return all().stream().filter(bounty -> bounty.placer().equals(placer)).toList();
    }

    public synchronized int total(UUID target) {
        return (int) Math.min(Integer.MAX_VALUE, byTarget.getOrDefault(target, Map.of()).values().stream()
                .mapToLong(Integer::longValue).sum());
    }

    /** Takes back what one player put on another. @return the emeralds to refund */
    public synchronized int cancel(UUID target, UUID placer) {
        Map<UUID, Integer> bounties = byTarget.get(target);
        Integer emeralds = bounties == null ? null : bounties.remove(placer);
        if (bounties != null && bounties.isEmpty()) {
            byTarget.remove(target);
        }
        return emeralds == null ? 0 : emeralds;
    }

    /** Removes everything on a player's head. @return the emeralds to pay out */
    public synchronized int claim(UUID target) {
        int total = total(target);
        byTarget.remove(target);
        return total;
    }

    public synchronized List<UUID> targets() {
        return List.copyOf(byTarget.keySet());
    }

    public synchronized List<Bounty> all() {
        List<Bounty> result = new ArrayList<>();
        byTarget.forEach((target, bounties) -> bounties.forEach((placer, emeralds) ->
                result.add(new Bounty(target, placer, emeralds))));
        return result;
    }
}
