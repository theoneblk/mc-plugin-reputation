package dev.example.reputation.domain;

import java.util.List;

/**
 * How many items one inventory click moves out of and into the open
 * container. Click actions are named as in Bukkit's {@code InventoryAction},
 * passed as strings so this stays Bukkit-free and unit-testable.
 *
 * @param taken     items of the clicked slot's kind that left the container
 * @param deposited items of the other stack's kind (cursor or hotbar) that entered it
 */
public record ContainerTransfer(int taken, int deposited) {

    public static final ContainerTransfer NONE = new ContainerTransfer(0, 0);

    /**
     * A click on a slot of the container itself.
     *
     * @param slot     amount in the clicked slot
     * @param slotMax  maximum stack size of the clicked item
     * @param other    amount on the cursor, or in the hotbar/offhand slot for a key swap
     * @param otherMax maximum stack size of that other item
     * @param room     how many of the clicked item fit in the player's inventory
     */
    public static ContainerTransfer ofContainerClick(String action, int slot, int slotMax, int other,
            int otherMax, int room) {
        return switch (action) {
            case "PICKUP_ALL", "PICKUP_ALL_INTO_BUNDLE", "DROP_ALL_SLOT" -> new ContainerTransfer(slot, 0);
            case "PICKUP_HALF" -> new ContainerTransfer((slot + 1) / 2, 0);
            case "PICKUP_SOME" -> new ContainerTransfer(Math.min(slot, Math.max(0, slotMax - other)), 0);
            // How much fits in a bundle isn't known here; one item is enough to notice it.
            case "PICKUP_ONE", "DROP_ONE_SLOT", "PICKUP_SOME_INTO_BUNDLE" -> new ContainerTransfer(Math.min(1, slot), 0);
            case "MOVE_TO_OTHER_INVENTORY" -> new ContainerTransfer(Math.min(slot, room), 0);
            case "SWAP_WITH_CURSOR", "HOTBAR_SWAP", "HOTBAR_MOVE_AND_READD" -> new ContainerTransfer(slot, other);
            case "PLACE_ALL", "PLACE_ALL_INTO_BUNDLE", "PLACE_SOME_INTO_BUNDLE" -> new ContainerTransfer(0, other);
            case "PLACE_SOME" -> new ContainerTransfer(0, Math.min(other, Math.max(0, otherMax - slot)));
            case "PLACE_ONE" -> new ContainerTransfer(0, Math.min(1, other));
            default -> NONE;
        };
    }

    /** How many items fit, given the amounts of matching stacks and the number of empty slots. */
    public static int room(List<Integer> matchingStacks, int emptySlots, int maxStack) {
        int room = emptySlots * maxStack;
        for (int amount : matchingStacks) {
            room += Math.max(0, maxStack - amount);
        }
        return room;
    }

    /**
     * Items a double-click gathers from the container. Vanilla empties partial
     * stacks first, then full ones, each time container slots before the player's.
     */
    public static int collectedFromContainer(int cursor, int maxStack, List<Integer> containerStacks,
            List<Integer> playerStacks) {
        int need = Math.max(0, maxStack - cursor);
        int fromPartial = Math.min(need, sum(containerStacks, maxStack, false));
        need -= fromPartial;
        need -= Math.min(need, sum(playerStacks, maxStack, false));
        return fromPartial + Math.min(need, sum(containerStacks, maxStack, true));
    }

    private static int sum(List<Integer> stacks, int maxStack, boolean full) {
        return stacks.stream().filter(amount -> (amount >= maxStack) == full).mapToInt(Integer::intValue).sum();
    }
}
