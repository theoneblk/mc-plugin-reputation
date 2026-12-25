package dev.example.reputation.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.worldcore.WorldLink;
import dev.example.worldcore.api.ContainerOwner;
import dev.example.worldcore.testing.FakeContainers;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ContainerOwnersTest {

    private static final Settlement VILLAGE = new Settlement("id", "Ashford", true);
    private static final Settlement FOUNDED = new Settlement("id2", "Dunmore", false);

    private final UUID steve = UUID.randomUUID();
    private final UUID alex = UUID.randomUUID();
    private final FakeContainers containers = new FakeContainers();
    private final WorldLink link = mock(WorldLink.class);
    private final ReputationPlugin plugin = mock(ReputationPlugin.class);
    private final ContainerOwners owners = new ContainerOwners(plugin);

    @BeforeEach
    void setUp() {
        when(plugin.worldLink()).thenReturn(link);
        when(link.containers()).thenReturn(containers);
    }

    private Block chestOf(ContainerOwner owner) {
        Block block = mock(Block.class);
        Chest chest = mock(Chest.class);
        when(block.getState(false)).thenReturn(chest);
        if (owner != null) {
            containers.setOwner(block, owner);
        }
        return block;
    }

    @Test
    void nothingIsProtectedInALawlessPlace() {
        Block chest = chestOf(ContainerOwner.PLACE);
        assertTrue(owners.isProtectedFrom(alex, chest, VILLAGE));

        when(link.isLawless(any())).thenReturn(true);
        assertFalse(owners.isProtectedFrom(alex, chest, VILLAGE));
    }

    @Test
    void aVillageMindsTakingFromAnotherPlayersChestButNotFromYourOwn() {
        Block chest = chestOf(ContainerOwner.player(steve));

        assertFalse(owners.isProtectedFrom(steve, chest, VILLAGE));
        assertTrue(owners.isProtectedFrom(alex, chest, VILLAGE));
    }

    @Test
    void onlyAPlayersContainerHasAPlayerOwner() {
        assertEquals(Optional.of(steve), owners.playerOwner(chestOf(ContainerOwner.player(steve))));
        assertEquals(Optional.empty(), owners.playerOwner(chestOf(ContainerOwner.PLACE)));
        assertEquals(Optional.empty(), owners.playerOwner(chestOf(null)));
    }

    @Test
    void aReplacementGoesBackToWhoeverOwnedTheDestroyedOne() {
        Player thief = mock(Player.class);
        when(thief.getUniqueId()).thenReturn(alex);
        Amends amends = mock(Amends.class);
        when(plugin.amends()).thenReturn(amends);
        for (UUID owner : new UUID[] {steve, null}) {
            Block placed = chestOf(ContainerOwner.player(alex)); // as WorldCore has just noted
            BlockPlaceEvent event = mock(BlockPlaceEvent.class);
            when(event.getPlayer()).thenReturn(thief);
            when(event.getBlockPlaced()).thenReturn(placed);
            when(amends.containerPlaced(thief, placed)).thenReturn(Optional.empty());
            owners.onPlace(event);
            assertEquals(Optional.of(alex), owners.playerOwner(placed));

            when(amends.containerPlaced(thief, placed)).thenReturn(
                    Optional.of(new AmendsThings.Spot("world", 1, 2, 3, Material.CHEST, owner)));
            owners.onPlace(event);
            assertEquals(Optional.of(owner == null ? ContainerOwner.PLACE : ContainerOwner.player(owner)),
                    containers.owner(placed));
        }
    }

    @Test
    void aVillageMindsItsOwnChestsButNotThoseNobodyIsKnownToOwn() {
        assertTrue(owners.isProtectedFrom(alex, chestOf(ContainerOwner.PLACE), VILLAGE));
        assertFalse(owners.isProtectedFrom(alex, chestOf(null), VILLAGE));
        assertTrue(owners.isProtectedFrom(alex, chestOf(null), FOUNDED));
    }

    @Test
    void otherBlocksAreProtectedOnlyWhereSomeoneFoundedTheSettlement() {
        Block door = mock(Block.class);
        BlockState state = mock(BlockState.class);
        when(door.getState(false)).thenReturn(state);
        assertFalse(owners.isProtectedFrom(alex, door, VILLAGE));
        assertTrue(owners.isProtectedFrom(alex, door, FOUNDED));
    }
}
