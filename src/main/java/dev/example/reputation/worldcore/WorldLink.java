package dev.example.reputation.worldcore;

import net.kyori.adventure.text.format.NamedTextColor;
import java.util.List;
import dev.example.reputation.domain.StandingTier;
import dev.example.worldcore.api.ApiVersion;
import dev.example.worldcore.api.Attackers;
import dev.example.worldcore.api.BackupPart;
import dev.example.worldcore.api.FailureLog;
import dev.example.worldcore.api.Key;
import dev.example.worldcore.api.Namespace;
import dev.example.worldcore.api.Notice;
import dev.example.worldcore.api.WorldCore;
import dev.example.worldcore.api.actionbar.ActionBar;
import dev.example.worldcore.api.event.PlayerRegionChangeEvent;
import dev.example.worldcore.api.event.SettlementChangeEvent;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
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
public final class WorldLink implements Listener {

    private static final String NAMESPACE = "reputation";
    private static final Key SCORE = new Key(NAMESPACE, "score");
    private static final Key STANDING = new Key(NAMESPACE, "standing");

    private final WorldCore core;
    private final FailureLog failures;
    private final SettlementHost host;
    private final WorldCoreSettlements settlements;
    private final StandingHistory history;
    private boolean claimScheduled;

    private WorldLink(WorldCore core, Namespace namespace, SettlementHost host) {
        this.core = core;
        this.failures = new FailureLog(host.logger());
        this.host = host;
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
        WorldLink link = new WorldLink(service, namespace, host);
        plugin.getServer().getPluginManager().registerEvents(link, plugin);
        link.failures.run("register the entry line",
                () -> namespace.registerFragment(STANDING, new StandingView(host, link.failures)));
        return link;
    }

    /** Shows a player the summary of their score changes. */
    public void showScores(Player player, Component text) {
        failures.run("show the score summary", () -> core.actionBar().show(SCORE, player.getUniqueId(), text, ActionBar.LOW));
    }

    /** The settlements WorldCore has now. */
    public WorldCoreSettlements settlements() {
        return settlements;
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

    /** Who is behind damage, a kill or an explosion. */
    public Attackers attackers() {
        return core.attackers();
    }

    /** The name a player last joined with, or their id if it is not known. */
    public String nameOf(UUID player) {
        return core.playerName(player).orElseGet(player::toString);
    }

    /** Finds a player who has joined this server, ignoring case. */
    public Optional<UUID> playerId(String name) {
        return core.playerId(name);
    }

    /** Adds the plugin's database to WorldCore's backups. */
    public void includeInBackup(Plugin plugin, BackupPart part) {
        core.includeInBackup(plugin, part);
    }

    /** Tells players something; WorldCore decides who sees it. */
    public void publish(Notice notice) {
        failures.run("publish a notice", () -> core.publish(notice));
    }

    public void updateSidebar(UUID player, List<Component> lines) {
        failures.run("update the sidebar", () -> {
            if (lines.isEmpty()) {
                core.sidebar().clearSection(STANDING, player);
            } else {
                core.sidebar().setSection(STANDING, player, Component.text("Reputation", NamedTextColor.GOLD), lines);
            }
        });
    }
}
