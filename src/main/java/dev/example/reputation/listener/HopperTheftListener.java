package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.StandingTier;
import dev.example.reputation.domain.TheftCapturePolicy;
import dev.example.worldcore.api.Notice;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.type.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;

import java.util.List;
import java.util.Optional;

/**
 * Stops players a settlement doesn't trust from draining its containers with
 * a hopper underneath, also through a chest of their own joined to one.
 */
public final class HopperTheftListener implements Listener {

    private final ReputationPlugin plugin;

    public HopperTheftListener(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!plugin.settings().consequences().blockHoppers() || Exemptions.isExempt(event.getPlayer())) {
            return;
        }
        Block placed = event.getBlockPlaced();
        List<Block> drained;
        if (placed.getType() == Material.HOPPER) {
            Block above = placed.getRelative(BlockFace.UP);
            drained = above.getState(false) instanceof Container container
                    ? plugin.containers().blocksOf(container.getInventory(), above) : List.of();
        } else if (placed.getRelative(BlockFace.DOWN).getType() == Material.HOPPER) {
            Block joined = joinedChest(placed); // not one inventory yet while the event runs
            drained = joined == null ? List.of() : List.of(joined);
        } else {
            return;
        }
        drained.stream().map(block -> guardian(event.getPlayer(), block)).flatMap(Optional::stream).findFirst()
                .ifPresent(settlement -> {
                    event.setCancelled(true);
                    plugin.worldLink().publish(Notice.answer(event.getPlayer()).chat(Component.text(
                            "Only players " + settlement.displayName()
                                    + " trusts can put a hopper under its containers.", NamedTextColor.RED)));
                });
    }

    /** The settlement that doesn't let this player drain this container, if any. */
    private Optional<Settlement> guardian(Player player, Block container) {
        if (!TheftCapturePolicy.watchesContainer(container.getType().name(),
                plugin.settings().eventCapture().theft())) {
            return Optional.empty();
        }
        return plugin.locator().at(container.getLocation())
                .filter(s -> plugin.containers().isProtectedFrom(player.getUniqueId(), container, s)
                        && !plugin.service().tier(player.getUniqueId(), s.id(), System.currentTimeMillis())
                                .atLeast(StandingTier.TRUSTED));
    }

    /** The other half of a double chest, or null if the block isn't part of one. */
    static Block joinedChest(Block block) {
        if (!(block.getBlockData() instanceof Chest chest) || chest.getType() == Chest.Type.SINGLE) {
            return null;
        }
        // Left and right are the chest's own, looking the way it faces.
        BlockFace toItsRight = switch (chest.getFacing()) {
            case NORTH -> BlockFace.EAST;
            case EAST -> BlockFace.SOUTH;
            case SOUTH -> BlockFace.WEST;
            default -> BlockFace.NORTH;
        };
        return block.getRelative(chest.getType() == Chest.Type.LEFT ? toItsRight : toItsRight.getOppositeFace());
    }
}
