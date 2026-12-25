package dev.example.reputation.worldcore;

import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.Settlements;
import dev.example.worldcore.api.Region;
import dev.example.worldcore.api.WorldCore;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Location;

/** Looks settlements up in WorldCore each time, so nothing here can be out of date. Main thread only. */
public final class WorldCoreSettlements implements Settlements {

    private final WorldCore core;

    WorldCoreSettlements(WorldCore core) {
        this.core = core;
    }

    @Override
    public List<Settlement> all() {
        return core.settlements().stream().map(WorldCoreSettlements::settlement).toList();
    }

    @Override
    public Optional<Settlement> byId(String id) {
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        return core.region(uuid).filter(region -> WorldCore.SETTLEMENT.equals(region.type()))
                .map(WorldCoreSettlements::settlement);
    }

    /** The settlement at a location, if there is one. */
    public Optional<Settlement> at(Location location) {
        if (location.getWorld() == null) {
            return Optional.empty();
        }
        return core.settlement(location.getWorld().getUID(), location.getBlockX(), location.getBlockY(),
                location.getBlockZ()).map(WorldCoreSettlements::settlement);
    }

    private static Settlement settlement(Region region) {
        return new Settlement(region.id().toString(), region.name(), Region.OWNER_WORLDCORE.equals(region.owner()));
    }
}
