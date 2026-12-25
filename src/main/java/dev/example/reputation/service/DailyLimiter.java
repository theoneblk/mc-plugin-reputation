package dev.example.reputation.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Counts how much each player has done toward each settlement today (UTC).
 * Bukkit-free; every method must be called on the main thread.
 */
public final class DailyLimiter {

    private static final long MILLIS_PER_DAY = 24L * 60 * 60 * 1000;

    /** One count, as persisted. {@code day} is in days since 1970. */
    public record Count(long day, String kind, UUID player, String settlementId, int used) {
    }

    private record Key(String kind, UUID player, String settlementId) {
    }

    private final Map<Key, Integer> used = new HashMap<>();
    /** What storage doesn't have yet. */
    private final Set<Key> changed = new HashSet<>();
    private long day = Long.MIN_VALUE;

    /** Continues with stored counts, if they are from today. */
    public void load(List<Count> stored, long nowMillis) {
        used.clear();
        changed.clear();
        rollOver(nowMillis);
        for (Count count : stored) {
            if (count.day() == day) {
                used.put(new Key(count.kind(), count.player(), count.settlementId()), count.used());
            }
        }
    }

    /** Returns the counts changed since the last drain, and starts over. */
    public List<Count> drainChanged() {
        List<Count> result = changed.stream()
                .map(key -> new Count(day, key.kind(), key.player(), key.settlementId(), used.get(key))).toList();
        changed.clear();
        return result;
    }

    /** Marks counts whose save failed, unless a new day has made them irrelevant. */
    public void markChanged(List<Count> failed) {
        for (Count count : failed) {
            if (count.day() == day) {
                changed.add(new Key(count.kind(), count.player(), count.settlementId()));
            }
        }
    }

    /** @param limit 0 means unlimited */
    public int remaining(String kind, UUID player, String settlementId, int limit, long nowMillis) {
        rollOver(nowMillis);
        return limit == 0 ? Integer.MAX_VALUE
                : Math.max(0, limit - used.getOrDefault(new Key(kind, player, settlementId), 0));
    }

    public void use(String kind, UUID player, String settlementId, int amount, long nowMillis) {
        rollOver(nowMillis);
        if (amount > 0) {
            Key key = new Key(kind, player, settlementId);
            used.merge(key, amount, Integer::sum);
            changed.add(key);
        }
    }

    /** Uses one if any are left. */
    public boolean tryUse(String kind, UUID player, String settlementId, int limit, long nowMillis) {
        if (remaining(kind, player, settlementId, limit, nowMillis) < 1) {
            return false;
        }
        use(kind, player, settlementId, 1, nowMillis);
        return true;
    }

    private void rollOver(long nowMillis) {
        long today = Math.floorDiv(nowMillis, MILLIS_PER_DAY);
        if (today != day) {
            day = today;
            used.clear();
            changed.clear();
        }
    }
}
