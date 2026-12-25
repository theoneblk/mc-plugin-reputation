package dev.example.reputation.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.bukkit.event.inventory.InventoryAction;
import org.junit.jupiter.api.Test;

class ContainerTransferTest {

    @Test
    void pickingUpAndDroppingTakes() {
        assertEquals(taken(10), click("PICKUP_ALL", 10, 0, 99));
        assertEquals(taken(6), click("PICKUP_HALF", 11, 0, 99));
        assertEquals(taken(1), click("PICKUP_ONE", 10, 0, 99));
        assertEquals(taken(4), click("PICKUP_SOME", 10, 60, 99));
        assertEquals(taken(10), click("DROP_ALL_SLOT", 10, 0, 0));
        assertEquals(taken(1), click("DROP_ONE_SLOT", 10, 0, 0));
    }

    @Test
    void shiftClickTakesOnlyWhatFits() {
        assertEquals(taken(10), click("MOVE_TO_OTHER_INVENTORY", 10, 0, 99));
        assertEquals(taken(3), click("MOVE_TO_OTHER_INVENTORY", 10, 0, 3));
        assertEquals(taken(0), click("MOVE_TO_OTHER_INVENTORY", 10, 0, 0));
    }

    @Test
    void swapsTakeOneStackAndDepositTheOther() {
        assertEquals(new ContainerTransfer(10, 7), click("SWAP_WITH_CURSOR", 10, 7, 99));
        assertEquals(new ContainerTransfer(10, 7), click("HOTBAR_SWAP", 10, 7, 99));
        assertEquals(new ContainerTransfer(10, 0), click("HOTBAR_SWAP", 10, 0, 99));
    }

    @Test
    void placingDeposits() {
        assertEquals(new ContainerTransfer(0, 7), click("PLACE_ALL", 0, 7, 99));
        assertEquals(new ContainerTransfer(0, 1), click("PLACE_ONE", 5, 7, 99));
        assertEquals(new ContainerTransfer(0, 4), click("PLACE_SOME", 60, 7, 99));
    }

    @Test
    void everyServerActionThatMovesItemsIsHandled() {
        // Handled elsewhere, or never touching the container's contents.
        Set<String> notHere = Set.of("NOTHING", "UNKNOWN", "CLONE_STACK", "DROP_ALL_CURSOR", "DROP_ONE_CURSOR",
                "COLLECT_TO_CURSOR", "PICKUP_FROM_BUNDLE", "PLACE_FROM_BUNDLE");
        Arrays.stream(InventoryAction.values()).map(Enum::name).filter(name -> !notHere.contains(name))
                .forEach(name -> assertTrue(!click(name, 5, 5, 99).equals(ContainerTransfer.NONE), name));
    }

    @Test
    void roomCountsEmptySlotsAndPartialStacks() {
        assertEquals(64 + 4, ContainerTransfer.room(List.of(60, 64), 1, 64));
        assertEquals(0, ContainerTransfer.room(List.of(), 0, 64));
    }

    @Test
    void doubleClickGathersPartialStacksBeforeFullOnes() {
        // Needs 54: 20 partial from the chest, 30 partial from the player, then 4 off a full chest stack.
        assertEquals(24, ContainerTransfer.collectedFromContainer(10, 64, List.of(20, 64), List.of(30)));
        // Satisfied by the player's own partial stack: nothing leaves the chest.
        assertEquals(0, ContainerTransfer.collectedFromContainer(40, 64, List.of(64), List.of(30)));
    }

    private static ContainerTransfer taken(int amount) {
        return new ContainerTransfer(amount, 0);
    }

    private static ContainerTransfer click(String action, int slot, int other, int room) {
        return ContainerTransfer.ofContainerClick(action, slot, 64, other, 64, room);
    }
}
