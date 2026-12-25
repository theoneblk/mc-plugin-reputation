package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.TheftCapturePolicy;
import dev.example.worldcore.api.Containers;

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
 * Treats draining a settlement's containers, or other players' there, with a hopper underneath as
 * theft, also through a chest of the thief's own joined to one.
 */
public final class HopperTheftListener implements Listener {

    private final ReputationPlugin plugin;

    public HopperTheftListener(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    /** Judged once, when the hopper starts draining, as nobody is there for each item it takes. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        EventCaptureSettings.Theft settings = plugin.settings().eventCapture().theft();
        if (!TheftCapturePolicy.watchesContainers(settings)) {
            return;
        }
        Player player = event.getPlayer();
        List<Block> drained = drainedBy(event.getBlockPlaced());
        drained.stream().map(block -> guardian(player, block)).flatMap(Optional::stream).findFirst()
                .ifPresent(s -> CaptureApplier.apply(plugin.service(),
                        TheftCapturePolicy.onContainerRobbed(player.getUniqueId(), s.id(),
                                drained.stream().map(plugin.containers()::playerOwner).flatMap(Optional::stream)
                                        .toList(), settings), plugin.getLogger()));
    }

    /** The containers that a hopper drains because this block was placed. */
    private List<Block> drainedBy(Block placed) {
        if (placed.getType() == Material.HOPPER) {
            Block above = placed.getRelative(BlockFace.UP);
            return above.getState(false) instanceof Container container
                    ? Containers.blocksOf(container.getInventory(), above) : List.of();
        }
        if (placed.getRelative(BlockFace.DOWN).getType() == Material.HOPPER) {
            Block joined = joinedChest(placed); // not one inventory yet while the event runs
            return joined == null ? List.of() : List.of(joined);
        }
        return List.of();
    }

    /** The settlement that minds this player draining this container, if any. */
    private Optional<Settlement> guardian(Player player, Block container) {
        return plugin.locator().at(container.getLocation())
                .filter(s -> plugin.containers().isProtectedFrom(player.getUniqueId(), container, s));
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
