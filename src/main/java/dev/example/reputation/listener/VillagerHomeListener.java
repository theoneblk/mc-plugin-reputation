package dev.example.reputation.listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.event.world.EntitiesLoadEvent;

/** Records which settlement villagers and golems belong to before anyone can move them out of it. */
public final class VillagerHomeListener implements Listener {

    private final SettlementLocator locator;

    public VillagerHomeListener(SettlementLocator locator) {
        this.locator = locator;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLoad(EntitiesLoadEvent event) {
        event.getEntities().forEach(locator::claim);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        locator.claim(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEnterVehicle(VehicleEnterEvent event) {
        locator.claim(event.getEntered());
    }
}
