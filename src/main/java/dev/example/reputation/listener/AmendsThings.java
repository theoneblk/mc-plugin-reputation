package dev.example.reputation.listener;

import dev.example.reputation.domain.AmendsKind;
import dev.example.reputation.service.AmendsBook;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** What can be owed as amends, and how it is stored. */
final class AmendsThings implements AmendsBook.ThingFormat {

    /**
     * A destroyed container, which has to be replaced with the same type in the same place.
     *
     * @param owner the player it belonged to, or null for the settlement
     */
    record Spot(String world, int x, int y, int z, Material type, UUID owner) {

        static Spot of(Block block, UUID owner) {
            return new Spot(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), block.getType(),
                    owner);
        }

        /** Whether this block is the same type in the same place. */
        boolean isReplacedBy(Block block) {
            return equals(of(block, owner));
        }

        /** The world comes last because its name can contain spaces. Without an owner, there is no slash. */
        private String write() {
            return type.name() + (owner == null ? "" : "/" + owner) + " " + x + " " + y + " " + z + " " + world;
        }

        private static Spot read(String text) {
            String[] parts = text.split(" ", 5);
            String[] what = parts[0].split("/", 2);
            return new Spot(parts[4], Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
                    Integer.parseInt(parts[3]), Material.valueOf(what[0]),
                    what.length == 1 ? null : UUID.fromString(what[1]));
        }
    }

    @Override
    public byte[] write(AmendsKind kind, Object thing) {
        return switch (kind) {
            // Everything about the item, in the format of the game's own files.
            case RETURNED_ITEMS -> ((ItemStack) thing).serializeAsBytes();
            case REPLACED_CONTAINER -> ((Spot) thing).write().getBytes(StandardCharsets.UTF_8);
            case REBUILT_GOLEM, CURED_VILLAGER -> new byte[0]; // any will do, so there is nothing to tell apart
        };
    }

    @Override
    public Object read(AmendsKind kind, byte[] data) {
        return switch (kind) {
            case RETURNED_ITEMS -> {
                // Also converts items saved by an older Minecraft version, as the game does with chests.
                ItemStack item = ItemStack.deserializeBytes(data);
                if (item.isEmpty()) {
                    throw new IllegalArgumentException("the item no longer exists");
                }
                yield item;
            }
            case REPLACED_CONTAINER -> Spot.read(new String(data, StandardCharsets.UTF_8));
            case REBUILT_GOLEM, CURED_VILLAGER -> kind;
        };
    }
}
