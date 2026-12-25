package dev.example.reputation.domain;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The configurable set of reputation categories. Administrators can add,
 * rename, or remove categories through config.yml; nothing here is a fixed
 * enum.
 */
public final class CategoryRegistry {

    private final Map<String, ReputationCategory> categories;

    public CategoryRegistry(Collection<ReputationCategory> categories) {
        Map<String, ReputationCategory> map = new LinkedHashMap<>();
        for (ReputationCategory category : categories) {
            if (map.containsKey(category.id())) {
                throw new IllegalArgumentException("duplicate category id: " + category.id());
            }
            map.put(category.id(), category);
        }
        this.categories = Collections.unmodifiableMap(map);
    }

    public boolean contains(String id) {
        return categories.containsKey(id);
    }

    public Optional<ReputationCategory> byId(String id) {
        return Optional.ofNullable(categories.get(id));
    }

    public List<ReputationCategory> all() {
        return List.copyOf(categories.values());
    }

    public int size() {
        return categories.size();
    }

    /** The five categories named in the plan, used when config.yml has none defined. */
    public static CategoryRegistry defaults() {
        return new CategoryRegistry(List.of(
                new ReputationCategory("trust", "Trust"),
                new ReputationCategory("commerce", "Commerce"),
                new ReputationCategory("protection", "Protection"),
                new ReputationCategory("exploration", "Exploration"),
                new ReputationCategory("hostility", "Hostility")));
    }
}
