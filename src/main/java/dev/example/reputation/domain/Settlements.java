package dev.example.reputation.domain;

import java.util.List;
import java.util.Optional;

/** The settlements that exist now. WorldCore owns them; this is how the Bukkit-free code sees them. */
public interface Settlements {

    List<Settlement> all();

    Optional<Settlement> byId(String id);

    default boolean contains(String id) {
        return byId(id).isPresent();
    }
}
