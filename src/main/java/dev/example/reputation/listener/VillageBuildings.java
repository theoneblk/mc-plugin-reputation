package dev.example.reputation.listener;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.generator.structure.GeneratedStructure;
import org.bukkit.util.BoundingBox;

import java.util.EnumSet;
import java.util.Set;

/** Knows which blocks can be part of the buildings a village was generated with. */
class VillageBuildings {

    /** Solid blocks that are ground or grow, so that digging and harvesting between the walls is no damage. */
    private static final Set<Material> NATURAL = EnumSet.of(Material.GRASS_BLOCK, Material.DIRT,
            Material.COARSE_DIRT, Material.ROOTED_DIRT, Material.PODZOL, Material.MYCELIUM, Material.MUD,
            Material.DIRT_PATH, Material.FARMLAND, Material.CLAY, Material.GRAVEL, Material.SAND, Material.RED_SAND,
            Material.SANDSTONE, Material.RED_SANDSTONE, Material.STONE, Material.GRANITE, Material.DIORITE,
            Material.ANDESITE, Material.DEEPSLATE, Material.TUFF, Material.CALCITE, Material.ICE,
            Material.CACTUS, Material.BAMBOO, Material.MELON, Material.PUMPKIN);

    /** Whether the block is building material inside one of a village's generated buildings or streets. */
    boolean contains(Block block) {
        return isBuildingMaterial(block) && isInsidePiece(block);
    }

    static boolean isBuildingMaterial(Block block) {
        Material type = block.getType();
        return block.isSolid() && !NATURAL.contains(type) && !type.name().endsWith("_LEAVES")
                && !type.name().endsWith("_ORE");
    }

    private static boolean isInsidePiece(Block block) {
        for (GeneratedStructure structure : block.getWorld().getStructures(block.getX() >> 4, block.getZ() >> 4)) {
            NamespacedKey key = RegistryAccess.registryAccess().getRegistry(RegistryKey.STRUCTURE)
                    .getKey(structure.getStructure());
            // The same rule WorldCore tells villages by; a mineshaft can run below one.
            if (key != null && key.getKey().contains("village") && structure.getPieces().stream()
                    .anyMatch(piece -> includes(piece.getBoundingBox(), block))) {
                return true;
            }
        }
        return false;
    }

    /** The corners are the outermost blocks, so {@link BoundingBox#contains} would leave out three sides. */
    static boolean includes(BoundingBox box, Block block) {
        return block.getX() >= box.getMinX() && block.getX() <= box.getMaxX()
                && block.getY() >= box.getMinY() && block.getY() <= box.getMaxY()
                && block.getZ() >= box.getMinZ() && block.getZ() <= box.getMaxZ();
    }
}
