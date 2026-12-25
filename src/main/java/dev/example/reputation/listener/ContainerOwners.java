package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.Settlement;

import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.loot.Lootable;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Remembers, on the container itself, whether it belongs to a player or to
 * the settlement around it. Players own what they place, unless it replaces
 * one of the settlement's they destroyed; chests the world
 * generated with loot belong to the settlement.
 */
public final class ContainerOwners implements Listener {

    private static final String SETTLEMENT = "settlement";

    private final ReputationPlugin plugin;
    private final NamespacedKey ownerKey;

    public ContainerOwners(ReputationPlugin plugin) {
        this.plugin = plugin;
        this.ownerKey = new NamespacedKey(plugin, "container-owner");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!Exemptions.isExempt(event.getPlayer())) {
            boolean replacement = plugin.amends().containerPlaced(event.getPlayer(), event.getBlockPlaced());
            setOwner(event.getBlockPlaced(), replacement ? null : event.getPlayer().getUniqueId());
        }
    }

    /** Opening a generated chest fills it and forgets it was generated, so note that down just before. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block != null && event.getAction().isRightClick() && event.useInteractedBlock() != Event.Result.DENY
                && block.getState(false) instanceof Container container && hasUnopenedLoot(container)) {
            for (Block half : blocksOf(container.getInventory(), block)) {
                if (half.getState(false) instanceof Container part && hasUnopenedLoot(part)) {
                    store(part, SETTLEMENT); // live state; filling the chest right after saves it
                }
            }
        }
    }

    /** @param player the new owner, or null for the settlement. @return whether the block is a container */
    public boolean setOwner(Block block, UUID player) {
        if (!(block.getState() instanceof Container container)) {
            return false;
        }
        store(container, player == null ? SETTLEMENT : player.toString());
        return container.update(); // also makes sure the chunk gets saved
    }

    /** Both halves of a double chest, or just the block. */
    public List<Block> blocksOf(Inventory inventory, Block block) {
        if (inventory.getHolder(false) instanceof DoubleChest chest) {
            return Stream.of(chest.getLeftSide(false), chest.getRightSide(false))
                    .filter(Container.class::isInstance)
                    .map(half -> ((Container) (InventoryHolder) half).getBlock())
                    .toList();
        }
        return List.of(block);
    }

    /** Whether the settlement minds this player taking the block or what is in it. */
    public boolean isProtectedFrom(UUID player, Block block, Settlement settlement) {
        // Nobody knows who placed unmarked blocks in a discovered village: they may be a resident's own.
        boolean unmarked = !settlement.discovered();
        if (!(block.getState(false) instanceof Container container)) {
            return unmarked;
        }
        if (hasUnopenedLoot(container)) {
            return true;
        }
        String owner = container.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
        if (owner == null) {
            return unmarked;
        }
        return owner.equals(SETTLEMENT) || (!owner.equals(player.toString())
                && plugin.settings().eventCapture().theft().playerContainers());
    }

    private void store(Container container, String owner) {
        container.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, owner);
    }

    private static boolean hasUnopenedLoot(Container container) {
        return container instanceof Lootable lootable && lootable.getLootTable() != null;
    }
}
