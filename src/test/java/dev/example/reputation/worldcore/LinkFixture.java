package dev.example.reputation.worldcore;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.example.worldcore.api.Box;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.Namespace;
import dev.example.worldcore.api.Region;
import dev.example.worldcore.api.WorldCore;
import dev.example.worldcore.testing.FakeWorldCore;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;

/** A fake WorldCore, and a host whose ticks and players the tests control. */
final class LinkFixture implements SettlementHost {

    final Logger logger = mock(Logger.class);
    final Plugin plugin = mock(Plugin.class);
    final UUID world = UUID.randomUUID();
    final FakeWorldCore core = new FakeWorldCore();
    final Namespace namespace;
    final Map<UUID, Location> locations = new HashMap<>();
    final List<UUID> arrivals = new ArrayList<>();
    final Map<String, Component> lines = new HashMap<>();
    final Deque<Runnable> ticks = new ArrayDeque<>();
    int residentClaims;

    LinkFixture() {
        when(plugin.getName()).thenReturn("Reputation");
        when(plugin.isEnabled()).thenReturn(true);
        when(plugin.getLogger()).thenReturn(logger);
        namespace = core.claim(plugin);
    }

    /** A settlement of 10 by 10 blocks, starting at x, that WorldCore has. */
    Region settlement(String name, String owner, int x) {
        return put(new Region(UUID.randomUUID(), world, true, name, WorldCore.SETTLEMENT, owner,
                new Box(x, 0, 0, x + 9, 10, 9), 0, 0L));
    }

    /** A base region, which is not a settlement. */
    Region base() {
        return put(new Region(UUID.randomUUID(), world, false, "Plains", new Key("worldcore", "wild"),
                Region.OWNER_WORLDCORE, new Box(0, 0, 0, 9, 10, 9), 0, 0L));
    }

    private Region put(Region region) {
        core.putRegion(region);
        return region;
    }

    Location at(int x, int y, int z) {
        World in = mock(World.class);
        when(in.getUID()).thenReturn(world);
        return new Location(in, x, y, z);
    }

    /** Connects a WorldLink the way the plugin does. */
    WorldLink connect(SettlementHost host) {
        Server server = mock(Server.class);
        ServicesManager services = mock(ServicesManager.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getServicesManager()).thenReturn(services);
        when(server.getPluginManager()).thenReturn(mock(PluginManager.class));
        when(services.load(WorldCore.class)).thenReturn(core);
        return WorldLink.connect(plugin, host);
    }

    void runTicks() {
        while (!ticks.isEmpty()) {
            ticks.poll().run();
        }
    }

    @Override
    public void runNextTick(Runnable task) {
        ticks.add(task);
    }

    @Override
    public Optional<Location> locationOf(UUID player) {
        return Optional.ofNullable(locations.get(player));
    }

    @Override
    public void playerArrived(UUID player) {
        arrivals.add(player);
    }

    @Override
    public Optional<Component> standingLine(UUID player, String settlementId) {
        return Optional.ofNullable(lines.get(settlementId));
    }

    @Override
    public void claimResidents() {
        residentClaims++;
    }

    @Override
    public Logger logger() {
        return logger;
    }
}
