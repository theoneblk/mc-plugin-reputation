package dev.example.reputation.worldcore;

import net.kyori.adventure.text.format.NamedTextColor;
import java.util.List;
import dev.example.reputation.domain.StandingTier;
import dev.example.worldcore.api.ApiVersion;
import dev.example.worldcore.api.Containers;
import dev.example.worldcore.api.Economy;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.Namespace;
import dev.example.worldcore.api.PluginLink;
import dev.example.worldcore.api.WorldCore;
import dev.example.worldcore.api.actionbar.ActionBar;
import dev.example.worldcore.api.event.PlayerRegionChangeEvent;
import dev.example.worldcore.api.event.SettlementChangeEvent;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

/**
 * The plugin's link to WorldCore, which {@code depend} in plugin.yml enables first. Shows the score summary
 * through WorldCore's shared action bar, and looks up WorldCore's settlements and player names. Every
 * method may be called from the main thread only.
 *
 * <p>A WorldCore failure is logged once for each kind and then swallowed, so it never stops a score change.
 */
public final class WorldLink extends PluginLink implements Listener {

    private static final String NAMESPACE = "reputation";
    /** A region tag, set by administrators. */
    private static final Key LAWLESS = new Key(NAMESPACE, "lawless");
    private static final Key SCORE = new Key(NAMESPACE, "score");
    private static final Key STANDING = new Key(NAMESPACE, "standing");

    private final SettlementHost host;
    private final Namespace namespace;
    private final WorldCoreSettlements settlements;
    private final StandingHistory history;
    private boolean claimScheduled;

    private WorldLink(Plugin plugin, WorldCore core, Namespace namespace, SettlementHost host) {
        super(plugin, core);
        this.host = host;
        this.namespace = namespace;
        this.settlements = new WorldCoreSettlements(core);
        this.history = new StandingHistory(core, namespace, host, failures);
    }

    /**
     * Connects to WorldCore, which {@code depend} in plugin.yml enables first, claims the namespace and
     * registers this link's listeners.
     *
     * @param plugin this plugin
     * @param host the plugin's side: players, ticks and standings
     * @return the link
     * @throws IllegalStateException if WorldCore did not start, its API version is incompatible, or it will
     *     not give this plugin the namespace
     */
    public static WorldLink connect(Plugin plugin, SettlementHost host) {
        WorldCore service = WorldCore.connect(plugin, ApiVersion.CURRENT);
        Namespace namespace = service.claim(plugin);
        WorldLink link = new WorldLink(plugin, service, namespace, host);
        plugin.getServer().getPluginManager().registerEvents(link, plugin);
        link.failures.run("register the entry line",
                () -> namespace.registerFragment(STANDING, new StandingView(host, link.failures)));
        return link;
    }

    /** Shows a player the summary of their score changes. */
    public void showScores(Player player, Component text) {
        showMessage(SCORE, player, text, ActionBar.LOW);
    }

    /** The settlements WorldCore has now. */
    public WorldCoreSettlements settlements() {
        return settlements;
    }

    /** Whether fighting and theft here change no scores, because the base region or an overlay has the tag. */
    public boolean isLawless(Location location) {
        return failures.get("read the region tags", () -> core.hasTag(location, LAWLESS), false);
    }

    /** Records a standing tier change in WorldCore's history, if the player is online. */
    public void tierChanged(UUID player, String settlementId, StandingTier before, StandingTier after) {
        history.tierChanged(player, settlementId, before, after);
    }

    /** Records that a player has just become Wanted, at their location, if they are online. */
    public void wanted(UUID player) {
        history.wanted(player);
    }

    /** Stops the link and releases its listeners. */
    public void close() {
        HandlerList.unregisterAll(this);
    }

    /**
     * Gives the player the first-visit rule one tick later, at their location then, so that a teleport
     * has finished and a player who left again or went offline gets nothing.
     */
    @EventHandler
    public void onRegionChange(PlayerRegionChangeEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        failures.run("schedule the rules for an arrival", () -> host.runNextTick(
                () -> failures.run("apply the rules for an arrival", () -> host.playerArrived(player))));
    }

    /** A new or resized settlement may stand around villagers that have no home yet. */
    @EventHandler
    public void onSettlementChange(SettlementChangeEvent event) {
        if (event.getAfter().isEmpty() || claimScheduled) {
            return;
        }
        claimScheduled = true; // one search for all the changes of a tick
        host.runNextTick(() -> {
            claimScheduled = false;
            host.claimResidents();
        });
    }

    /** Asks WorldCore to remember which of these blocks players place. */
    public void rememberPlaced(Predicate<Block> blocks) {
        failures.run("remember placed blocks", () -> namespace.rememberPlaced(blocks));
    }

    /** Whether a player is known to have placed the block. Also true if WorldCore failed, so nobody is blamed. */
    public boolean isPlaced(Block block) {
        return failures.get("look for placed blocks", () -> core.placedBlocks().isPlaced(block), true);
    }

    /** Whom containers belong to. */
    public Containers containers() {
        return core.containers();
    }

    /** The server's economy, if there is one right now. */
    public Optional<Economy> economy() {
        return failures.get("find the economy", () -> core.economy(plugin), Optional.empty());
    }

    /** Shows the plugin's lines, or nothing if there are none. */
    public void updateSidebar(UUID player, List<Component> lines) {
        showSection(STANDING, player, Component.text("Reputation", NamedTextColor.GOLD), lines);
    }
}
