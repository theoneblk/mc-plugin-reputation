package dev.example.reputation.domain;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The reputation categories: the five built-in ones, which always exist, and
 * any that administrators add in config.yml.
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

    /** The built-in categories, as in the bundled config.yml. Each is used where config.yml leaves it out. */
    public static CategoryRegistry defaults() {
        return new CategoryRegistry(List.of(
                new ReputationCategory(ReputationCategory.TRUST, "Trust",
                        new ReputationCategory.Decay(0.1, 3, 3, 3)),
                new ReputationCategory(ReputationCategory.COMMERCE, "Commerce"),
                new ReputationCategory(ReputationCategory.PROTECTION, "Protection"),
                new ReputationCategory(ReputationCategory.EXPLORATION, "Exploration"),
                new ReputationCategory(ReputationCategory.HOSTILITY, "Hostility",
                        new ReputationCategory.Decay(1, 0, 0, 0))));
    }
}
