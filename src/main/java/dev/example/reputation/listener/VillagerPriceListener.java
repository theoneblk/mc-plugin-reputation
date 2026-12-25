package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.domain.ConsequenceSettings;
import dev.example.reputation.domain.StandingTier;

import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;

/**
 * Villagers charge by standing with their settlement. Adds to the trade's
 * special price, which the game computes for each player as trading starts
 * and clears when it ends, so vanilla discounts still count and nothing is
 * left behind on the villager.
 */
public final class VillagerPriceListener implements Listener {

    private final ReputationPlugin plugin;

    public VillagerPriceListener(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent event) {
        ConsequenceSettings.Prices prices = plugin.settings().consequences().prices();
        if (!prices.enabled() || !(event.getInventory() instanceof MerchantInventory inventory)
                || !(inventory.getMerchant() instanceof Villager villager)) {
            return;
        }
        plugin.locator().homeOf(villager).ifPresent(settlement -> {
            StandingTier tier = plugin.service()
                    .tier(event.getPlayer().getUniqueId(), settlement.id(), System.currentTimeMillis());
            for (MerchantRecipe recipe : villager.getRecipes()) {
                if (!recipe.getIngredients().isEmpty()) {
                    int base = recipe.getIngredients().getFirst().getAmount();
                    recipe.setSpecialPrice(recipe.getSpecialPrice() + prices.adjustment(base, tier));
                }
            }
        });
    }
}
