package dev.example.reputation.worldcore;

import dev.example.reputation.domain.StandingTier;
import dev.example.worldcore.api.FailureLog;
import dev.example.worldcore.api.HistoryEvent;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.Namespace;
import dev.example.worldcore.api.Region;
import dev.example.worldcore.api.WorldCore;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;

/**
 * Writes standing changes and Wanted status into WorldCore's history. Each write is guarded: a failure is logged
 * once for each kind and never reaches the score change that caused it. Main thread only.
 */
final class StandingHistory {

    static final Key STANDING_CHANGED = new Key("reputation", "standing_changed");
    static final Key WANTED = new Key("reputation", "wanted");

    private final WorldCore core;
    private final Namespace namespace;
    private final SettlementHost host;
    private final FailureLog failures;

    StandingHistory(WorldCore core, Namespace namespace, SettlementHost host, FailureLog failures) {
        this.core = core;
        this.namespace = namespace;
        this.host = host;
        this.failures = failures;
    }

    /** Records "<player>: <old> to <new>" on the settlement, if the player is online. */
    void tierChanged(UUID player, String settlementId, StandingTier before, StandingTier after) {
        failures.run("record a standing change", () -> {
            if (host.locationOf(player).isEmpty()) {
                return;
            }
            UUID settlement = UUID.fromString(settlementId);
            long now = System.currentTimeMillis();
            String detail = name(player) + ": " + before.displayName() + " to " + after.displayName();
            namespace.record(new HistoryEvent(settlement, STANDING_CHANGED, now, clip(detail),
                    key(player, settlement, after.name(), now)));
        });
    }

    /**
     * Records that the player is now Wanted, on the settlement at their location, or on the base region there.
     * Nothing is recorded if no WorldCore region is there.
     */
    void wanted(UUID player) {
        failures.run("record Wanted status", () -> {
            Optional<Location> at = host.locationOf(player);
            if (at.isEmpty() || at.get().getWorld() == null) {
                return;
            }
            Location where = at.get();
            UUID world = where.getWorld().getUID();
            int x = where.getBlockX();
            int y = where.getBlockY();
            int z = where.getBlockZ();
            Optional<Region> region = core.settlement(world, x, y, z);
            if (region.isEmpty()) {
                region = core.baseRegion(world, x, z);
            }
            if (region.isEmpty()) {
                return;
            }
            long now = System.currentTimeMillis();
            String detail = name(player) + " is now Wanted for attacking other players.";
            namespace.record(new HistoryEvent(region.get().id(), WANTED, now, clip(detail),
                    key(player, region.get().id(), "wanted", now)));
        });
    }

    /** Player, target, and tier or "wanted", and the time: the same event recorded twice is ignored. */
    private static String key(UUID player, UUID target, String tier, long now) {
        return player + ":" + target + ":" + tier + ":" + now;
    }

    private static String clip(String detail) {
        return detail.length() <= HistoryEvent.MAX_DETAIL_LENGTH ? detail
                : detail.substring(0, HistoryEvent.MAX_DETAIL_LENGTH);
    }

    private String name(UUID player) {
        return core.playerName(player).orElseGet(player::toString);
    }
}
