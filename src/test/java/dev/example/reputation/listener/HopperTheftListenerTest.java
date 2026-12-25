package dev.example.reputation.listener;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.service.ReputationService;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.Inventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class HopperTheftListenerTest {

    private final UUID thief = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    private final ReputationPlugin plugin = mock(ReputationPlugin.class, RETURNS_DEEP_STUBS);
    private final ReputationService service = mock(ReputationService.class);
    private final ContainerOwners containers = mock(ContainerOwners.class);
    private final Block chest = mock(Block.class);
    private BlockPlaceEvent event;

    @BeforeEach
    void setUp() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(thief);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        Chest state = mock(Chest.class);
        when(chest.getState(false)).thenReturn(state);
        Inventory inventory = mock(Inventory.class);
        when(state.getInventory()).thenReturn(inventory);
        Block hopper = mock(Block.class);
        when(hopper.getType()).thenReturn(Material.HOPPER);
        when(hopper.getRelative(BlockFace.UP)).thenReturn(chest);
        event = new BlockPlaceEvent(hopper, null, null, null, player, true, null);

        when(plugin.service()).thenReturn(service);
        when(plugin.containers()).thenReturn(containers);
        when(plugin.settings().eventCapture().theft()).thenReturn(
                new EventCaptureSettings.Theft(true, 5, -3, Set.of(), true));
        when(plugin.locator().at(any())).thenReturn(Optional.of(new Settlement("ashford", "Ashford", true)));
    }

    private void place(UUID chestOwner) {
        when(containers.playerOwner(chest)).thenReturn(Optional.ofNullable(chestOwner));
        when(containers.isProtectedFrom(eq(thief), eq(chest), any())).thenReturn(!thief.equals(chestOwner));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            new HopperTheftListener(plugin).onPlace(event);
        }
        assertFalse(event.isCancelled());
    }

    private void verifyPenalties(int count) {
        verify(service, times(count)).adjust(any(), any(), anyString(), anyInt(), anyString(), anyLong());
    }

    @Test
    void drainingYourOwnChestIsNotTheft() {
        place(thief);

        verifyPenalties(0);
    }

    @Test
    void drainingAVillagesChestIsTheft() {
        place(null);

        ReputationTarget village = ReputationTarget.settlement("ashford");
        verify(service).adjust(eq(thief), eq(village), eq("hostility"), eq(5), anyString(), anyLong());
        verify(service).adjust(eq(thief), eq(village), eq("trust"), eq(-3), anyString(), anyLong());
        verifyPenalties(2);
    }

    @Test
    void drainingAPlayersChestIsTheftFromThemToo() {
        place(owner);

        verify(service).adjust(eq(thief), eq(ReputationTarget.player(owner)), eq("hostility"), eq(5), anyString(),
                anyLong());
        verifyPenalties(3);
    }
}
