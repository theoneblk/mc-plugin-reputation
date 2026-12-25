package dev.example.reputation.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The emeralds and money that players have put on each other's heads. They were taken from the placer, so
 * whatever is removed here has to be paid out.
 */
public final class BountyBook {

    /** @param money in whole units of the server's economy */
    public record Reward(int emeralds, long money) {

        public static final Reward NONE = new Reward(0, 0);

        public Reward {
            if (emeralds < 0 || money < 0) {
                throw new IllegalArgumentException("a reward must not be negative");
            }
        }

        public Reward plus(Reward other) {
            return new Reward(Math.addExact(emeralds, other.emeralds), Math.addExact(money, other.money));
        }

        public boolean isEmpty() {
            return emeralds == 0 && money == 0;
        }
    }

    /** What one player has put on another. */
    public record Bounty(UUID target, UUID placer, Reward reward) {
    }

    private final Map<UUID, Map<UUID, Reward>> byTarget = new HashMap<>();

    public synchronized void load(List<Bounty> bounties) {
        byTarget.clear();
        bounties.forEach(b -> add(b.target(), b.placer(), b.reward()));
    }

    public synchronized void add(UUID target, UUID placer, Reward reward) {
        if (reward.isEmpty()) {
            throw new IllegalArgumentException("a bounty must be at least 1");
        }
        byTarget.computeIfAbsent(target, id -> new LinkedHashMap<>()).merge(placer, reward, Reward::plus);
    }

    public synchronized Reward placedBy(UUID target, UUID placer) {
        return byTarget.getOrDefault(target, Map.of()).getOrDefault(placer, Reward.NONE);
    }

    /** Everything one player has put on others. */
    public synchronized List<Bounty> placedBy(UUID placer) {
        return all().stream().filter(bounty -> bounty.placer().equals(placer)).toList();
    }

    public synchronized Reward total(UUID target) {
        return byTarget.getOrDefault(target, Map.of()).values().stream().reduce(Reward.NONE, Reward::plus);
    }

    /**
     * Takes back what one player put on another.
     *
     * @param money whether to take the money too; false leaves it, for when it can't be paid out
     * @return what to refund
     */
    public synchronized Reward cancel(UUID target, UUID placer, boolean money) {
        Map<UUID, Reward> bounties = byTarget.get(target);
        Reward placed = bounties == null ? null : bounties.remove(placer);
        if (placed == null) {
            return Reward.NONE;
        }
        if (!money && placed.money() > 0) {
            bounties.put(placer, new Reward(0, placed.money()));
        }
        if (bounties.isEmpty()) {
            byTarget.remove(target);
        }
        return new Reward(placed.emeralds(), money ? placed.money() : 0);
    }

    /**
     * Removes everything on a player's head.
     *
     * @param money whether to take the money too; false leaves it, for when it can't be paid out
     * @return what to pay out
     */
    public synchronized Reward claim(UUID target, boolean money) {
        return List.copyOf(byTarget.getOrDefault(target, Map.of()).keySet()).stream()
                .map(placer -> cancel(target, placer, money)).reduce(Reward.NONE, Reward::plus);
    }

    public synchronized List<UUID> targets() {
        return List.copyOf(byTarget.keySet());
    }

    public synchronized List<Bounty> all() {
        List<Bounty> result = new ArrayList<>();
        byTarget.forEach((target, bounties) -> bounties.forEach((placer, reward) ->
                result.add(new Bounty(target, placer, reward))));
        return result;
    }
}
