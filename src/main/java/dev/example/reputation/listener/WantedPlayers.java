package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.TargetType;
import dev.example.reputation.domain.WantedSettings;
import dev.example.worldcore.api.Notice;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;


import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who is Wanted: players whose hostility toward all others adds up to too
 * much, or who have a bounty on their head. Anyone may attack them without
 * consequences. Running it checks whether anyone's time is up.
 */
public final class WantedPlayers implements Runnable {

    private final ReputationPlugin plugin;
    /** Everyone last known to be Wanted, to notice changes. */
    private final Set<UUID> known = new HashSet<>();

    public WantedPlayers(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    /** Takes stock without announcing anyone, e.g. at startup or after a reload. */
    public void reset() {
        known.clear();
        Set<UUID> candidates = new HashSet<>(plugin.bounties().targets());
        // One pass over the ledger to find who is worth a closer look.
        Map<UUID, Long> totals = new HashMap<>();
        plugin.service().ledger().entries().stream()
                .filter(entry -> entry.targetType() == TargetType.PLAYER && entry.score() > 0)
                .forEach(entry -> totals.merge(entry.actor(), (long) entry.score(), Long::sum));
        totals.forEach((player, total) -> {
            if (total >= plugin.settings().wanted().threshold()) {
                candidates.add(player);
            }
        });
        candidates.stream().filter(this::isWanted).forEach(known::add);
    }

    public boolean isWanted(UUID player) {
        WantedSettings settings = plugin.settings().wanted();
        return settings.enabled()
                && (!plugin.bounties().total(player).isEmpty() || hostility(player) >= settings.threshold());
    }

    /** A player's hostility toward all other players together, with decay that is due applied. */
    public int hostility(UUID player) {
        return plugin.service().hostilityTowardPlayers(player,
                ReputationCategory.HOSTILITY, System.currentTimeMillis());
    }

    public List<UUID> all() {
        return List.copyOf(known);
    }

    /** Announces it if this player just became Wanted or stopped being so. */
    public void refresh(UUID player) {
        boolean wanted = isWanted(player);
        if (wanted ? !known.add(player) : !known.remove(player)) {
            return;
        }
        if (wanted) {
            plugin.worldLink().wanted(player);
        }
        if (plugin.settings().wanted().announce()) {
            String name = plugin.worldLink().nameOf(player);
            plugin.worldLink().publish(Notice.newsForEveryone().about(player).chat(wanted
                    ? Component.text(name + " is now Wanted for crimes against other players. Anyone may attack them.",
                            NamedTextColor.RED)
                    : Component.text(name + " is no longer Wanted.", NamedTextColor.GRAY)));
        }
    }

    @Override
    public void run() {
        all().forEach(this::refresh);
    }
}
