package dev.example.reputation.service;

import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.ScoreState;
import dev.example.reputation.domain.TargetType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;

/**
 * Current reputation scores per (player, target, category). Deliberately
 * Bukkit-free so it can be unit-tested without a server; mirrors the
 * seasoncycle {@code CalendarService} pattern of a plain in-memory model that
 * storage reads from and writes into. Not thread-safe: every mutation must
 * happen on the main thread (event listeners, commands, and the decay task).
 */
public final class ReputationLedger {

    /** One row of the ledger, as persisted. */
    public record LedgerEntry(UUID actor, TargetType targetType, String targetId, String categoryId,
            int score, long lastUpdatedMillis, long lockedUntilMillis, int severeStreak,
            long lastSevereMillis) {

        public LedgerEntry(UUID actor, TargetType targetType, String targetId, String categoryId, int score,
                long lastUpdatedMillis, long lockedUntilMillis, int severeStreak) {
            this(actor, targetType, targetId, categoryId, score, lastUpdatedMillis, lockedUntilMillis,
                    severeStreak, 0);
        }

        public ScoreState state() {
            return new ScoreState(score, lastUpdatedMillis, lockedUntilMillis, severeStreak, lastSevereMillis);
        }
    }

    private record Key(UUID actor, TargetType targetType, String targetId, String categoryId) {
    }

    private final Map<Key, ScoreState> states = new LinkedHashMap<>();
    /** Each player's keys toward other players: whether someone is Wanted is asked on every hit. */
    private final Map<UUID, Set<Key>> towardPlayers = new HashMap<>();
    /** What storage doesn't have yet. */
    private final Set<Key> changed = new LinkedHashSet<>();

    public int score(UUID actor, ReputationTarget target, String categoryId) {
        return state(actor, target, categoryId, 0).score();
    }

    /** The full score state, or a fresh one stamped with {@code nowMillis} if absent. */
    public ScoreState state(UUID actor, ReputationTarget target, String categoryId, long nowMillis) {
        return states.getOrDefault(keyOf(actor, target, categoryId), ScoreState.initial(nowMillis));
    }

    /** Stores a fully-computed state, e.g. the result of {@code OffensePolicy} or {@code DecayPolicy}. */
    public void apply(UUID actor, ReputationTarget target, String categoryId, ScoreState state) {
        Key key = keyOf(actor, target, categoryId);
        if (!state.equals(put(key, state))) {
            changed.add(key);
        }
    }

    private ScoreState put(Key key, ScoreState state) {
        if (key.targetType() == TargetType.PLAYER) {
            towardPlayers.computeIfAbsent(key.actor(), id -> new HashSet<>()).add(key);
        }
        return states.put(key, state);
    }

    /** Overwrites the current score, resetting its lock/streak (an explicit admin correction). */
    public ScoreState set(UUID actor, ReputationTarget target, String categoryId, int value, long nowMillis) {
        ScoreState updated = new ScoreState(value, nowMillis, 0, 0);
        apply(actor, target, categoryId, updated);
        return updated;
    }

    /** The sum of a player's positive scores toward other players in one category. */
    public int totalTowardPlayers(UUID actor, String categoryId) {
        return totalTowardPlayers(actor, categoryId, ScoreState::score);
    }

    /** As {@link #totalTowardPlayers(UUID, String)}, but each entry's score comes from {@code scoreOf}. */
    public int totalTowardPlayers(UUID actor, String categoryId, ToIntFunction<ScoreState> scoreOf) {
        long total = 0;
        for (Key key : towardPlayers.getOrDefault(actor, Set.of())) {
            if (key.categoryId().equals(categoryId)) {
                total += Math.max(0, scoreOf.applyAsInt(states.get(key)));
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    /** Every player with a score toward this target, in any category. */
    public Set<UUID> actorsToward(ReputationTarget target) {
        Set<UUID> actors = new LinkedHashSet<>();
        for (Key key : states.keySet()) {
            if (key.targetType() == target.type() && key.targetId().equals(target.id())) {
                actors.add(key.actor());
            }
        }
        return actors;
    }

    /** Brings every score within {@code limit} of zero. */
    public void limitScores(int limit) {
        states.replaceAll((key, state) -> {
            if (Math.abs((long) state.score()) <= limit) {
                return state;
            }
            changed.add(key);
            return state.withScore(Math.clamp(state.score(), -limit, limit), state.lastUpdatedMillis());
        });
    }

    /** Replaces the entire ledger with the given entries, e.g. after loading from storage. */
    public void load(List<LedgerEntry> entries) {
        states.clear();
        towardPlayers.clear();
        changed.clear();
        for (LedgerEntry entry : entries) {
            put(new Key(entry.actor(), entry.targetType(), entry.targetId(), entry.categoryId()),
                    entry.state());
        }
    }

    public List<LedgerEntry> entries() {
        List<LedgerEntry> result = new ArrayList<>();
        for (Map.Entry<Key, ScoreState> entry : states.entrySet()) {
            result.add(entryOf(entry.getKey(), entry.getValue()));
        }
        return result;
    }

    /** Returns the current state of every entry changed since the last drain, and starts over. */
    public List<LedgerEntry> drainChanged() {
        List<LedgerEntry> result = changed.stream().map(key -> entryOf(key, states.get(key))).toList();
        changed.clear();
        return result;
    }

    /** Marks entries whose save failed, so that the next drain has their state at that time. */
    public void markChanged(List<LedgerEntry> entries) {
        for (LedgerEntry entry : entries) {
            changed.add(new Key(entry.actor(), entry.targetType(), entry.targetId(), entry.categoryId()));
        }
    }

    public int size() {
        return states.size();
    }

    private static LedgerEntry entryOf(Key key, ScoreState state) {
        return new LedgerEntry(key.actor(), key.targetType(), key.targetId(), key.categoryId(), state.score(),
                state.lastUpdatedMillis(), state.lockedUntilMillis(), state.severeStreak(),
                state.lastSevereMillis());
    }

    private static Key keyOf(UUID actor, ReputationTarget target, String categoryId) {
        return new Key(actor, target.type(), target.id(), categoryId);
    }
}
