package dev.example.reputation.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One player's viewing of one protected container. Keeps the net movement
 * per kind of item, so rearranging the contents, putting things back, or
 * taking back something deposited moments ago is not theft. Judged once, when
 * the container is closed. Bukkit-free: {@code K} identifies a kind of item.
 */
public final class ContainerViewing<K> {

    private final String settlementId;
    private final Set<UUID> owners;
    private final Map<K, Integer> before;
    private final Map<K, Integer> net = new HashMap<>();
    private boolean estimated;

    /**
     * @param owners the players the container belongs to; empty if it is the settlement's
     * @param before what the container held when it was opened
     */
    public ContainerViewing(String settlementId, Set<UUID> owners, Map<K, Integer> before) {
        this.settlementId = settlementId;
        this.owners = Set.copyOf(owners);
        this.before = Map.copyOf(before);
    }

    public String settlementId() {
        return settlementId;
    }

    public Set<UUID> owners() {
        return owners;
    }

    public void deposited(K item, int amount) {
        if (amount > 0) {
            net.merge(item, amount, Integer::sum);
        }
    }

    public void taken(K item, int amount) {
        if (amount > 0) {
            net.merge(item, -amount, Integer::sum);
        }
    }

    /** Some amounts are a guess: good enough to notice theft, but not to say what would make up for it. */
    public void markEstimated() {
        estimated = true;
    }

    public boolean isEstimated() {
        return estimated;
    }

    /** Whether the player leaves with more of any item than they put in. */
    public boolean isTheft() {
        return net.values().stream().anyMatch(amount -> amount < 0);
    }

    /** What the player leaves with that they didn't put in. */
    public Map<K, Integer> stolen() {
        Map<K, Integer> stolen = new HashMap<>();
        net.forEach((item, amount) -> {
            if (amount < 0) {
                stolen.put(item, -amount);
            }
        });
        return stolen;
    }

    /**
     * What the player added, counting only what is really there.
     *
     * @param after what the container holds now
     */
    public Map<K, Integer> added(Map<K, Integer> after) {
        Map<K, Integer> added = new HashMap<>();
        net.forEach((item, amount) -> {
            int more = Math.min(amount, after.getOrDefault(item, 0) - before.getOrDefault(item, 0));
            if (more > 0) {
                added.put(item, more);
            }
        });
        return added;
    }
}
