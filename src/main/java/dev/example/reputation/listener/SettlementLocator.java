package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.Settlement;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Villager;
import org.bukkit.persistence.PersistentDataType;

import java.util.Optional;

/** Finds the settlement a place or villager belongs to. */
public final class SettlementLocator {

    private final ReputationPlugin plugin;
    private final NamespacedKey homeKey;

    public SettlementLocator(ReputationPlugin plugin) {
        this.plugin = plugin;
        this.homeKey = new NamespacedKey(plugin, "home-settlement");
    }

    public Optional<Settlement> at(Location location) {
        return plugin.worldLink().settlements().at(location);
    }

    /**
     * The settlement a villager or iron golem belongs to. The first one it is
     * seen in is stored on it, so moving it away changes nothing. Anything
     * else belongs to wherever it is.
     */
    public Optional<Settlement> homeOf(Entity resident) {
        if (!canHaveHome(resident)) {
            return at(resident.getLocation());
        }
        String stored = resident.getPersistentDataContainer().get(homeKey, PersistentDataType.STRING);
        Optional<Settlement> home = stored == null ? Optional.empty() : plugin.service().settlements().byId(stored);
        if (home.isPresent()) {
            return home;
        }
        Optional<Settlement> here = at(resident.getLocation());
        here.ifPresent(s -> resident.getPersistentDataContainer().set(homeKey, PersistentDataType.STRING, s.id()));
        return here;
    }

    /** Gives every loaded villager and golem standing in a settlement its home, e.g. after regions changed. */
    public void claimLoadedResidents() {
        for (World world : plugin.getServer().getWorlds()) {
            world.getEntitiesByClass(Villager.class).forEach(this::claim);
            world.getEntitiesByClass(IronGolem.class).forEach(this::claim);
        }
    }

    void claim(Entity entity) {
        if (canHaveHome(entity)) {
            homeOf(entity);
        }
    }

    private static boolean canHaveHome(Entity entity) {
        return entity instanceof Villager || (entity instanceof IronGolem golem && !golem.isPlayerCreated());
    }
}
