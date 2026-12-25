package dev.example.reputation.worldcore;

import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.Settlements;
import dev.example.worldcore.api.Region;
import dev.example.worldcore.api.SettlementType;
import dev.example.worldcore.api.WorldCore;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;

/**
 * The WorldCore settlements that have standings: villages, and those plugins made. WorldCore also makes settlements
 * around places nobody lives in, such as shipwrecks and outposts; here those are the wilderness, and so are players'
 * claims. They are looked up each time, so nothing here can be out of date. Main thread only.
 */
public final class WorldCoreSettlements implements Settlements {

    private final WorldCore core;

    WorldCoreSettlements(WorldCore core) {
        this.core = core;
    }

    @Override
    public List<Settlement> all() {
        return core.settlements().stream().filter(this::hasStanding).map(WorldCoreSettlements::settlement).toList();
    }

    @Override
    public Optional<Settlement> byId(String id) {
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return core.region(uuid).filter(this::hasStanding).map(WorldCoreSettlements::settlement);
    }

    /** The settlement at a location, if there is one. */
    public Optional<Settlement> at(Location location) {
        if (location.getWorld() == null) {
            return Optional.empty();
        }
        // Not core.settlement: a shipwreck may lie above the town it is in.
        return core.overlays(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(),
                location.getBlockZ()).stream().filter(this::hasStanding).findFirst()
                .map(WorldCoreSettlements::settlement);
    }

    private boolean hasStanding(Region region) {
        if (!WorldCore.SETTLEMENT.equals(region.type())) {
            return false;
        }
        SettlementType type = core.settlementType(region);
        return type != SettlementType.LANDMARK && type != SettlementType.PLAYER_CLAIM;
    }

    private static Settlement settlement(Region region) {
        return new Settlement(region.id().toString(), region.name(), Region.OWNER_WORLDCORE.equals(region.owner()));
    }
}
