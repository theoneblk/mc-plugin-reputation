package dev.example.reputation.service;

import dev.example.reputation.domain.AmendsKind;
import dev.example.reputation.domain.LedgerChange;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * What players can still do to make up for recent offenses. Each offense is a
 * debt of its own, settled once everything it took is back. Main thread only.
 * Bukkit-free: things owed are identified by any value with equality, which a
 * {@link ThingFormat} turns into bytes for storage.
 */
public final class AmendsBook {

    /**
     * How things owed are stored. Reading what was written must give an equal thing. Either method
     * may throw any RuntimeException for something it can't handle.
     */
    public interface ThingFormat {
        byte[] write(AmendsKind kind, Object thing);

        Object read(AmendsKind kind, byte[] data);
    }

    /** One thing owed, and how many of it. */
    public record StoredThing(byte[] data, int amount) {
    }

    /** A debt as it is stored. Lower ids are older. */
    public record StoredDebt(long id, UUID player, String settlementId, AmendsKind kind, List<StoredThing> missing,
            List<LedgerChange> cost, long expiresAt) {
    }

    /**
     * What storage has to catch up with.
     *
     * @param open the current state of debts that are new or partly repaid
     * @param gone ids of debts that were settled or expired
     */
    public record Changes(List<StoredDebt> open, List<Long> gone) {

        public static final Changes NONE = new Changes(List.of(), List.of());

        public boolean isEmpty() {
            return open.isEmpty() && gone.isEmpty();
        }
    }

    /** @param cost the score changes the offense really caused */
    private record Debt(long id, UUID player, String settlementId, AmendsKind kind, Map<Object, Integer> missing,
            List<LedgerChange> cost, long expiresAt) {
    }

    /** What is left of one debt. */
    public record Owed(AmendsKind kind, Map<Object, Integer> missing, long expiresAt) {
    }

    /**
     * @param accepted whether any of it was owed
     * @param settled  the cost of each offense that is now made up for
     */
    public record Repayment(boolean accepted, List<List<LedgerChange>> settled) {
    }

    private final ThingFormat format;
    private final Consumer<String> problems;
    /** Oldest first. */
    private final List<Debt> debts = new ArrayList<>();
    /** Ids of debts that differ from what is stored. */
    private final Set<Long> changed = new LinkedHashSet<>();
    private long lastId;

    /** @param problems told about debts that can't be stored or restored */
    public AmendsBook(ThingFormat format, Consumer<String> problems) {
        this.format = format;
        this.problems = problems;
    }

    /** Replaces everything with what was stored, except debts that can't be read any more. */
    public void load(List<StoredDebt> stored) {
        debts.clear();
        changed.clear();
        lastId = 0;
        for (StoredDebt debt : stored) {
            lastId = Math.max(lastId, debt.id());
            try {
                Map<Object, Integer> missing = new HashMap<>();
                debt.missing().forEach(m -> missing.merge(format.read(debt.kind(), m.data()), m.amount(),
                        Integer::sum));
                debts.add(new Debt(debt.id(), debt.player(), debt.settlementId(), debt.kind(), missing,
                        List.copyOf(debt.cost()), debt.expiresAt()));
            } catch (RuntimeException e) {
                problems.accept("Could not restore what " + debt.player() + " can make amends for ("
                        + debt.kind().id() + "): " + e);
            }
        }
        debts.sort(Comparator.comparingLong(Debt::id));
    }

    /** What changed since the last time, without debts that have expired by now. */
    public Changes drainChanged(long nowMillis) {
        forgetExpired(nowMillis);
        if (changed.isEmpty()) {
            return Changes.NONE;
        }
        Set<Long> gone = new LinkedHashSet<>(changed);
        List<StoredDebt> open = new ArrayList<>();
        for (Debt debt : debts) {
            if (!gone.remove(debt.id())) {
                continue;
            }
            try {
                List<StoredThing> missing = new ArrayList<>();
                debt.missing().forEach((thing, amount) ->
                        missing.add(new StoredThing(format.write(debt.kind(), thing), amount)));
                open.add(new StoredDebt(debt.id(), debt.player(), debt.settlementId(), debt.kind(), missing,
                        debt.cost(), debt.expiresAt()));
            } catch (RuntimeException e) {
                problems.accept("Could not save what " + debt.player() + " can make amends for ("
                        + debt.kind().id() + "); it will be forgotten at the next restart: " + e);
            }
        }
        changed.clear();
        return new Changes(open, List.copyOf(gone));
    }

    /** Has these saved again, in whatever state they are in by then. */
    public void markChanged(Changes failed) {
        failed.open().forEach(debt -> changed.add(debt.id()));
        changed.addAll(failed.gone());
    }

    public void owe(UUID player, String settlementId, AmendsKind kind, Map<?, Integer> missing,
            List<LedgerChange> cost, long nowMillis, long expiresAt) {
        forgetExpired(nowMillis);
        if (!missing.isEmpty() && !cost.isEmpty()) {
            debts.add(new Debt(++lastId, player, settlementId, kind, new HashMap<>(missing), List.copyOf(cost),
                    expiresAt));
            changed.add(lastId);
        }
    }

    /** Puts what was given toward the player's debts, oldest first. Anything not owed is ignored. */
    public Repayment repay(UUID player, String settlementId, AmendsKind kind, Map<?, Integer> given,
            long nowMillis) {
        forgetExpired(nowMillis);
        Map<Object, Integer> left = new HashMap<>(given);
        boolean accepted = false;
        List<List<LedgerChange>> settled = new ArrayList<>();
        for (Iterator<Debt> it = debts.iterator(); it.hasNext();) {
            Debt debt = it.next();
            if (debt.kind() != kind || !debt.player().equals(player) || !debt.settlementId().equals(settlementId)) {
                continue;
            }
            for (Object thing : List.copyOf(debt.missing().keySet())) {
                int used = Math.min(debt.missing().get(thing), left.getOrDefault(thing, 0));
                if (used > 0) {
                    accepted = true;
                    changed.add(debt.id());
                    left.merge(thing, -used, Integer::sum);
                    debt.missing().computeIfPresent(thing, (t, amount) -> amount == used ? null : amount - used);
                }
            }
            if (debt.missing().isEmpty()) {
                settled.add(debt.cost());
                it.remove();
            }
        }
        return new Repayment(accepted, settled);
    }

    public List<Owed> owed(UUID player, String settlementId, long nowMillis) {
        forgetExpired(nowMillis);
        return debts.stream().filter(d -> d.player().equals(player) && d.settlementId().equals(settlementId))
                .map(d -> new Owed(d.kind(), Map.copyOf(d.missing()), d.expiresAt())).toList();
    }

    private void forgetExpired(long nowMillis) {
        debts.removeIf(debt -> {
            boolean expired = debt.expiresAt() <= nowMillis;
            if (expired) {
                changed.add(debt.id());
            }
            return expired;
        });
    }
}
