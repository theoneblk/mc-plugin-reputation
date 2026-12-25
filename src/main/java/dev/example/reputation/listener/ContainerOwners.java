package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.Settlement;
import dev.example.worldcore.api.ContainerOwner;

import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;

import java.util.Optional;
import java.util.UUID;

/**
 * What settlements make of the container owners that WorldCore knows. The place a container can belong to is
 * the settlement around it.
 */
public final class ContainerOwners implements Listener {

    private final ReputationPlugin plugin;

    public ContainerOwners(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    /** Players own what they place, unless it replaces a container they destroyed. WorldCore noted them already. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!Exemptions.isExempt(event.getPlayer())) {
            plugin.amends().containerPlaced(event.getPlayer(), event.getBlockPlaced())
                    .ifPresent(replaced -> setOwner(event.getBlockPlaced(), replaced.owner()));
        }
    }

    /** @param player the new owner, or null for the settlement */
    public void setOwner(Block block, UUID player) {
        plugin.worldLink().containers().setOwner(block,
                player == null ? ContainerOwner.PLACE : ContainerOwner.player(player));
    }

    /** Whether the settlement minds this player taking the block or what is in it. */
    public boolean isProtectedFrom(UUID player, Block block, Settlement settlement) {
        if (plugin.worldLink().isLawless(block.getLocation())) {
            return false;
        }
        // Nobody knows who placed unmarked blocks in a discovered village: they may be a resident's own.
        boolean unmarked = !settlement.discovered();
        if (!(block.getState(false) instanceof Container)) {
            return unmarked;
        }
        return plugin.worldLink().containers().owner(block).map(owner -> !owner.is(player)).orElse(unmarked);
    }

    /** The player a container belongs to; empty for the settlement's, and if nobody knows. */
    public Optional<UUID> playerOwner(Block block) {
        return plugin.worldLink().containers().owner(block).flatMap(ContainerOwner::player);
    }
}
