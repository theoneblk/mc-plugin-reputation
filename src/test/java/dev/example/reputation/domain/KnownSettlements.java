package dev.example.reputation.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Settlements that tests add and remove. */
public final class KnownSettlements implements Settlements {

    private final List<Settlement> all = new ArrayList<>();

    /** One settlement for each id, named after it with a capital first letter. */
    public KnownSettlements(String... ids) {
        for (String id : ids) {
            all.add(new Settlement(id, Character.toUpperCase(id.charAt(0)) + id.substring(1), false));
        }
    }

    public KnownSettlements(List<Settlement> settlements) {
        all.addAll(settlements);
    }

    public void clear() {
        all.clear();
    }

    @Override
    public List<Settlement> all() {
        return List.copyOf(all);
    }

    @Override
    public Optional<Settlement> byId(String id) {
        return all.stream().filter(settlement -> settlement.id().equals(id)).findFirst();
    }
}
