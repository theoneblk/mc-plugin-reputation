package dev.example.reputation.listener;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.EventCaptureSettings;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.service.ReputationService;
import dev.example.reputation.worldcore.WorldLink;
import dev.example.worldcore.api.ContainerOwner;
import dev.example.worldcore.testing.FakeContainers;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Door;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class VillageDamageTest {

    private final UUID id = UUID.randomUUID();
    private final Player player = mock(Player.class);
    private final ReputationPlugin plugin = mock(ReputationPlugin.class, RETURNS_DEEP_STUBS);
    private final ReputationService service = mock(ReputationService.class);
    private final WorldLink link = mock(WorldLink.class);
    private final FakeContainers containers = new FakeContainers();
    private final VillageBuildings buildings = mock(VillageBuildings.class);
    private final VillageDamage damage = new VillageDamage(plugin, buildings);

    @BeforeEach
    void setUp() {
        when(player.getUniqueId()).thenReturn(id);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(plugin.service()).thenReturn(service);
        when(plugin.worldLink()).thenReturn(link);
        when(link.containers()).thenReturn(containers);
        when(plugin.settings().eventCapture().villageDamage()).thenReturn(
                new EventCaptureSettings.VillageDamage(true, 2, -1));
        when(buildings.contains(any())).thenReturn(true);
        settlement(true);
    }

    private void settlement(boolean discovered) {
        when(plugin.locator().at(any())).thenReturn(Optional.of(new Settlement("ashford", "Ashford", discovered)));
    }

    private static List<Block> blocks(int count) {
        List<Block> blocks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            blocks.add(mock(Block.class));
        }
        return blocks;
    }

    private void destroy(List<Block> blocks) {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            damage.destroyed(player, blocks);
        }
    }

    private void verifyCost(int hostility, int trust) {
        ReputationTarget village = ReputationTarget.settlement("ashford");
        verify(service).adjust(eq(id), eq(village), eq("hostility"), eq(hostility), anyString(), anyLong());
        verify(service).adjust(eq(id), eq(village), eq("trust"), eq(trust), anyString(), anyLong());
    }

    private void verifyNoCost() {
        verify(service, never()).adjust(any(), any(), anyString(), anyInt(), anyString(), anyLong());
    }

    @Test
    void breakingBlocksOneByOneAddsUp() {
        for (int i = 0; i < 4; i++) {
            destroy(blocks(1));
        }
        verifyNoCost();
        destroy(blocks(1));
        verifyCost(2, -1);
    }

    @Test
    void anExplosionCostsAsMuchAsItDestroys() {
        destroy(blocks(23));
        verifyCost(8, -4);
    }

    @Test
    void whatPlayersPlacedIsNotTheVillages() {
        when(link.isPlaced(any())).thenReturn(true);
        destroy(blocks(10));
        verifyNoCost();
    }

    @Test
    void onlyBuildingsOfDiscoveredVillagesCount() {
        settlement(false);
        destroy(blocks(10));
        settlement(true);
        when(buildings.contains(any())).thenReturn(false);
        destroy(blocks(10));
        verifyNoCost();
    }

    @Test
    void nothingCountsInALawlessPlaceOrForStaff() {
        when(link.isLawless(any())).thenReturn(true);
        destroy(blocks(10));
        when(link.isLawless(any())).thenReturn(false);
        when(player.getGameMode()).thenReturn(GameMode.CREATIVE);
        destroy(blocks(10));
        verifyNoCost();
    }

    @Test
    void containersWithAnOwnerAreLeftToTheft() {
        List<Block> chests = blocks(10);
        for (Block block : chests) {
            Chest chest = mock(Chest.class);
            when(block.getState(false)).thenReturn(chest);
            containers.setOwner(block, ContainerOwner.PLACE);
        }
        destroy(chests);
        verifyNoCost();
    }

    @Test
    void bothHalvesOfADoorAreOneBlock() {
        List<Block> blown = new ArrayList<>(blocks(3));
        Block bottom = mock(Block.class);
        Block top = mock(Block.class);
        Door upper = mock(Door.class);
        when(upper.getHalf()).thenReturn(Bisected.Half.TOP);
        when(top.getBlockData()).thenReturn(upper);
        when(top.getRelative(BlockFace.DOWN)).thenReturn(bottom);
        blown.add(bottom);
        blown.add(top);
        destroy(blown);
        verifyNoCost();
    }

    @Test
    void remembersOnlyWhatIsPlacedInAVillagesBuildings() {
        Block block = mock(Block.class);
        assertTrue(damage.mustRemember(block));
        settlement(false);
        assertFalse(damage.mustRemember(block));
    }

    @Test
    void groundAndPlantsAreNotBuildingMaterial() {
        Block block = mock(Block.class);
        when(block.isSolid()).thenReturn(true);
        for (Material type : List.of(Material.DIRT, Material.OAK_LEAVES, Material.IRON_ORE, Material.MELON)) {
            when(block.getType()).thenReturn(type);
            assertFalse(VillageBuildings.isBuildingMaterial(block), type.name());
        }
        when(block.getType()).thenReturn(Material.COBBLESTONE);
        assertTrue(VillageBuildings.isBuildingMaterial(block));
        when(block.isSolid()).thenReturn(false);
        assertFalse(VillageBuildings.isBuildingMaterial(block));
    }

    @Test
    void theFarWallsBelongToABuilding() {
        Block block = mock(Block.class);
        BoundingBox box = new BoundingBox(0, 0, 0, 6, 6, 6);
        for (int x : new int[] {-1, 0, 6, 7}) {
            when(block.getX()).thenReturn(x);
            assertEquals(x == 0 || x == 6, VillageBuildings.includes(box, block));
        }
    }
}
