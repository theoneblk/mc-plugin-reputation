package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.ContainerTransfer;
import dev.example.reputation.domain.LedgerChange;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.TheftCapturePolicy;
import dev.example.reputation.service.ContainerViewing;
import dev.example.worldcore.api.Containers;

import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.HumanEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.FurnaceInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BundleMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Captures taking items out of a protected container inside a settlement's
 * region. Adds up what each click moves and judges the result once, when the
 * container closes (which also happens on death, disconnect, or the container
 * being destroyed), so one viewing is at most one theft.
 */
public final class ContainerTheftListener implements Listener {

    private final ReputationPlugin plugin;
    private final Map<UUID, ContainerViewing<ItemStack>> viewings = new HashMap<>();

    public ContainerTheftListener(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        viewings.remove(event.getPlayer().getUniqueId());
        // Null for menus other plugins create, which are not containers in the world.
        Location at = event.getInventory().getLocation();
        if (at == null || at.getWorld() == null || !TheftCapturePolicy.watchesContainers(
                plugin.settings().eventCapture().theft()) || !(at.getBlock().getState(false) instanceof Container)) {
            return;
        }
        Optional<Settlement> settlement = plugin.locator().at(at);
        UUID player = event.getPlayer().getUniqueId();
        List<Block> blocks = Containers.blocksOf(event.getInventory(), at.getBlock());
        settlement.filter(s -> blocks.stream()
                        .anyMatch(block -> plugin.containers().isProtectedFrom(player, block, s)))
                .ifPresent(s -> viewings.put(player, new ContainerViewing<>(s.id(),
                        blocks.stream().map(plugin.containers()::playerOwner).flatMap(Optional::stream)
                                .collect(Collectors.toSet()),
                        Amends.count(event.getInventory().getContents()))));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        ContainerViewing<ItemStack> viewing = viewings.get(event.getWhoClicked().getUniqueId());
        if (viewing == null || event.getClickedInventory() == null) {
            return;
        }
        Inventory container = event.getView().getTopInventory();
        HumanEntity player = event.getWhoClicked();
        ItemStack slot = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        InventoryAction action = event.getAction();

        if (action == InventoryAction.COLLECT_TO_CURSOR) {
            if (present(cursor)) {
                viewing.taken(cursor.asOne(), ContainerTransfer.collectedFromContainer(cursor.getAmount(),
                        cursor.getMaxStackSize(), matching(container.getContents(), cursor),
                        matching(player.getInventory().getStorageContents(), cursor)));
            }
            return;
        }
        if (!container.equals(event.getClickedInventory())) {
            if (action == InventoryAction.MOVE_TO_OTHER_INVENTORY && present(slot) && accepts(container, slot)) {
                viewing.deposited(slot.asOne(), Math.min(slot.getAmount(), room(container.getContents(), slot)));
            }
            return;
        }
        if (action.name().contains("BUNDLE")) {
            viewing.markEstimated();
        }
        if (action == InventoryAction.PICKUP_FROM_BUNDLE) {
            ItemStack inside = firstInBundle(slot);
            if (inside != null) {
                viewing.taken(inside.asOne(), inside.getAmount());
            }
            return;
        }
        if (action == InventoryAction.PLACE_FROM_BUNDLE) {
            ItemStack inside = firstInBundle(cursor);
            if (inside != null) {
                viewing.deposited(inside.asOne(), inside.getAmount());
            }
            return;
        }

        ItemStack other = switch (event.getClick()) {
            case NUMBER_KEY -> player.getInventory().getItem(event.getHotbarButton());
            case SWAP_OFFHAND -> player.getInventory().getItemInOffHand();
            default -> cursor;
        };
        ContainerTransfer transfer = ContainerTransfer.ofContainerClick(action.name(), amount(slot),
                present(slot) ? slot.getMaxStackSize() : 0, amount(other),
                present(other) ? other.getMaxStackSize() : 0,
                present(slot) ? room(player.getInventory().getStorageContents(), slot) : 0);
        if (present(slot)) {
            viewing.taken(slot.asOne(), transfer.taken());
        }
        if (present(other)) {
            viewing.deposited(other.asOne(), transfer.deposited());
        }
    }

    /** Dragging only ever spreads the cursor's items, so it can only be a deposit. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        ContainerViewing<ItemStack> viewing = viewings.get(event.getWhoClicked().getUniqueId());
        if (viewing == null) {
            return;
        }
        int containerSize = event.getView().getTopInventory().getSize();
        event.getNewItems().forEach((rawSlot, after) -> {
            if (rawSlot < containerSize && present(after)) {
                viewing.deposited(after.asOne(), after.getAmount() - amount(event.getView().getItem(rawSlot)));
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        UUID player = event.getPlayer().getUniqueId();
        ContainerViewing<ItemStack> viewing = viewings.remove(player);
        if (viewing == null) {
            return;
        }
        if (!viewing.isEstimated()) {
            plugin.amends().itemsAdded(player, viewing.settlementId(),
                    viewing.added(Amends.count(event.getInventory().getContents())));
        }
        if (viewing.isTheft()) {
            List<LedgerChange> cost = CaptureApplier.apply(plugin.service(),
                    TheftCapturePolicy.onContainerRobbed(player, viewing.settlementId(), viewing.owners(),
                            plugin.settings().eventCapture().theft()), plugin.getLogger());
            if (!viewing.isEstimated()) {
                plugin.amends().itemsStolen(player, viewing.settlementId(), viewing.stolen(), cost);
            }
        }
    }

    /** Whether a shift-click can move the item in. A furnace leaves what it can't use with the player. */
    private static boolean accepts(Inventory container, ItemStack item) {
        return !(container instanceof FurnaceInventory furnace) || furnace.canSmelt(item) || furnace.isFuel(item);
    }

    private static boolean present(ItemStack item) {
        return item != null && !item.isEmpty();
    }

    private static int amount(ItemStack item) {
        return present(item) ? item.getAmount() : 0;
    }

    private static ItemStack firstInBundle(ItemStack bundle) {
        return present(bundle) && bundle.getItemMeta() instanceof BundleMeta meta && !meta.getItems().isEmpty()
                ? meta.getItems().getFirst() : null;
    }

    private static List<Integer> matching(ItemStack[] contents, ItemStack item) {
        List<Integer> amounts = new ArrayList<>();
        for (ItemStack stack : contents) {
            if (present(stack) && stack.isSimilar(item)) {
                amounts.add(stack.getAmount());
            }
        }
        return amounts;
    }

    private static int room(ItemStack[] contents, ItemStack item) {
        int empty = 0;
        for (ItemStack stack : contents) {
            if (!present(stack)) {
                empty++;
            }
        }
        return ContainerTransfer.room(matching(contents, item), empty, item.getMaxStackSize());
    }
}
