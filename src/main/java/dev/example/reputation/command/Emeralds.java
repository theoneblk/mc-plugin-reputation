package dev.example.reputation.command;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Collection;
import java.util.List;

/** Moves emeralds in and out of a player's inventory. */
public final class Emeralds {

    private Emeralds() {
    }

    /** Takes exactly this many, or nothing. @return whether the player had enough */
    static boolean take(Player player, long amount) {
        if (amount > Integer.MAX_VALUE
                || !player.getInventory().containsAtLeast(new ItemStack(Material.EMERALD), (int) amount)) {
            return false;
        }
        for (int left = (int) amount; left > 0; left -= Material.EMERALD.getMaxStackSize()) {
            player.getInventory().removeItem(
                    new ItemStack(Material.EMERALD, Math.min(left, Material.EMERALD.getMaxStackSize())));
        }
        return true;
    }

    /**
     * Gives this many, dropping what doesn't fit at the player's feet. The dead get all of it dropped where
     * they died, because what is put in their inventory now would be gone when they respawn.
     */
    public static void give(Player player, int amount) {
        for (int left = amount; left > 0; left -= Material.EMERALD.getMaxStackSize()) {
            ItemStack stack = new ItemStack(Material.EMERALD, Math.min(left, Material.EMERALD.getMaxStackSize()));
            Collection<ItemStack> rest = player.isDead() ? List.of(stack)
                    : player.getInventory().addItem(stack).values();
            rest.forEach(item -> player.getWorld().dropItem(player.getLocation(), item));
        }
    }
}
